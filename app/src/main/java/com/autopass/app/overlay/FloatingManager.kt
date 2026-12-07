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
import com.autopass.app.service.RunProgress
import com.autopass.app.service.RunState
import com.autopass.app.service.ServiceStatus
import com.autopass.app.ui.DeleteConfirm
import com.autopass.app.ui.FloatingBarState
import com.autopass.app.ui.FloatingRecordBar
import com.autopass.app.ui.FloatingRunBar
import com.autopass.app.ui.ManagerEditor
import com.autopass.app.ui.ManagerPermissions
import com.autopass.app.ui.ManagerRuns
import com.autopass.app.ui.ManagerScreen
import com.autopass.app.ui.ManagerSettings
import com.autopass.app.ui.theme.AutoPassTheme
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
 * - 脚本运行中 → 简化版悬浮条：运行 / 停止 / 标记显隐 / 切换到全功能面板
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

    /** 穿透触摸监听（OverlayHub 同步回调，必须在主线程） */
    private var passThroughListener: ((Boolean) -> Unit)? = null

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

    /** 全功能页里的子面板：权限中心 / 设置 */
    private var showPermissions by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)

    /** 运行简化条的指针显隐状态（镜像 settings.showStepMarker） */
    private var pointerOn by mutableStateOf(true)

    /** 用户手动切到全功能面板（默认简化条；运行结束自动回到简化条） */
    private var showFullPanel by mutableStateOf(false)

    /** 悬浮窗被关闭：用户关闭，或 App 正在前台。由 refresh() 统一裁决可见性 */
    private var dismissed by mutableStateOf(true)

    /** 简化条上 ▶ 要运行的流程（最近一次运行/点过的流程） */
    private var currentFlowId by mutableStateOf<String?>(null)

    /** flows 首次加载是否已完成（初始加载上次流程 / 自动建流程只做一次） */
    private var flowsInited = false

    /** A11yService 的瞬时消息（错误提示等）：显示在全功能页的状态行里 */
    private var msg by mutableStateOf<String?>(null)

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
            val prev = runState
            runState = s
            // 运行结束回简化条；但如果用户正在某个子页面里（编辑/历史/设置/权限），
            // 保留当前面板，别把人踢出去。
            if (s == RunState.IDLE && editingId == null &&
                !showRuns && !showSettings && !showPermissions
            ) {
                showFullPanel = false
            }
            // 刚开始运行：把全功能页收成窄条。
            // ① 设计稿里运行态的控制面就是窄条（screen 02）；
            // ② 悬浮面板会挡住自动点击 —— 无障碍注入的是屏幕绝对坐标，
            //    最上层可触摸窗口是悬浮面板，全功能页 236dp 宽时目标 App 收不到点击，
            //    窄条只有 34dp，遮挡面积最小。
            if (s == RunState.RUNNING && prev != RunState.RUNNING &&
                editingId == null &&
                !showRuns && !showSettings && !showPermissions
            ) {
                showFullPanel = false
            }
            refresh()
        } }
        scope.launch { A11yService.progress.collect { progress = it } }
        scope.launch { A11yService.recordedSteps.collect { recordedCount = it.size } }

        // 手势注入期间让悬浮窗穿透触摸：
        // 注入的是屏幕绝对坐标，最上层可触摸窗口是悬浮面板，
        // 不穿透的话自动点击会打在面板自己身上（点中面板按钮 / 把下层 App 拉回前台）。
        // 监听器是同步调用的，必须在主线程上注册和触发（updateViewLayout 只能在主线程调）。
        passThroughListener = { on -> applyPassThrough(on) }
        OverlayHub.addPassThroughListener(passThroughListener!!)

        // 运行流程身份同步：不管运行是从悬浮层还是主界面发起，悬浮条都跟随真实的运行流程
        // （显示流程名、暂停时拖准星写回坐标的目标流程）。停止后保留最后一次运行的流程。
        scope.launch {
            A11yService.runningFlowId.collect { id -> if (id != null) currentFlowId = id }
        }

        // 注意：这里**不再**「进入编辑页就自动停止正在跑的流程」。
        // 运行用的是 A11yService 里那份运行副本，编辑改的是 store 里那份，
        // 两者本来就隔离 —— 编辑不会影响正在跑的这一轮，
        // 没有必要为了编辑把用户的任务打断（那才是真正的「自动停止」）。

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
        // 新设计里 App 是极简启动页、没有编辑器，所以录制结果一律由悬浮层消费。
        scope.launch {
            var wasRecording = false
            A11yService.isRecording.collect { rec ->
                recording = rec
                if (wasRecording && !rec) {
                    // 注意：不能拿 view != null 当前提。回前台弹原生输入框时窗口会被摘掉，
                    // 录制正好在这段空窗结束的话，录到的步骤就永远取不回来了。
                    // addSteps 只依赖 store 和 editingId，不需要窗口。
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
        showPermissions = false
        showSettings = false
        showFullPanel = false
    }

    /**
     * 可见性总规则：
     *  - App 在后台 → 显示（悬浮层是主界面）
     *  - App 在前台 → 隐藏。启动页是极简的，悬浮面板压在它上面会让玻璃底
     *    透出启动页的文字，看着很脏。启动页上的「显示悬浮面板」按钮走
     *    moveTaskToBack，退到后台后悬浮层自然接管。
     *  - 例外：正在运行（RUNNING / PAUSED）时必须留着 —— 那是用户唯一的
     *    暂停/停止入口，藏起来就没法中断任务了。
     */
    private fun refresh() {
        val running = runState == RunState.RUNNING || runState == RunState.PAUSED
        val want = !dismissed && (!MainActivity.isForeground || running)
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
        val existing = view
        if (existing != null) {
            if (existing.isAttachedToWindow) return
            // 无障碍服务重启时，系统会把 TYPE_ACCESSIBILITY_OVERLAY 窗口直接收走，
            // 但我们手里的 view 引用还在 —— 若只判断 view != null 就 return，
            // 悬浮面板会永远消失再也回不来。这里把失效引用清掉重新挂。
            view = null
            params = null
            attachedType = 0
        }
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

                        showPermissions -> ManagerPermissions(
                            serviceOn = serviceOn,
                            overlayOk = Settings.canDrawOverlays(context) || serviceOn,
                            notificationOk = Permissions.isNotificationEnabled(context),
                            batteryOk = Permissions.isBatteryOptimizationIgnored(context),
                            restrictedOk = Permissions.isRestrictedSettingAllowed(context),
                            onOpenAccessibility = { Permissions.openAccessibilitySettings(context) },
                            onOpenOverlay = { Permissions.openOverlaySettings(context) },
                            onOpenNotification = { Permissions.openNotificationSettings(context) },
                            onOpenBattery = { Permissions.openBatteryOptimizationSettings(context) },
                            onOpenRestricted = { Permissions.openAppDetails(context) },
                            onBack = { showPermissions = false }
                        )

                        showSettings -> ManagerSettings(
                            defaultIntervalMs = settings.defaultIntervalMs,
                            defaultJitterMs = settings.defaultJitterMs,
                            gestureGapMs = settings.gestureGapMs,
                            keepScreenOn = settings.keepScreenOn,
                            notifyOnFinish = settings.notifyOnFinish,
                            showStepMarker = settings.showStepMarker,
                            onDefaultInterval = { settings.defaultIntervalMs = it },
                            onDefaultJitter = { settings.defaultJitterMs = it },
                            onGestureGap = { settings.gestureGapMs = it },
                            onKeepScreenOn = { settings.keepScreenOn = it },
                            onNotifyOnFinish = { settings.notifyOnFinish = it },
                            onShowStepMarker = { settings.showStepMarker = it },
                            onExport = { requestFileAction(MainActivity.EXTRA_EXPORT) },
                            onImport = { requestFileAction(MainActivity.EXTRA_IMPORT) },
                            onClearRuns = { store.clearRuns() },
                            onOpenPermissions = { showPermissions = true },
                            onBack = { showSettings = false }
                        )

                        showRuns -> ManagerRuns(
                            runs = runs,
                            onBack = { showRuns = false },
                            onClear = { store.clearRuns() },
                            flows = flows
                        )

                        editingFlow != null -> ManagerEditor(
                            flow = editingFlow,
                            onSave = { f ->
                                store.upsertFlow(f)
                                editingId = null
                            },
                            onCancel = {
                                editingId = null
                            },
                            onChange = { f -> store.upsertFlow(f) },
                            onRename = { f -> requestRename(f) },
                            onTextRequest = { flowId, stepId, field -> requestText(flowId, stepId, field) },
                            onNumberRequest = { flowId, stepId, field, value, min, max ->
                                requestNumber(flowId, stepId, field, value, min, max)
                            },
                            onCrosshair = { openCrosshair() },
                            onRecord = { toggleRecord() },
                            runningHint = running && currentFlowId == editingFlow.id
                        )

                        // 默认简化条：窄胶囊，零文字，只有 3 个图标按钮。
                        // ① 是**两态按钮**：空闲 ▶（运行）/ 运行中 ⏹（停止）/ 暂停中 ▶（继续）。
                        // 状态三态：IDLE(蓝 ▶) / RUNNING(红 ⏹) / PAUSED(琥珀 ▶)，
                        // 左内缘进度线同时用蓝 / 琥珀区分「在跑」和「冻住了」。
                        !showFullPanel -> FloatingRunBar(
                            state = when (runState) {
                                RunState.RUNNING -> FloatingBarState.RUNNING
                                RunState.PAUSED -> FloatingBarState.PAUSED
                                RunState.IDLE -> FloatingBarState.IDLE
                            },
                            progress = progressFraction(),
                            pointerOn = pointerOn,
                            onToggleRun = {
                                when (runState) {
                                    RunState.IDLE -> runCurrentFromBar()
                                    RunState.RUNNING -> A11yService.instance?.stopRun()
                                    RunState.PAUSED -> A11yService.instance?.togglePause()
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
                            runFlowId = if (running) currentFlowId else null,
                            runProgressText = if (running) runProgressText() else null,
                            onPauseToggle = { A11yService.instance?.togglePause() },
                            onStopRun = { A11yService.instance?.stopRun() },
                            onRun = { f -> runFlow(f) },
                            onEdit = { f ->
                                editingId = f.id
                                showFullPanel = true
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
                            },
                            onRecord = { toggleRecord() },
                            onOpenRuns = { showRuns = true },
                            onOpenSettings = { showSettings = true },
                            onExport = { requestFileAction(MainActivity.EXTRA_EXPORT) },
                            onImport = { requestFileAction(MainActivity.EXTRA_IMPORT) },
                            onOpenFull = { openFullApp() },
                            onOpenAccessibility = { Permissions.openAccessibilitySettings(context) },
                            onOpenOverlay = { Permissions.openOverlaySettings(context) },
                            onSwitchCompact = {
                                showFullPanel = false
                                syncWidth()
                            },
                            onDrag = ::dragWindow,
                            message = msg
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
            // FLAG_NOT_FOCUSABLE 是**恒定**的，不在编辑态切换。
            // 1) 焦点切换要在手势的 ACTION_UP 派发途中 updateViewLayout，系统会把同一个手势
            //    重新派发给新内容 —— 实测点「编辑」会顺带点中编辑器里的「准星取点」；
            // 2) 悬浮层本来就不需要输入法焦点（重命名和精确数值都回前台 Activity 弹原生框，
            //    面板里只有步进器 / 分段控件 / 开关）；
            // 3) 窗口可获得焦点还会把下层 App 的输入法焦点抢走。
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // 初始位置：屏幕左侧、垂直居中（运行条 / 全功能面板一致）
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
            // 窗口重建时也要继承当前的穿透状态（可能正好在手势注入间隙重建）
            if (OverlayHub.isPassThrough) {
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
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

    /**
     * 切换悬浮窗的「穿透触摸」。
     *
     * 开启时加 FLAG_NOT_TOUCHABLE：这块区域的触摸直接落到下层 App，
     * 自动点击不会被悬浮面板截走。
     * 必须在手势注入**之前**打开、注入完成**之后**关闭 ——
     * 手势派发途中改窗口标志会让系统把同一个手势重新派发（见 attach() 里的说明）。
     */
    private fun applyPassThrough(on: Boolean) {
        val v = view ?: return
        val p = params ?: return
        val newFlags = if (on) {
            p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        if (newFlags == p.flags) return
        p.flags = newFlags
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** 简化条 / 录制条比全功能面板窄，模式变化时同步窗口宽度 */
    private fun syncWidth() {
        val v = view ?: return
        val p = params ?: return
        // 简化条（默认，空闲/运行都显示）、录制条 → 窄条；
        // 列表 / 编辑 / 历史 / 权限 / 设置 / 删除确认都是整块面板 → 面板宽度。
        // 判定必须与 setContent 的 when 分支同源，否则子面板会被压成 WRAP_CONTENT 窄条。
        val compact = recording || (
            !showFullPanel && !showRuns && !showSettings &&
                !showPermissions && editingId == null && deleting == null
            )
        // 紧凑条竖排：宽度自适应内容，最大化省横向屏幕空间
        val w = if (compact) WindowManager.LayoutParams.WRAP_CONTENT else panelWidth()
        if (p.width != w) {
            p.width = w
            runCatching { wm.updateViewLayout(v, p) }
        }
    }

    /**
     * 全功能面板宽度：**不超过屏幕的 2/3**，并且尽量小巧。
     * 上限 236dp（设计稿实测值），在 390dp 宽的屏上占 60.5%。
     */
    private fun panelWidth(): Int {
        val screenW = context.resources.displayMetrics.widthPixels
        val twoThirds = screenW * 2 / 3
        return minOf(twoThirds, dp(236)).coerceAtLeast(dp(160))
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
        // **不再自动停止正在跑的流程**。
        // 以前这里是「先停再开」：用户只是想在全功能面板里跑另一个流程，
        // 正在跑的那轮就被悄悄掐掉了 —— 长流程重跑等于从头再来一遍，
        // 而且用户根本没察觉。现在改成直接拒绝 + 提示，停不停由用户决定。
        val live = A11yService.runState.value
        val resumingSame = live == RunState.PAUSED && wasFlowId == flow.id
        if (live != RunState.IDLE && !resumingSame) {
            A11yService.message.value = "已有任务正在运行，请先停止"
            return
        }
        currentFlowId = flow.id
        store.upsertFlow(flow)
        if (resumingSame) {
            // 同一流程暂停中 → 点「执行」就是继续
            svc.togglePause()
        } else {
            svc.startRun(flow)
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

    /** 简化条左侧进度线的填充比例（0f..1f） */
    private fun progressFraction(): Float {
        val p = progress ?: return 0f
        if (p.totalSteps <= 0) return 0f
        return (p.stepIndex.toFloat() / p.totalSteps).coerceIn(0f, 1f)
    }

    /** 全功能页运行中的进度行（设计稿 05：「3/12 步 · 8s」） */
    private fun runProgressText(): String? {
        val p = progress ?: return null
        if (p.totalSteps <= 0) return null
        val sec = (p.elapsedMs / 1000).coerceAtLeast(0)
        return "${p.stepIndex}/${p.totalSteps} 步 · ${sec}s"
    }

    /**
     * 简化条上的「标记显隐」开关：切换「运行时显示点击位置」。
     * 只写单一数据源 settings.showStepMarker：
     * - pointerOn 镜像由 showStepMarkerFlow 收集器同步（简化条图标与设置面板开关永远一致）
     * - 屏幕上标记的实时显隐 / 恢复由 A11yService 统一处理（和设置面板的开关走同一条路）
     *
     * 简化条是零文字的，按下后没有文案提示；
     * 反馈靠图标自身（明黄实心眼 = 开，灰眼 = 关）。
     */
    private fun togglePointer() {
        settings.showStepMarker = !settings.showStepMarker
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
