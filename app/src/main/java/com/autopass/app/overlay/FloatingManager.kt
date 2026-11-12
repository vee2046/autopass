package com.autopass.app.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.autopass.app.AutoPassApp
import com.autopass.app.MainActivity
import com.autopass.app.model.Flow
import com.autopass.app.model.LoopMode
import com.autopass.app.model.RunRecord
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepType
import com.autopass.app.service.A11yService
import com.autopass.app.service.ServiceStatus
import com.autopass.app.ui.AutoPassTheme
import com.autopass.app.ui.CollapsedBar
import com.autopass.app.ui.DeleteConfirm
import com.autopass.app.ui.ManagerEditor
import com.autopass.app.ui.ManagerRuns
import com.autopass.app.ui.ManagerScreen
import com.autopass.app.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 悬浮管理器：把 Compose 界面挂进系统窗口，让用户在任意应用上直接管理流程。
 *
 * - App 启动后退到后台，这个窗口就是主界面
 * - 列表 / 新建 / 编辑 / 删除 / 复制 / 收藏 / 运行 全在这里完成
 */
class FloatingManager(
    private val context: Context,
    private val host: OverlayHost
) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val store = (context.applicationContext as AutoPassApp).store

    private var view: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null

    // Compose 状态
    private var flows by mutableStateOf<List<Flow>>(emptyList())
    private var runs by mutableStateOf<List<RunRecord>>(emptyList())
    private var serviceOn by mutableStateOf(false)
    private var recording by mutableStateOf(false)

    // 只记住「正在编辑哪个流程」，具体内容永远从 store 里取最新的一份，
    // 避免编辑器里的改动被外部（准星取点 / 录制追加步骤）用旧快照覆盖。
    private var editingId by mutableStateOf<String?>(null)
    private var collapsed by mutableStateOf(false)
    private var deleting by mutableStateOf<Flow?>(null)
    private var showRuns by mutableStateOf(false)

    init {
        scope.launch { store.flows.collect { flows = it } }
        scope.launch { store.runs.collect { runs = it } }
        scope.launch { A11yService.status.collect { serviceOn = it == ServiceStatus.ENABLED } }
        scope.launch { A11yService.isRecording.collect { recording = it } }

        // 录制结束 → 把录到的步骤并入当前正在编辑的流程。
        // 只在悬浮面板可见时消费；面板隐藏（用户进了完整界面）时留给完整界面处理，避免两边都拿一份。
        scope.launch {
            var wasRecording = false
            A11yService.isRecording.collect { rec ->
                if (wasRecording && !rec && view != null) {
                    val steps = A11yService.takeRecordedSteps()
                    if (steps.isNotEmpty()) addSteps(steps, "录制流程")
                }
                wasRecording = rec
            }
        }
    }

    // ------------------------------------------------------------------
    // 窗口
    // ------------------------------------------------------------------

    fun show() {
        if (view != null) return
        if (!Settings.canDrawOverlays(context)) return

        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            // 系统窗口没有父 View，必须手动挂上 Compose 需要的 ViewTree owner
            runCatching { setViewTreeLifecycleOwner(host) }
            runCatching { setViewTreeSavedStateRegistryOwner(host) }
            runCatching { setViewTreeViewModelStoreOwner(host) }
            setContent {
                AutoPassTheme {
                    // 正在编辑的流程：从 store 取最新版本
                    val editingFlow = editingId?.let { id -> flows.firstOrNull { it.id == id } }
                    if (collapsed) {
                        CollapsedBar(
                            onExpand = { applyCollapsed(false) },
                            onRecord = { toggleRecord() },
                            onCrosshair = { openCrosshair() },
                            onClose = { hide() }
                        )
                    } else if (deleting != null) {
                        DeleteConfirm(
                            name = deleting!!.name,
                            onCancel = { deleting = null },
                            onConfirm = {
                                store.deleteFlow(deleting!!.id)
                                deleting = null
                            }
                        )
                    } else if (showRuns) {
                        ManagerRuns(
                            runs = runs,
                            onBack = { showRuns = false },
                            onClear = { store.clearRuns() }
                        )
                    } else if (editingFlow != null) {
                        ManagerEditor(
                            flow = editingFlow,
                            onSave = { f ->
                                store.upsertFlow(f)
                                editingId = null
                                setFocusable(false)
                            },
                            onCancel = {
                                editingId = null
                                setFocusable(false)
                            },
                            onChange = { f -> store.upsertFlow(f) },
                            onRename = { f -> requestRename(f) },
                            onTextRequest = { flowId, stepId, field -> requestText(flowId, stepId, field) },
                            onNumberRequest = { flowId, stepId, field, value, min, max ->
                                requestNumber(flowId, stepId, field, value, min, max)
                            },
                            onCrosshair = { openCrosshair() },
                            onRecord = { toggleRecord() }
                        )
                    } else {
                        ManagerScreen(
                            flows = flows,
                            serviceOn = serviceOn,
                            overlayOk = Settings.canDrawOverlays(context),
                            recording = recording,
                            onRun = { f -> runFlow(f) },
                            onEdit = { f ->
                                editingId = f.id
                                setFocusable(true)
                            },
                            onDelete = { f -> deleting = f },
                            onDuplicate = { f -> store.duplicateFlow(f.id) },
                            onToggleFavorite = { f -> store.toggleFavorite(f.id) },
                            onNew = {
                                val f = Flow(
                                    id = UUID.randomUUID().toString(),
                                    name = "新流程",
                                    description = "",
                                    loopMode = LoopMode.ONCE,
                                    loopCount = 1,
                                    loopIntervalMs = 1000,
                                    favorite = false,
                                    createdAt = System.currentTimeMillis(),
                                    updatedAt = System.currentTimeMillis(),
                                    lastRunAt = 0,
                                    runCount = 0,
                                    steps = emptyList()
                                )
                                store.upsertFlow(f)
                                editingId = f.id
                                setFocusable(true)
                            },
                            onRecord = { toggleRecord() },
                            onCrosshair = { openCrosshair() },
                            onOpenRuns = { showRuns = true },
                            onExport = { requestFileAction(MainActivity.EXTRA_EXPORT) },
                            onImport = { requestFileAction(MainActivity.EXTRA_IMPORT) },
                            onOpenFull = { openFullApp() },
                            onOpenAccessibility = { Permissions.openAccessibilitySettings(context) },
                            onOpenOverlay = { Permissions.openOverlaySettings(context) },
                            onCollapse = { applyCollapsed(true) }
                        )
                    }
                }
            }
        }

        val p = WindowManager.LayoutParams(
            panelWidth(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(10)
            y = dp(64)
        }

        runCatching { wm.addView(compose, p) }.onSuccess {
            view = compose
            params = p
        }
    }

    fun hide(reset: Boolean = true) {
        val v = view
        view = null
        params = null
        if (reset) {
            editingId = null
            deleting = null
            collapsed = false
            showRuns = false
        }
        if (v != null) runCatching { wm.removeView(v) }
    }

    private fun applyCollapsed(value: Boolean) {
        collapsed = value
        resize()
    }

    private fun resize() {
        val v = view ?: return
        val p = params ?: return
        p.width = if (collapsed) dp(76) else panelWidth()
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun setFocusable(value: Boolean) {
        val v = view ?: return
        val p = params ?: return
        val flags = if (value) {
            p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            p.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (flags == p.flags) return
        p.flags = flags
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun panelWidth(): Int {
        val screenW = context.resources.displayMetrics.widthPixels
        return minOf(screenW - dp(24), dp(340)).coerceAtLeast(dp(200))
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------
    // 动作
    // ------------------------------------------------------------------

    private fun runFlow(flow: Flow) {
        if (!serviceOn) {
            Permissions.openAccessibilitySettings(context)
            return
        }
        store.upsertFlow(flow)
        A11yService.instance?.startRun(flow)
        OverlayHub.get(context).showRunPanel()
    }

    private fun toggleRecord() {
        if (recording) {
            A11yService.instance?.setRecordingMode(false)
        } else {
            if (!serviceOn) {
                Permissions.openAccessibilitySettings(context)
                return
            }
            A11yService.instance?.setRecordingMode(true)
            // 录制面板里的「准星取点」也要把点写进当前流程，所以这里要带上回调
            OverlayHub.get(context).showRecordPanel { x, y, mode -> onPicked(x, y, mode) }
        }
    }

    /** 打开准星取点：取到的点直接写进正在编辑的流程，没有就新建一个 */
    private fun openCrosshair() {
        OverlayHub.get(context).showCrosshair { x, y, mode -> onPicked(x, y, mode) }
    }

    /** 准星取点 / 录制面板的统一步骤入口 */
    private fun onPicked(x: Float, y: Float, mode: CrossMode) {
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
                return
            }

            CrossMode.SWIPE_END -> {
                val s = swipeStart
                if (s == null) return
                swipeStart = null
                Step(
                    type = StepType.SWIPE,
                    params = StepParams(
                        x = s.first, y = s.second, x2 = x, y2 = y, durationMs = 400L
                    )
                )
            }
        }
        addSteps(listOf(step))
    }

    /** 把一批步骤并入当前编辑的流程；没有在编辑就新建一个流程 */
    private fun addSteps(steps: List<Step>, newFlowName: String = "取点流程") {
        if (steps.isEmpty()) return
        // 取 store 里的最新版本（而不是编辑器里的旧快照），避免覆盖用户已经改过的参数
        val target = editingId?.let { id -> flows.firstOrNull { it.id == id } }
        if (target == null) {
            val f = Flow(
                id = UUID.randomUUID().toString(),
                name = newFlowName,
                description = "",
                loopMode = LoopMode.ONCE,
                loopCount = 1,
                loopIntervalMs = 1000,
                favorite = false,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                lastRunAt = 0,
                runCount = 0,
                steps = steps
            )
            store.upsertFlow(f)
            editingId = f.id
            setFocusable(true)
        } else {
            val updated = target.copy(steps = target.steps + steps)
            store.upsertFlow(updated)
        }
    }

    private var swipeStart: Pair<Float, Float>? = null

    private fun openFullApp() {
        hide()
        com.autopass.app.MainActivity.wantForeground = true
        context.startActivity(
            Intent(context, com.autopass.app.MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
        )
    }

    /** 悬浮层没有键盘焦点，重命名/输入要回前台 Activity 弹原生对话框 */
    private fun requestRename(flow: Flow) {
        requestText(flow.id, null, "name")
    }

    private fun requestText(flowId: String, stepId: String?, field: String) {
        com.autopass.app.MainActivity.wantForeground = true
        val intent = Intent(context, com.autopass.app.MainActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            .putExtra(com.autopass.app.MainActivity.EXTRA_TEXT_FLOW, flowId)
            .putExtra(com.autopass.app.MainActivity.EXTRA_TEXT_FIELD, field)
        if (stepId != null) {
            intent.putExtra(com.autopass.app.MainActivity.EXTRA_TEXT_STEP, stepId)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * 数字精确输入：悬浮层没有键盘焦点，只能回前台 Activity 弹原生数字框。
     * 悬浮层里的「− / +」微调不经过这里。
     */
    private fun requestNumber(
        flowId: String,
        stepId: String?,
        field: String,
        value: Long,
        min: Long,
        max: Long
    ) {
        com.autopass.app.MainActivity.wantForeground = true
        val intent = Intent(context, com.autopass.app.MainActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            .putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_FLOW, flowId)
            .putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_FIELD, field)
            .putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_VALUE, value)
            .putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_MIN, min)
            .putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_MAX, max)
        if (stepId != null) {
            intent.putExtra(com.autopass.app.MainActivity.EXTRA_NUMBER_STEP, stepId)
        }
        runCatching { context.startActivity(intent) }
    }

    /** 导入 / 导出：文件选择器必须由 Activity 发起，所以同样回前台处理 */
    private fun requestFileAction(extra: String) {
        com.autopass.app.MainActivity.wantForeground = true
        val intent = Intent(context, com.autopass.app.MainActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            .putExtra(extra, true)
        runCatching { context.startActivity(intent) }
    }
}
