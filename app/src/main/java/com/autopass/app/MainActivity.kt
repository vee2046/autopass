package com.autopass.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autopass.app.model.Flow
import com.autopass.app.overlay.FloatingService
import com.autopass.app.overlay.OverlayHub
import com.autopass.app.util.Permissions
import com.autopass.app.service.A11yService
import com.autopass.app.service.ServiceStatus
import com.autopass.app.ui.LauncherScreen
import com.autopass.app.ui.theme.AutoPassTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_RUN_FLOW = "autopass_run_flow"

        /** 悬浮层请求文字输入用（悬浮层拿不到键盘焦点，文字一律回前台处理） */
        const val EXTRA_TEXT_FLOW = "autopass_text_flow"
        const val EXTRA_TEXT_STEP = "autopass_text_step"
        const val EXTRA_TEXT_FIELD = "autopass_text_field"

        /** 悬浮层请求数字精确输入用（− / + 微调在悬浮层内完成，精确值回前台弹数字框） */
        const val EXTRA_NUMBER_FLOW = "autopass_number_flow"
        const val EXTRA_NUMBER_STEP = "autopass_number_step"
        const val EXTRA_NUMBER_FIELD = "autopass_number_field"
        const val EXTRA_NUMBER_VALUE = "autopass_number_value"
        const val EXTRA_NUMBER_MIN = "autopass_number_min"
        const val EXTRA_NUMBER_MAX = "autopass_number_max"

        /** 悬浮层请求导入 / 导出用（文件选择器必须由 Activity 发起） */
        const val EXTRA_IMPORT = "autopass_import"
        const val EXTRA_EXPORT = "autopass_export"

        /** 用户从悬浮面板点「完整界面」时置 true：这次是悬浮层的输入/文件请求，不是普通打开 */
        @Volatile
        var wantForeground = false

        /** App 是否在前台（悬浮层已改为前台也显示，这里只作为状态位暴露给外部） */
        @Volatile
        var isForeground = false
    }

    /** 外部触发：通过 Intent extra 指定要立即运行的流程 id（供 Tasker / adb / 快捷方式调用） */
    private val launchFlowId = MutableStateFlow<String?>(null)
    private var pendingText: (() -> Unit)? = null
    private var pendingNumber: (() -> Unit)? = null
    private var pendingImport = false
    private var pendingExport = false

    /** 导出全部流程（完整界面和悬浮层共用） */
    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val store = (application as AutoPassApp).store
        if (uri == null) {
            backToFloating()
        } else {
            runCatching {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(store.exportFlows(store.flows.value).toByteArray())
                } ?: throw IllegalStateException("无法写入文件")
            }.onSuccess {
                toast("已导出 ${store.flows.value.size} 个流程")
            }.onFailure {
                toast("导出失败：${it.message}")
            }
            backToFloating()
        }
    }

    /** 导入流程 JSON */
    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val store = (application as AutoPassApp).store
        if (uri == null) {
            backToFloating()
        } else {
            runCatching {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException("无法读取文件")
                store.importFlows(text)
            }.onSuccess {
                toast("已导入 $it 个流程")
            }.onFailure {
                toast("导入失败：${it.message}")
            }
            backToFloating()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchFlowId.value = intent.getStringExtra(EXTRA_RUN_FLOW)
        pendingText = buildTextRequest(intent)
        pendingNumber = buildNumberRequest(intent)
        pendingImport = intent.getBooleanExtra(EXTRA_IMPORT, false)
        pendingExport = intent.getBooleanExtra(EXTRA_EXPORT, false)
        enableEdgeToEdge()
        setContent {
            AutoPassTheme {
                AppRoot(
                    launchFlowId = launchFlowId,
                    // 把 App 退到后台，让悬浮面板露在目标 App 上面
                    onShowFloating = {
                        FloatingService.instance?.showPanel()
                        moveTaskToBack(true)
                    }
                )
            }
        }
        // 悬浮面板由前台服务承载，App 退到后台后由它接管（服务只负责承载，可见性由 FloatingManager 裁决）
        runCatching {
            ContextCompat.startForegroundService(this, Intent(this, FloatingService::class.java))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchFlowId.value = intent.getStringExtra(EXTRA_RUN_FLOW)
        pendingText = buildTextRequest(intent)
        pendingNumber = buildNumberRequest(intent)
        pendingImport = intent.getBooleanExtra(EXTRA_IMPORT, false)
        pendingExport = intent.getBooleanExtra(EXTRA_EXPORT, false)
    }

    /**
     * 悬浮层没有输入焦点（系统限制），文字输入一律交回前台 Activity 处理。
     * 请求方式：Intent 带上 flowId / stepId / field，这里弹原生对话框。
     */
    private fun buildTextRequest(intent: Intent?): (() -> Unit)? {
        if (intent == null) return null
        val store = (application as AutoPassApp).store
        val flowId = intent.getStringExtra(EXTRA_TEXT_FLOW) ?: return null
        val stepId = intent.getStringExtra(EXTRA_TEXT_STEP)
        val field = intent.getStringExtra(EXTRA_TEXT_FIELD) ?: "name"
        val flow = store.getFlow(flowId) ?: return null
        intent.removeExtra(EXTRA_TEXT_FLOW)
        intent.removeExtra(EXTRA_TEXT_STEP)
        intent.removeExtra(EXTRA_TEXT_FIELD)
        return {
            if (stepId == null) {
                showTextDialog("重命名流程", flow.name) { value ->
                    store.upsertFlow(flow.copy(name = value, updatedAt = System.currentTimeMillis()))
                    toast("已重命名为「$value」")
                    backToFloating()
                }
            } else {
                val step = flow.steps.firstOrNull { it.id == stepId }
                if (step != null) {
                    showTextDialog("输入$field", step.params.packageName) { value ->
                        val newStep = step.copy(params = step.params.copy(packageName = value))
                        store.upsertFlow(
                            flow.copy(
                                steps = flow.steps.map { if (it.id == stepId) newStep else it },
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        toast("已保存")
                        backToFloating()
                    }
                }
            }
        }
    }

    /**
     * 悬浮层请求数字精确输入。
     * 悬浮面板挂在系统窗口上拿不到输入法焦点，所以精确数值统一回前台弹原生数字框。
     */
    private fun buildNumberRequest(intent: Intent?): (() -> Unit)? {
        if (intent == null) return null
        val store = (application as AutoPassApp).store
        val flowId = intent.getStringExtra(EXTRA_NUMBER_FLOW) ?: return null
        val stepId = intent.getStringExtra(EXTRA_NUMBER_STEP)
        val field = intent.getStringExtra(EXTRA_NUMBER_FIELD) ?: return null
        val current = intent.getLongExtra(EXTRA_NUMBER_VALUE, 0L)
        val min = intent.getLongExtra(EXTRA_NUMBER_MIN, 0L)
        val max = intent.getLongExtra(EXTRA_NUMBER_MAX, 100000L)
        val flow = store.getFlow(flowId) ?: return null
        intent.removeExtra(EXTRA_NUMBER_FLOW)
        intent.removeExtra(EXTRA_NUMBER_STEP)
        intent.removeExtra(EXTRA_NUMBER_FIELD)
        intent.removeExtra(EXTRA_NUMBER_VALUE)
        intent.removeExtra(EXTRA_NUMBER_MIN)
        intent.removeExtra(EXTRA_NUMBER_MAX)
        return {
            showNumberDialog(numberFieldLabel(field), current, min, max) { value ->
                val updated = if (stepId == null) {
                    applyFlowNumber(flow, field, value)
                } else {
                    applyStepNumber(flow, stepId, field, value)
                }
                if (updated != null) {
                    store.upsertFlow(updated)
                    toast("已保存")
                }
                backToFloating()
            }
        }
    }

    private fun numberFieldLabel(field: String): String = when (field) {
        "loopCount" -> "重复次数（次）"
        "holdMs" -> "长按时长（ms）"
        "durationMs" -> "时长（ms）"
        "delayBeforeMs" -> "前置延迟（ms）"
        "repeatCount" -> "重复次数（次）"
        "repeatIntervalMs" -> "重复间隔（ms）"
        "jitterMs" -> "随机抖动（ms）"
        else -> "数值"
    }

    private fun applyFlowNumber(flow: Flow, field: String, value: Long): Flow? = when (field) {
        "loopCount" -> flow.copy(loopCount = value.toInt())
        else -> null
    }

    private fun applyStepNumber(flow: Flow, stepId: String, field: String, value: Long): Flow? {
        val step = flow.steps.firstOrNull { it.id == stepId } ?: return null
        val newStep = when (field) {
            "holdMs" -> step.copy(params = step.params.copy(holdMs = value))
            "durationMs" -> step.copy(params = step.params.copy(durationMs = value))
            "delayBeforeMs" -> step.copy(delayBeforeMs = value)
            "repeatCount" -> step.copy(repeatCount = value.toInt())
            "repeatIntervalMs" -> step.copy(repeatIntervalMs = value)
            "jitterMs" -> step.copy(jitterMs = value)
            else -> return null
        }
        return flow.copy(steps = flow.steps.map { if (it.id == stepId) newStep else it })
    }

    private fun showTextDialog(title: String, initial: String, onOk: (String) -> Unit) {
        val input = android.widget.EditText(this).apply {
            setText(initial)
            setSelection(text.length)
            setSingleLine()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("确定") { _, _ -> onOk(input.text.toString().trim()) }
            .setNegativeButton("取消", null)
            .setOnDismissListener { backToFloating() }
            .show()
    }

    private fun showNumberDialog(
        title: String,
        initial: Long,
        min: Long,
        max: Long,
        onOk: (Long) -> Unit
    ) {
        val input = android.widget.EditText(this).apply {
            setText(initial.toString())
            setSelection(text.length)
            setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = android.widget.FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("确定") { _, _ ->
                val v = input.text.toString().trim().toLongOrNull()
                if (v == null) toast("请输入数字") else onOk(v.coerceIn(min, max))
            }
            .setNegativeButton("取消", null)
            .setOnDismissListener { backToFloating() }
            .show()
    }

    private fun backToFloating() {
        FloatingService.instance?.showPanel()
        moveTaskToBack(true)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /**
     * 生命周期 → 悬浮窗可见性：
     * - 正常路径（App 前台）：悬浮面板**照常显示**。新设计里 App 只是极简启动页，
     *   悬浮层才是主界面，前台把悬浮窗藏掉的话，启动页上的「显示悬浮面板」按下去就没反应了。
     * - wantForeground（悬浮层回前台弹原生输入框 / 文件选择器）：这时才藏悬浮窗，
     *   处理完由 backToFloating() 重新 showPanel + 退到后台。
     */
    override fun onResume() {
        super.onResume()
        MainActivity.isForeground = true
        if (wantForeground) {
            wantForeground = false
            // 保留「正在编辑哪个流程」等状态，处理完输入还能回到原来的界面
            FloatingService.instance?.hidePanel(reset = false)
            when {
                pendingImport -> {
                    pendingImport = false
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }

                pendingExport -> {
                    pendingExport = false
                    exportLauncher.launch("autopass-flows.json")
                }

                else -> {
                    pendingNumber?.invoke()
                    pendingNumber = null
                    pendingText?.invoke()
                    pendingText = null
                }
            }
            return
        }
        FloatingService.instance?.showPanel()
    }

    override fun onPause() {
        super.onPause()
        MainActivity.isForeground = false
        // 退到后台：悬浮窗接管
        FloatingService.instance?.showPanel()
    }
}

/**
 * App 根内容：只剩一个极简启动页。
 *
 * 新设计里所有流程相关的操作都在悬浮层完成（列表 / 编辑 / 历史 / 设置 / 权限），
 * 全屏只负责三件事：
 * 1. 告诉用户权限还差什么（无障碍服务、悬浮窗）
 * 2. 给一个「显示悬浮面板」的入口
 * 3. 承接悬浮层回前台的原生输入框 / 文件选择器
 */
@Composable
private fun AppRoot(
    launchFlowId: MutableStateFlow<String?>,
    onShowFloating: () -> Unit
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as AutoPassApp
    val store = app.store
    val settings = app.settings
    val overlay = remember { OverlayHub.get(ctx) }

    val flows by store.flows.collectAsStateWithLifecycle()
    val serviceStatus by A11yService.status.collectAsStateWithLifecycle()
    val launchFlow by launchFlowId.collectAsStateWithLifecycle()

    var overlayGranted by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) toast("未授权通知，任务结束时不会提醒")
    }

    // 悬浮窗权限状态：每次回到前台重新读一次（用户可能在系统设置里改过）
    DisposableEffect(Unit) {
        val owner = ctx as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) overlayGranted = overlay.canDraw
        }
        owner?.lifecycle?.addObserver(observer)
        overlayGranted = overlay.canDraw
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    fun startRun(flow: Flow) {
        if (A11yService.status.value != ServiceStatus.ENABLED) {
            toast("请先开启无障碍服务")
            Permissions.openAccessibilitySettings(ctx)
            return
        }
        if (!overlay.canDraw) {
            toast("请先授予悬浮窗权限")
            Permissions.openOverlaySettings(ctx)
            return
        }
        // 第一次运行时顺带申请通知权限（仅一次，拒绝后不再打扰）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !settings.notifAsked && !Permissions.isNotificationEnabled(ctx)
        ) {
            settings.notifAsked = true
            notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        store.upsertFlow(flow)
        A11yService.instance?.startRun(flow)
        // 运行控制条由悬浮层承载：显示悬浮窗，FloatingManager 会按运行状态切到简化条
        FloatingService.instance?.showPanel()
    }

    // 外部触发：Intent 带 autopass_run_flow 时自动运行对应流程（等无障碍服务就绪）
    LaunchedEffect(launchFlow, flows, serviceStatus) {
        val id = launchFlow ?: return@LaunchedEffect
        if (serviceStatus != ServiceStatus.ENABLED) return@LaunchedEffect
        val flow = flows.firstOrNull { it.id == id } ?: return@LaunchedEffect
        launchFlowId.value = null
        startRun(flow)
    }

    LauncherScreen(
        serviceEnabled = serviceStatus == ServiceStatus.ENABLED,
        overlayGranted = overlayGranted,
        onOpenAccessibility = { Permissions.openAccessibilitySettings(ctx) },
        onOpenOverlay = { Permissions.openOverlaySettings(ctx) },
        onShowFloating = onShowFloating
    )
}
