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
import androidx.compose.runtime.snapshotFlow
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
import com.autopass.app.service.RunProgress
import com.autopass.app.service.RunState
import com.autopass.app.service.ServiceStatus
import com.autopass.app.ui.AutoPassTheme
import com.autopass.app.ui.DeleteConfirm
import com.autopass.app.ui.FloatingRecordBar
import com.autopass.app.ui.FloatingRunBar
import com.autopass.app.ui.ManagerEditor
import com.autopass.app.ui.ManagerRuns
import com.autopass.app.ui.ManagerScreen
import com.autopass.app.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 悬浮管理器：App 退到后台后，由这一个悬浮窗口接管。
 *
 * 两态设计（用户约定）：
 * - 脚本运行中 → 简化版悬浮条：运行 ▶ / 停止 ⏹ / 指针显隐 👁 / 切换到全功能面板 ⤢
 * - 脚本未运行 → 全功能悬浮面板：列表 / 新建 / 编辑 / 删除 / 复制 / 收藏 / 运行历史 / 导入导出
 * - 录制中 → 录制条：已录步数 / 准星取点 / 完成录制
 *
 * 窗口整体可拖动（全功能面板拖标题栏，悬浮条拖任意空白处）。
 * 可见性由 [refresh] 统一裁决：App 在前台时隐藏（主界面就是完整界面），
 * 退到后台 / 运行中 / 录制中时显示。
 */
class FloatingManager(
    private val context: Context,
    private val host: OverlayHost
) {

    // 悬浮窗口的 WindowManager。
    // 无障碍服务在线时改用它的窗口（TYPE_ACCESSIBILITY_OVERLAY）：
    // Android 12+ 游戏/银行类 App 会调用 setHideOverlayWindows(true) 藏掉所有
    // 普通 TYPE_APPLICATION_OVERLAY 悬浮窗，但藏不掉无障碍服务的窗口。
    private var wm: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    /** 当前已挂载窗口的 type（用于无障碍服务上线/下线时判断是否需要重建窗口） */
    private var attachedType: Int = 0
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val store = (context.applicationContext as AutoPassApp).store
    private val settings = (context.applicationContext as AutoPassApp).settings

    private var view: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null

    // Compose 状态
    private var flows by mutableStateOf<List<Flow>>(emptyList())
    private var runs by mutableStateOf<List<RunRecord>>(emptyList())
    private var serviceOn by mutableStateOf(false)
    private var recording by mutableStateOf(false)
    private var recordedCount by mutableStateOf(0)
    private var runState by mutableStateOf(RunState.IDLE)
    private var progress by mutableStateOf<RunProgress?>(null)

    // 只记住「正在编辑哪个流程」，具体内容永远从 store 里取最新的一份，
    // 避免编辑器里的改动被外部（准星取点 / 录制追加步骤）用旧快照覆盖。
    private var editingId by mutableStateOf<String?>(null)
    private var deleting by mutableStateOf<Flow?>(null)
    private var showRuns by mutableStateOf(false)

    /** 运行简化条的指针显隐状态（镜像 settings.showStepMarker） */
    private var pointerOn by mutableStateOf(true)

    /** 用户手动切到全功能面板（默认简化条；运行结束自动回到简化条） */
    private var showFullPanel by mutableStateOf(false)

    /** 悬浮窗被关闭：用户 ✕，或 App 正在前台。由 refresh() 统一裁决可见性 */
    private var dismissed by mutableStateOf(true)

    /** 简化条上 ▶ 要运行的流程（最近一次运行/点过的流程） */
    private var currentFlowId by mutableStateOf<String?>(null)

    /** flows 首次加载是否已完成（初始加载上次流程 / 自动建流程只做一次） */
    private var flowsInited = false

    /** A11yService 的瞬时消息（错误提示等）：悬浮条上显示 2.5s 后自动清除 */
    private var msg by mutableStateOf<String?>(null)

    /** 悬浮条本地的瞬时反馈（如 👁 开关状态提示），显示 1.8s 后自动清除 */
    private var barMsg by mutableStateOf<String?>(null)
    private var barMsgJob: kotlinx.coroutines.Job? = null

    init {
        pointerOn = settings.showStepMarker
        scope.launch { store.runs.collect { runs = it } }
        scope.launch {
            A11yService.status.collect {
                serviceOn = it == ServiceStatus.ENABLED
                // 无障碍服务上线/下线会切换悬浮窗口类型，需要重建窗口
                refresh()
            }
        }
        scope.launch { A11yService.runState.collect { s ->
            runState = s
            // 运行结束回简化条；但如果是「进编辑页自动停止」导致的 IDLE，用户还在编辑页，保留面板
            if (s == RunState.IDLE && editingId == null) showFullPanel = false
            refresh()
        } }
        scope.launch { A11yService.progress.collect { progress = it } }
        scope.launch { A11yService.recordedSteps.collect { recordedCount = it.size } }

        // 运行流程身份同步：不管运行是从悬浮层还是主界面发起，悬浮条都跟随真实的运行流程
        // （显示流程名、暂停时拖准星写回坐标的目标流程）。停止后保留最后一次运行的流程。
        scope.launch {
            A11yService.runningFlowId.collect { id -> if (id != null) currentFlowId = id }
        }

        // 进入编辑页自动停止正在执行的流程：编辑数据与运行副本隔离，
        // 一旦进入编辑态运行必须终止（runState IDLE → 简化条/面板状态同步回落）。
        // snapshotFlow 覆盖所有 editingId 赋值入口（编辑 / 新建 / 录制并流程）。
        scope.launch {
            snapshotFlow { editingId }.collect { id ->
                if (id != null && A11yService.runState.value != RunState.IDLE) {
                    A11yService.instance?.stopRun()
                }
            }
        }

        // 👁 指针显隐单一数据源是 settings.showStepMarkerFlow：
        // 悬浮条 👁 和主界面「设置」里改的是同一个值，这里只做镜像，永远一致。
        // （屏幕上标记的实时显隐由 A11yService 统一处理）
        scope.launch {
            settings.showStepMarkerFlow.collect { on -> pointerOn = on }
        }

        // 瞬时消息（如「已有任务正在运行」）在悬浮条上短暂显示，超时自动清除
        scope.launch {
            A11yService.message.collect { m ->
                msg = m
                if (m != null) {
                    delay(2500)
                    if (msg == m) {
                        msg = null
                        A11yService.message.value = null
                    }
                }
            }
        }

        // 暂停中拖动执行标记 → 松手后把坐标写回当前步骤
        OverlayHub.get(context).onMarkerDrop = { x, y -> saveMarkerDrop(x, y) }

        // 首次拿到流程数据：加载上次执行的流程；一个流程都没有则自动创建「单击流程」并加载。
        // 之后每次数据变化（删除 / 导入 / 主界面改动）都清理悬浮层的失效引用，保证两态一致。
        scope.launch { store.flows.collect { list ->
            flows = list
            if (!flowsInited) {
                flowsInited = true
                if (list.isEmpty()) {
                    val f = Flow(
                        name = "单击流程",
                        description = "自动创建：屏幕中心单击",
                        steps = listOf(Step(type = StepType.TAP))
                    )
                    store.upsertFlow(f)
                    currentFlowId = f.id
                } else {
                    currentFlowId = list.maxByOrNull { it.lastRunAt }?.takeIf { it.lastRunAt > 0 }?.id
                        ?: list.maxByOrNull { it.updatedAt }?.id
                }
            } else {
                // 当前流程被删 / 被导入覆盖 → 回退到「上次执行」的流程
                if (currentFlowId != null && list.none { it.id == currentFlowId }) currentFlowId = null
                // 正在编辑的流程被删 → 关掉编辑页，避免卡在已消失的数据上
                if (editingId != null && list.none { it.id == editingId }) editingId = null
            }
        } }

        // 录制状态 → 切录制条；录制结束 → 把录到的步骤并入当前正在编辑的流程。
        // 消费互斥（takeRecordedSteps 是原子取走）：
        // - App 在前台 → 留给主界面（录制多半是从全屏编辑器发起的，步骤该进编辑器）
        // - App 在后台 → 悬浮层消费（此时主界面不消费，不会两边都拿一份）
        scope.launch {
            var wasRecording = false
            A11yService.isRecording.collect { rec ->
                recording = rec
                if (wasRecording && !rec && view != null && !MainActivity.isForeground) {
                    val steps = A11yService.takeRecordedSteps()
                    if (steps.isNotEmpty()) addSteps(steps, "录制流程")
                }
                wasRecording = rec
                refresh()
            }
        }
    }

    // ------------------------------------------------------------------
    // 可见性裁决
    // ------------------------------------------------------------------

    /** 显示悬浮窗（App 退后台 / 开始运行 / 打开面板） */
    fun showPanel() {
        dismissed = false
        refresh()
    }

    /** 隐藏悬浮窗。reset=true 时同时清掉编辑/删除/历史等子页面状态 */
    fun hidePanel(reset: Boolean = true) {
        dismissed = true
        if (reset) resetSubState()
        refresh()
    }

    private fun resetSubState() {
        editingId = null
        deleting = null
        showRuns = false
        showFullPanel = false
    }

    /**
     * 可见性总规则：
     * - 运行 / 录制中 → 只要没被用户关掉就显示（App 前台也显示，方便随时暂停/停止）
     * - 空闲 → App 退到后台才显示（默认简化条，加载上次执行的流程；全功能面板需手动切换）
     */
    private fun refresh() {
        val running = runState == RunState.RUNNING || runState == RunState.PAUSED
        val want = when {
            recording -> !dismissed
            running -> !dismissed
            else -> !dismissed && !MainActivity.isForeground
        }
        if (want) {
            // 窗口类型变化（无障碍服务上线/下线）时，先拆掉旧窗口再重建
            if (view != null && attachedType != desiredType()) detach()
            attach()
        } else detach()
        syncWidth()
    }

    /**
     * 悬浮窗口类型：
     * - 无障碍服务在线 → TYPE_ACCESSIBILITY_OVERLAY（免「显示在应用上层」权限，
     *   且不受游戏 setHideOverlayWindows 隐藏影响）
     * - 否则 → TYPE_APPLICATION_OVERLAY（需要悬浮窗权限）
     */
    private fun desiredType(): Int =
        if (A11yService.instance != null) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

    // ------------------------------------------------------------------
    // 窗口
    // ------------------------------------------------------------------

    private fun attach() {
        if (view != null) return
        val a11y = A11yService.instance
        // TYPE_ACCESSIBILITY_OVERLAY 不需要悬浮窗权限；普通 overlay 才需要
        if (a11y == null && !Settings.canDrawOverlays(context)) return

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
                    val running = runState == RunState.RUNNING || runState == RunState.PAUSED
                    when {
                        recording -> FloatingRecordBar(
                            recorded = recordedCount,
                            onCrosshair = { openCrosshair() },
                            onDone = { A11yService.instance?.setRecordingMode(false) },
                            onDrag = ::dragWindow
                        )

                        deleting != null -> DeleteConfirm(
                            name = deleting!!.name,
                            onCancel = { deleting = null },
                            onConfirm = {
                                store.deleteFlow(deleting!!.id)
                                deleting = null
                            }
                        )

                        showRuns -> ManagerRuns(
                            runs = runs,
                            onBack = { showRuns = false },
                            onClear = { store.clearRuns() }
                        )

                        editingFlow != null -> ManagerEditor(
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

                        // 默认简化条（空闲也显示：加载上次执行的流程，暂停待运行）。
                        // 运行中流程名直接取 progress 里的（谁发起都同步），空闲才用本地选中状态。
                        !showFullPanel -> FloatingRunBar(
                            flowName = if (running) (progress?.flowName?.takeIf { it.isNotBlank() } ?: currentFlowName())
                                       else currentFlowName(),
                            paused = runState == RunState.PAUSED,
                            active = running,
                            pointerOn = pointerOn,
                            progressLine = runProgressLine(),
                            message = barMsg ?: msg,
                            onPauseToggle = {
                                if (running) A11yService.instance?.togglePause()
                                else runCurrentFromBar()
                            },
                            onStop = {
                                if (runState == RunState.IDLE) {
                                    A11yService.message.value = "当前没有正在运行的流程"
                                } else {
                                    A11yService.instance?.stopRun()
                                }
                            },
                            onTogglePointer = { togglePointer() },
                            onSwitchFull = {
                                showFullPanel = true
                                syncWidth()
                            },
                            onDrag = ::dragWindow
                        )

                        else -> ManagerScreen(
                            flows = flows,
                            serviceOn = serviceOn,
                            overlayOk = Settings.canDrawOverlays(context) || serviceOn,
                            recording = recording,
                            runActive = running,
                            runPaused = runState == RunState.PAUSED,
                            runFlowName = if (running) (progress?.flowName?.takeIf { it.isNotBlank() } ?: currentFlowName()) else null,
                            onPauseToggle = { A11yService.instance?.togglePause() },
                            onStopRun = { A11yService.instance?.stopRun() },
                            onRun = { f -> runFlow(f) },
                            onEdit = { f ->
                                editingId = f.id
                                showFullPanel = true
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
                                showFullPanel = true
                                setFocusable(true)
                            },
                            onRecord = { toggleRecord() },
                            onOpenRuns = { showRuns = true },
                            onExport = { requestFileAction(MainActivity.EXTRA_EXPORT) },
                            onImport = { requestFileAction(MainActivity.EXTRA_IMPORT) },
                            onOpenFull = { openFullApp() },
                            onOpenAccessibility = { Permissions.openAccessibilitySettings(context) },
                            onOpenOverlay = { Permissions.openOverlaySettings(context) },
                            onSwitchCompact = {
                                showFullPanel = false
                                syncWidth()
                            },
                            onDrag = ::dragWindow
                        )
                    }
                }
            }
        }

        val type = desiredType()
        // 关键：TYPE_ACCESSIBILITY_OVERLAY 必须由无障碍服务上下文发起 addView，
        // 所以无障碍在线时用它的 WindowManager（同进程，WindowManagerGlobal 全局共享）
        wm = (a11y ?: context).getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val p = WindowManager.LayoutParams(
            panelWidth(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // 初始位置：屏幕左侧、垂直居中（运行条 / 全功能面板一致）
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
        }

        runCatching { wm.addView(compose, p) }.onSuccess {
            view = compose
            params = p
            attachedType = type
        }
    }

    private fun detach() {
        val v = view
        view = null
        params = null
        if (v != null) runCatching { wm.removeView(v) }
    }

    /** 拖动整个悬浮窗口（Compose 手势回调到这里改 LayoutParams） */
    private fun dragWindow(dx: Float, dy: Float) {
        val v = view ?: return
        val p = params ?: return
        p.x += dx.toInt()
        p.y += dy.toInt()
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** 简化条 / 录制条比全功能面板窄，模式变化时同步窗口宽度 */
    private fun syncWidth() {
        val v = view ?: return
        val p = params ?: return
        // 简化条（默认，空闲/运行都显示）、录制条 → 窄条；仅手动切到全功能面板时才用面板宽度
        val compact = recording || !showFullPanel
        // 紧凑条竖排：宽度自适应内容，最大化省横向屏幕空间
        val w = if (compact) WindowManager.LayoutParams.WRAP_CONTENT else panelWidth()
        if (p.width != w) {
            p.width = w
            runCatching { wm.updateViewLayout(v, p) }
        }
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
        val svc = A11yService.instance
        if (!serviceOn || svc == null) {
            Permissions.openAccessibilitySettings(context)
            return
        }
        val wasFlowId = currentFlowId
        currentFlowId = flow.id
        store.upsertFlow(flow)
        when {
            // 同一流程暂停中 → 点「执行」就是继续
            runState == RunState.PAUSED && wasFlowId == flow.id -> svc.togglePause()
            // 已有任务在跑（重跑 / 换流程执行）→ 先停再开
            runState != RunState.IDLE -> {
                svc.stopRun()
                svc.startRun(flow)
            }
            else -> svc.startRun(flow)
        }
        // runState 收集器会切到简化条并刷新可见性
    }

    /** 简化条 ▶（空闲态）：运行当前/上次执行的流程 */
    private fun runCurrentFromBar() {
        val flow = flows.firstOrNull { it.id == resolveCurrentFlowId() } ?: return
        runFlow(flow)
    }

    private fun resolveCurrentFlowId(): String? =
        currentFlowId
            ?: flows.maxByOrNull { it.lastRunAt }?.takeIf { it.lastRunAt > 0 }?.id
            ?: flows.maxByOrNull { it.updatedAt }?.id

    private fun currentFlowName(): String {
        return flows.firstOrNull { it.id == resolveCurrentFlowId() }?.name ?: "未选择流程"
    }

    /** 暂停中拖动执行标记松手：把新坐标写回当前步骤（比例坐标），落库并热更新运行副本 */
    private fun saveMarkerDrop(x: Int, y: Int) {
        if (runState != RunState.PAUSED) return
        val p = progress ?: return
        val flowId = currentFlowId ?: return
        val flow = flows.firstOrNull { it.id == flowId } ?: return
        val idx = p.stepIndex - 1 // stepIndex 是 1-based
        val step = flow.steps.getOrNull(idx) ?: return
        val w = context.resources.displayMetrics.widthPixels.toFloat()
        val h = context.resources.displayMetrics.heightPixels.toFloat()
        val updated = step.copy(
            params = step.params.copy(
                x = (x / w).coerceIn(0f, 1f),
                y = (y / h).coerceIn(0f, 1f)
            )
        )
        store.upsertFlow(
            flow.copy(
                steps = flow.steps.mapIndexed { i, s -> if (i == idx) updated else s },
                updatedAt = System.currentTimeMillis()
            )
        )
        A11yService.instance?.updateRunningStep(idx, updated)
    }

    private fun runProgressLine(): String? {
        val p = progress ?: return null
        val secs = p.elapsedMs / 1000
        val loop = if (p.loopTotal > 0) " · ${p.loopIndex}/${p.loopTotal} 轮" else ""
        return "${p.stepIndex}/${p.totalSteps} 步 · ${secs}s$loop"
    }

    /**
     * 简化条 👁：切换「运行时显示点击位置」。
     * 只写单一数据源 settings.showStepMarker：
     * - pointerOn 镜像由 showStepMarkerFlow 收集器同步（悬浮条/主界面两处图标永远一致）
     * - 屏幕上标记的实时显隐 / 恢复由 A11yService 统一处理（和主界面设置开关走同一条路）
     * - 任何时刻按下都有可见反馈：运行/暂停中屏幕标记立即显/隐；
     *   空闲时屏幕上没有标记，所以在悬浮条上弹一条状态提示，避免「点了没反应」的错觉
     */
    private fun togglePointer() {
        settings.showStepMarker = !settings.showStepMarker
        barMsg = if (settings.showStepMarker) "点击位置标记：开" else "点击位置标记：关"
        barMsgJob?.cancel()
        barMsgJob = scope.launch {
            delay(1800)
            if (barMsg != null) barMsg = null
        }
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
            OverlayHub.get(context).setPickHandler { x, y, mode -> onPicked(x, y, mode) }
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
        hidePanel(reset = false)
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
