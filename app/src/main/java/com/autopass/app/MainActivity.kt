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
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepType
import com.autopass.app.overlay.CrossMode
import com.autopass.app.overlay.OverlayHub
import com.autopass.app.util.Permissions
import com.autopass.app.service.A11yService
import com.autopass.app.service.ServiceStatus
import com.autopass.app.ui.AutoPassTheme
import com.autopass.app.ui.EditorScreen
import com.autopass.app.ui.HomeScreen
import com.autopass.app.ui.RunsScreen
import com.autopass.app.ui.SettingsScreen
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** 外部触发：通过 Intent extra 指定要立即运行的流程 id（供 Tasker / adb / 快捷方式调用） */
    private val launchFlowId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchFlowId.value = intent.getStringExtra(EXTRA_RUN_FLOW)
        enableEdgeToEdge()
        setContent {
            AutoPassTheme {
                AppRoot(launchFlowId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchFlowId.value = intent.getStringExtra(EXTRA_RUN_FLOW)
    }

    companion object {
        const val EXTRA_RUN_FLOW = "autopass_run_flow"
    }
}

private sealed interface Route {
    data object Home : Route
    data object Runs : Route
    data object Settings : Route
    data class Editor(val flowId: String) : Route
}

@Composable
private fun AppRoot(launchFlowId: MutableStateFlow<String?>) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as AutoPassApp
    val store = app.store
    val settings = app.settings
    val overlay = remember { OverlayHub.get(ctx) }

    val flows by store.flows.collectAsStateWithLifecycle()
    val runs by store.runs.collectAsStateWithLifecycle()
    val serviceStatus by A11yService.status.collectAsStateWithLifecycle()
    val runState by A11yService.runState.collectAsStateWithLifecycle()
    val isRecording by A11yService.isRecording.collectAsStateWithLifecycle()
    val recordedSteps by A11yService.recordedSteps.collectAsStateWithLifecycle()
    val launchFlow by launchFlowId.collectAsStateWithLifecycle()

    var route by remember { mutableStateOf<Route>(Route.Home) }
    var overlayGranted by remember { mutableStateOf(false) }
    var pendingSteps by remember { mutableStateOf<List<Step>>(emptyList()) }
    var pendingExport by remember { mutableStateOf("") }
    var swipeStart by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) toast("未授权通知，任务结束时不会提醒")
    }

    fun refreshPermissions() {
        overlayGranted = overlay.canDraw
    }

    DisposableEffect(Unit) {
        val owner = ctx as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPermissions()
        }
        owner?.lifecycle?.addObserver(observer)
        refreshPermissions()
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    // 录制结束后把录到的步骤交给编辑器
    LaunchedEffect(isRecording) {
        if (!isRecording && recordedSteps.isNotEmpty()) {
            pendingSteps = recordedSteps
            A11yService.recordedSteps.value = emptyList()
        }
    }

    // 运行中刷新悬浮控制条；运行结束后保留 3 秒再自动移除，避免长期遮挡目标应用
    LaunchedEffect(runState) {
        if (runState == com.autopass.app.service.RunState.IDLE) {
            overlay.updateRunPanel()
            kotlinx.coroutines.delay(3000)
            overlay.hideRunPanel()
            return@LaunchedEffect
        }
        while (runState != com.autopass.app.service.RunState.IDLE) {
            overlay.updateRunPanel()
            kotlinx.coroutines.delay(500)
        }
        overlay.updateRunPanel()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(pendingExport.toByteArray()) }
        }.onSuccess { toast("已导出") }.onFailure { toast("导出失败：${it.message}") }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException("无法读取文件")
            store.importFlows(text)
        }.onSuccess { toast("已导入 $it 个流程") }.onFailure { toast("导入失败：${it.message}") }
    }

    fun addCrosshairStep(x: Float, y: Float, mode: CrossMode) {
        val step = when (mode) {
            CrossMode.TAP -> Step(
                type = StepType.TAP,
                params = StepParams(x = x, y = y, holdMs = 60L)
            )

            CrossMode.LONG_PRESS -> Step(
                type = StepType.LONG_PRESS,
                params = StepParams(x = x, y = y, holdMs = 800L)
            )

            CrossMode.SWIPE_START -> {
                swipeStart = x to y
                toast("已设置滑动起点，现在选「滑动终点」")
                return
            }

            CrossMode.SWIPE_END -> {
                val s = swipeStart
                if (s == null) {
                    toast("请先选「滑动起点」")
                    return
                }
                swipeStart = null
                Step(
                    type = StepType.SWIPE,
                    params = StepParams(x = s.first, y = s.second, x2 = x, y2 = y, durationMs = 400L)
                )
            }
        }
        pendingSteps = pendingSteps + step
        toast("已添加：${step.type.label}")
    }

    fun openCrosshair() {
        if (!overlay.canDraw) {
            toast("请先授予悬浮窗权限")
            route = Route.Settings
            return
        }
        overlay.showCrosshair { x, y, mode -> addCrosshairStep(x, y, mode) }
    }

    fun startRun(flow: Flow) {
        if (A11yService.status.value != ServiceStatus.ENABLED) {
            toast("请先在「设置 → 权限」开启无障碍服务")
            route = Route.Settings
            return
        }
        if (!overlay.canDraw) {
            toast("请先授予悬浮窗权限")
            route = Route.Settings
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
        overlay.showRunPanel()
    }

    fun startRecording() {
        if (A11yService.status.value != ServiceStatus.ENABLED) {
            toast("请先开启无障碍服务")
            route = Route.Settings
            return
        }
        A11yService.instance?.setRecordingMode(true)
        overlay.showRecordPanel { x, y, mode -> addCrosshairStep(x, y, mode) }
    }

    fun stopRecording() {
        A11yService.instance?.setRecordingMode(false)
        overlay.hideRecordPanel()
    }

    // 外部触发：Intent 带 autopass_run_flow 时自动运行对应流程（等无障碍服务就绪）
    LaunchedEffect(launchFlow, flows, serviceStatus) {
        val id = launchFlow ?: return@LaunchedEffect
        if (serviceStatus != ServiceStatus.ENABLED) return@LaunchedEffect
        val flow = flows.firstOrNull { it.id == id } ?: return@LaunchedEffect
        launchFlowId.value = null
        startRun(flow)
    }

    when (val r = route) {
        is Route.Home -> HomeScreen(
            flows = flows,
            serviceEnabled = serviceStatus == ServiceStatus.ENABLED,
            overlayGranted = overlayGranted,
            onOpenFlow = { route = Route.Editor(it.id) },
            onRunFlow = { startRun(it) },
            onNewFlow = {
                val f = Flow(name = "新流程")
                store.upsertFlow(f)
                route = Route.Editor(f.id)
            },
            onRecordFlow = {
                val f = Flow(name = "录制流程")
                store.upsertFlow(f)
                route = Route.Editor(f.id)
                startRecording()
            },
            onQuickClicker = {
                val step = Step(
                    type = StepType.TAP,
                    repeatCount = 100,
                    repeatIntervalMs = 100L,
                    params = StepParams(x = 0.5f, y = 0.5f, holdMs = 60L)
                )
                val f = Flow(name = "连点器", steps = listOf(step))
                store.upsertFlow(f)
                route = Route.Editor(f.id)
                toast("已创建连点器，用「准星取点」设定位置")
            },
            onOpenRuns = { route = Route.Runs },
            onOpenSettings = { route = Route.Settings },
            onOpenAccessibility = { Permissions.openAccessibilitySettings(ctx) },
            onOpenOverlay = { Permissions.openOverlaySettings(ctx) },
            onDeleteFlow = { store.deleteFlow(it.id) },
            onDuplicateFlow = { store.duplicateFlow(it.id) },
            onToggleFavorite = { store.toggleFavorite(it.id) }
        )

        is Route.Editor -> {
            val flow = flows.firstOrNull { it.id == r.flowId }
            if (flow == null) {
                route = Route.Home
            } else {
                EditorScreen(
                    flow = flow,
                    onBack = { route = Route.Home },
                    onSave = { store.upsertFlow(it); toast("已保存") },
                    onRun = { startRun(it) },
                    onStartRecord = { startRecording() },
                    onStopRecord = { stopRecording() },
                    onOpenCrosshair = { openCrosshair() },
                    isRecording = isRecording,
                    recordedCount = recordedSteps.size,
                    incomingSteps = pendingSteps,
                    onIncomingConsumed = { pendingSteps = emptyList() }
                )
            }
        }

        is Route.Runs -> RunsScreen(
            runs = runs,
            onBack = { route = Route.Home },
            onClear = { store.clearRuns(); toast("已清空") }
        )

        is Route.Settings -> SettingsScreen(
            settings = settings,
            serviceEnabled = serviceStatus == ServiceStatus.ENABLED,
            overlayGranted = overlayGranted,
            onBack = { route = Route.Home },
            onExportAll = {
                pendingExport = store.exportFlows(flows)
                exportLauncher.launch("autopass-flows.json")
            },
            onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            onClearRuns = { store.clearRuns(); toast("已清空") }
        )
    }
}
