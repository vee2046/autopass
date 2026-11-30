package com.autopass.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.autopass.app.AutoPassApp
import com.autopass.app.R
import com.autopass.app.model.Flow
import com.autopass.app.model.LoopMode
import com.autopass.app.model.RunRecord
import com.autopass.app.model.RunStatus
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepResult
import com.autopass.app.model.StepRun
import com.autopass.app.model.StepType
import com.autopass.app.overlay.OverlayHub
import com.autopass.app.overlay.TouchRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class ServiceStatus { DISABLED, ENABLED }

enum class RunState { IDLE, RUNNING, PAUSED }

data class RunProgress(
    val flowName: String = "",
    val stepIndex: Int = 0,
    val totalSteps: Int = 0,
    val loopIndex: Int = 1,
    val loopTotal: Int = 1,
    val startedAt: Long = 0L,
    val elapsedMs: Long = 0L,
    val currentLabel: String = ""
)

/**
 * 核心无障碍服务：
 *  - 通过 dispatchGesture 注入点击 / 长按 / 滑动
 *  - 通过触摸探索事件录制操作
 *  - 串行执行流程，支持重复、间隔、抖动、循环
 */
/** 穿透标志切换后，等输入窗口（触摸区域）异步送达 InputDispatcher 的时间 */
private const val PASS_THROUGH_SETTLE_MS = 80L

class A11yService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val handler = Handler(Looper.getMainLooper())
    private val gestureLock = Mutex()

    private var runJob: Job? = null

    /** 运行中流程的可变副本：暂停时拖准星改坐标，通过 [updateRunningStep] 热更新 */
    @Volatile
    private var runningFlow: Flow? = null

    /** 本次运行累计暂停的毫秒数：运行时长 = 墙钟 - 暂停时长，暂停期间时间冻结 */
    @Volatile
    private var pausedTotalMs = 0L

    /** 进入暂停的时刻；0 = 当前不处于暂停 */
    @Volatile
    private var pauseStartedAt = 0L

    /**
     * 本次运行是不是被用户手动停掉的。
     * 用来区分「已手动停止」和「无障碍服务被回收导致的中断」—— 后者用户根本没点过。
     */
    @Volatile
    private var manualStop = false

    /** 录制器：全屏触摸层 */
    private var recorder: TouchRecorder? = null

    private val app: AutoPassApp get() = applicationContext as AutoPassApp

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        status.value = ServiceStatus.ENABLED
        Log.i(TAG, "无障碍服务已连接")

        // 👁 开关的单一数据源是 settings.showStepMarker（悬浮层 👁 和主界面设置开关都只写它），
        // 这里统一负责屏幕上执行标记的实时显隐：关 → 立即收掉；开 → 运行/暂停中立即恢复最近坐标
        scope.launch {
            app.settings.showStepMarkerFlow.collect { on ->
                if (on) {
                    if (runState.value != RunState.IDLE) {
                        lastMarkerPos?.let { marker.value = it }
                    }
                } else {
                    marker.value = null
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        status.value = ServiceStatus.DISABLED
        runState.value = RunState.IDLE
        progress.value = null
        runningFlowId.value = null
        pauseStartedAt = 0L
        recorder?.stop()
        recorder = null
        isRecording.value = false
        scope.cancel()
    }

    override fun onInterrupt() {
        Log.w(TAG, "服务被中断")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        status.value = ServiceStatus.DISABLED
        return super.onUnbind(intent)
    }

    // ------------------------------------------------------------------
    // 录制
    // ------------------------------------------------------------------

    /** 录制不再依赖触摸探索事件，这里只保留空实现（AccessibilityService 的抽象方法） */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    /**
     * 开关录制模式。
     *
     * 录制用「全屏透明触摸层」实现（见 TouchRecorder）：
     * 不依赖系统「触摸探索」开关，也不调用隐藏 API，任何机型都能录。
     */
    fun setRecordingMode(enabled: Boolean) {
        if (enabled) {
            if (recorder != null) return
            val r = TouchRecorder(app)
            r.onStep = { step -> appendRecordedStep(step) }
            if (!r.start()) {
                message.value = "录制需要悬浮窗权限，请先授权"
                Log.w(TAG, "录制失败：没有悬浮窗权限")
                return
            }
            recorder = r
            recordedSteps.value = emptyList()
            isRecording.value = true
            message.value = "录制已开始，直接在屏幕上操作即可"
            Log.i(TAG, "开始录制")
        } else {
            recorder?.stop()
            recorder = null
            isRecording.value = false
            Log.i(TAG, "结束录制，共 ${recordedSteps.value.size} 步")
        }
    }

    /** 追加一个录到的步骤 */
    private fun appendRecordedStep(step: Step) {
        recordedSteps.value = recordedSteps.value + step
    }

    // ------------------------------------------------------------------
    // 运行
    // ------------------------------------------------------------------

    fun startRun(flow: Flow) {
        if (runJob?.isActive == true) {
            message.value = "已有任务正在运行"
            return
        }
        runningFlow = flow
        runningFlowId.value = flow.id
        pausedTotalMs = 0L
        pauseStartedAt = 0L
        manualStop = false
        Log.i(TAG, "开始运行流程：${flow.name}（${flow.steps.size} 步）")
        runJob = scope.launch {
            // 进度时间独立心跳：每 500ms 重发一次 progress（重算运行时长），
            // 保证悬浮条上的耗时/进度在长步骤、重复执行、循环间隔期间也实时刷新，
            // 而不是只在每步开始时跳一下。
            val ticker = launch {
                while (isActive) {
                    delay(500)
                    val p = progress.value ?: continue
                    if (runState.value == RunState.PAUSED) continue // 暂停时时间冻结
                    progress.value = p.copy(
                        elapsedMs = System.currentTimeMillis() - p.startedAt - pausedTotalMs
                    )
                }
            }
            val record = executeFlow(flow)
            ticker.cancel()
            app.store.addRun(record)
            app.store.markRun(flow.id)
            runningFlow = null
            runningFlowId.value = null
            runState.value = RunState.IDLE
            progress.value = null
            showRunningNotification(null)
            if (app.settings.notifyOnFinish) {
                notifyFinished(record)
            }
        }
    }

    fun stopRun() {
        manualStop = true
        runJob?.cancel()
        runJob = null
        runningFlow = null
        runningFlowId.value = null
        pauseStartedAt = 0L
        runState.value = RunState.IDLE
        progress.value = null
        showRunningNotification(null)
    }

    /**
     * 暂停 / 继续。
     *
     * 空闲时直接返回：没有正在跑的任务时不应该把状态改成「已暂停」——
     * 那样悬浮条会显示一个琥珀色的暂停态，但底下根本没有任务在跑。
     */
    fun togglePause() {
        if (runState.value == RunState.IDLE) return
        if (runState.value == RunState.PAUSED) {
            // 恢复：把这段暂停时长计入累计暂停，运行时长保持连续不跳变
            if (pauseStartedAt > 0L) {
                pausedTotalMs += System.currentTimeMillis() - pauseStartedAt
            }
            pauseStartedAt = 0L
            runState.value = RunState.RUNNING
        } else {
            pauseStartedAt = System.currentTimeMillis()
            runState.value = RunState.PAUSED
        }
    }

    /**
     * 暂停中用户拖动准星调整了某一步的坐标：
     * 热更新运行中的流程副本（store 落库由悬浮层负责），恢复执行立即用新坐标。
     */
    fun updateRunningStep(index: Int, step: Step) {
        val f = runningFlow ?: return
        if (index !in f.steps.indices) return
        runningFlow = f.copy(steps = f.steps.toMutableList().also { it[index] = step })
    }

    private suspend fun executeFlow(flow: Flow): RunRecord {
        Log.i(TAG, "执行流程 ${flow.name}，共 ${flow.steps.size} 步")
        val startedAt = System.currentTimeMillis()
        val stepRuns = ArrayList<StepRun>()
        var status = RunStatus.SUCCESS
        var error = ""
        var loopIndex = 0

        // 失败的步骤：记下来，等流程跑完统一汇总。
        // 单步失败**不终止整个流程** —— 自动化的价值在于「一次跑完」，
        // 某一步手抖失败就把后面几十步全丢掉，用户得从头再来一遍。
        // 失败信息最后写进运行记录，失败的步骤本身也会单独标红。
        val failedSteps = ArrayList<Pair<Int, String>>()

        runState.value = RunState.RUNNING
        val maxLoops = when (flow.loopMode) {
            LoopMode.ONCE -> 1
            LoopMode.N_TIMES -> max(1, flow.loopCount)
            LoopMode.UNTIL_STOPPED -> Int.MAX_VALUE
        }
        showRunningNotification(flow.name)

        try {
            while (loopIndex < maxLoops) {
                loopIndex++
                for (idx in flow.steps.indices) {
                    // 每次都从可变副本取最新步骤：暂停时拖准星改的坐标恢复执行立即生效
                    val step = runningFlow?.steps?.getOrNull(idx) ?: flow.steps[idx]
                    if (!step.enabled) {
                        stepRuns += StepRun(step.id, idx, step.type.name, 0L, 0L, StepResult.SKIPPED)
                        continue
                    }
                    if (step.delayBeforeMs > 0) delayInterruptible(step.delayBeforeMs)
                    progress.value = RunProgress(
                        flowName = flow.name,
                        stepIndex = idx + 1,
                        totalSteps = flow.steps.size,
                        loopIndex = loopIndex,
                        loopTotal = if (maxLoops == Int.MAX_VALUE) 0 else maxLoops,
                        startedAt = startedAt,
                        elapsedMs = System.currentTimeMillis() - startedAt - pausedTotalMs,
                        currentLabel = step.type.label
                    )
                    val t0 = SystemClock.elapsedRealtime()
                    val tWall = System.currentTimeMillis()
                    var result = StepResult.SUCCESS
                    var err = ""
                    try {
                        executeStep(step)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        result = StepResult.FAILED
                        err = e.message ?: e.javaClass.simpleName
                    }
                    stepRuns += StepRun(
                        stepId = step.id,
                        orderIndex = idx,
                        typeName = step.type.label,
                        startedAt = tWall,
                        durationMs = SystemClock.elapsedRealtime() - t0,
                        result = result,
                        error = err
                    )
                    if (result == StepResult.FAILED) {
                        // 记下失败但继续往下跑：后面还有步骤要执行。
                        status = RunStatus.FAILED
                        failedSteps += (idx + 1) to "${step.type.label}：$err"
                        Log.w(TAG, "第 ${idx + 1} 步失败：$err（继续执行后续步骤）")
                    }
                }
                if (loopIndex < maxLoops && flow.loopIntervalMs > 0) {
                    delayInterruptible(flow.loopIntervalMs)
                }
            }
        } catch (ce: CancellationException) {
            status = RunStatus.STOPPED
            // 区分两种停止：用户点的「停止」和无障碍服务被系统回收导致的中断。
            // 之前一律写「已手动停止」，服务被回收时用户会莫名其妙 —— 他根本没点。
            error = if (manualStop) "已手动停止" else "无障碍服务中断，运行已停止"
        }

        // 失败步骤汇总：整个流程跑完后一次性写进运行记录
        if (failedSteps.isNotEmpty()) {
            val detail = failedSteps.joinToString("；") { "第 ${it.first} 步（${it.second}）失败" }
            error = if (error.isBlank()) detail else "$error；$detail"
        }

        val endedAt = System.currentTimeMillis()
        clearMarker()
        return RunRecord(
            flowId = flow.id,
            flowName = flow.name,
            startedAt = startedAt,
            endedAt = endedAt,
            durationMs = endedAt - startedAt,
            status = status,
            error = error,
            stepRuns = stepRuns
        )
    }

    private suspend fun executeStep(step: Step) {
        val p = step.params
        val w = screenWidth().toFloat().coerceAtLeast(1f)
        val h = screenHeight().toFloat().coerceAtLeast(1f)
        when (step.type) {
            StepType.TAP -> {
                publishMarker(p.x * w, p.y * h)
                repeatStep(step) { tap(p.x * w, p.y * h, p.holdMs) }
            }

            StepType.LONG_PRESS -> {
                publishMarker(p.x * w, p.y * h)
                repeatStep(step) { tap(p.x * w, p.y * h, max(p.holdMs, 300L)) }
            }

            StepType.SWIPE -> {
                publishMarker(p.x * w, p.y * h)
                repeatStep(step) {
                    swipe(p.x * w, p.y * h, p.x2 * w, p.y2 * h, p.durationMs, p.curve)
                }
            }

            StepType.WAIT -> {
                clearMarker()
                delayInterruptible(p.durationMs)
            }

            StepType.LAUNCH_APP -> {
                clearMarker()
                launchApp(p.packageName)
            }

            StepType.KEY -> {
                clearMarker()
                performKey(p.keyAction)
            }

            StepType.SCREENSHOT -> {
                clearMarker()
                takeScreenshot()
            }
        }
    }

    /** 把当前操作坐标广播给悬浮层，用来显示「准星标记」 */
    private fun publishMarker(x: Float, y: Float) {
        // 记住最近一次坐标：👁 关掉再打开时立刻用它恢复，不用等下一步执行
        lastMarkerPos = x.toInt() to y.toInt()
        if (!app.settings.showStepMarker) {
            marker.value = null
            return
        }
        marker.value = x.toInt() to y.toInt()
    }

    private fun clearMarker() {
        marker.value = null
    }

    private suspend fun repeatStep(step: Step, block: suspend () -> Unit) {
        val count = max(1, step.repeatCount)
        for (i in 0 until count) {
            block()
            if (i < count - 1) {
                var wait = step.repeatIntervalMs
                if (step.jitterMs > 0) wait += Random.nextLong(-step.jitterMs, step.jitterMs + 1)
                if (wait > 0) delayInterruptible(wait)
            }
        }
    }

    /** 可被停止 / 暂停打断的延时 */
    private suspend fun delayInterruptible(ms: Long) {
        val end = SystemClock.uptimeMillis() + ms
        while (true) {
            if (runState.value == RunState.PAUSED) {
                delay(200)
                continue
            }
            val remain = end - SystemClock.uptimeMillis()
            if (remain <= 0) return
            delay(min(remain, 150L))
        }
    }

    // ------------------------------------------------------------------
    // 手势
    // ------------------------------------------------------------------

    private suspend fun tap(x: Float, y: Float, holdMs: Long) {
        gestureLock.withLock {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, max(1L, holdMs))
            val ok = withPassThrough {
                dispatchAndAwait(GestureDescription.Builder().addStroke(stroke).build())
            }
            if (!ok) {
                throw IllegalStateException("点击手势注入失败")
            }
            gestureGap()
        }
    }

    private suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long, curve: Boolean) {
        gestureLock.withLock {
            val path = Path()
            if (curve) {
                val mx = (x1 + x2) / 2f + (y2 - y1) * 0.18f
                val my = (y1 + y2) / 2f - (x2 - x1) * 0.18f
                path.moveTo(x1, y1)
                path.quadTo(mx, my, x2, y2)
            } else {
                path.moveTo(x1, y1)
                path.lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, max(16L, durationMs))
            val ok = withPassThrough {
                dispatchAndAwait(GestureDescription.Builder().addStroke(stroke).build())
            }
            if (!ok) {
                throw IllegalStateException("滑动手势注入失败")
            }
            gestureGap()
        }
    }

    /**
     * 注入手势期间让悬浮层穿透触摸。
     *
     * 注入的是屏幕绝对坐标，落点由最上层可触摸窗口接收 —— 悬浮面板正压在目标上时，
     * 自动点击会打在面板自己身上（点中面板按钮、甚至把面板下方的 App 拉回前台），
     * 目标 App 根本收不到这次点击。
     *
     * 开关必须在注入**之前**生效、结束后立刻恢复，所以切到主线程同步执行
     * （WindowManager.updateViewLayout 只能在主线程调）。
     *
     * 还要等一小会儿：updateViewLayout 改完标志后，输入窗口（含触摸区域）通过
     * oneway 事务异步送到 InputDispatcher，不等的话手势会打到还没更新的旧触摸区域上。
     */
    private suspend fun <T> withPassThrough(block: suspend () -> T): T {
        withContext(Dispatchers.Main) { OverlayHub.setPassThrough(true) }
        try {
            delay(PASS_THROUGH_SETTLE_MS)
            return block()
        } finally {
            // 用 NonCancellable：运行被手动停止时协程已取消，
            // 否则 finally 里的 withContext 会直接抛 CancellationException，
            // 穿透标志永远关不掉（悬浮窗就再也点不动了）。
            withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                OverlayHub.setPassThrough(false)
            }
        }
    }

    /**
     * 注入间隔。Android 15 (Pixel) 的 InputDispatcher 在连续快速注入时
     * 可能吞掉事件，这里统一串行并留出最小间隔规避。
     */
    private suspend fun gestureGap() {
        val gap = app.settings.gestureGapMs
        if (gap > 0) delay(gap)
    }

    private suspend fun dispatchAndAwait(g: GestureDescription): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            try {
                val ok = dispatchGesture(
                    g,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    handler
                )
                if (!ok && cont.isActive) cont.resume(false)
            } catch (t: Throwable) {
                Log.w(TAG, "手势派发失败", t)
                if (cont.isActive) cont.resume(false)
            }
        }

    private fun launchApp(pkg: String) {
        if (pkg.isBlank()) throw IllegalStateException("未指定应用包名")
        val intent = packageManager.getLaunchIntentForPackage(pkg)
            ?: throw IllegalStateException("未找到应用：$pkg")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun performKey(action: String) {
        val id = when (action) {
            "HOME" -> GLOBAL_ACTION_HOME
            "RECENTS" -> GLOBAL_ACTION_RECENTS
            "BACK" -> GLOBAL_ACTION_BACK
            "NOTIF" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> GLOBAL_ACTION_BACK
        }
        performGlobalAction(id)
    }

    private suspend fun takeScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            throw IllegalStateException("系统版本低于 Android 11，不支持截图")
        }
        val dir = java.io.File(filesDir, "screenshots").apply { mkdirs() }
        val file = java.io.File(dir, "shot_${System.currentTimeMillis()}.png")
        val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            androidx.core.content.ContextCompat.getMainExecutor(this),
            object : TakeScreenshotCallback {                override fun onSuccess(screenshot: ScreenshotResult) {
                    val ok = runCatching {
                        val buffer = screenshot.hardwareBuffer
                        val bitmap = android.graphics.Bitmap.wrapHardwareBuffer(
                            buffer,
                            android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
                        ) ?: return@runCatching false
                        file.outputStream().use { out ->
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                        }
                    }.isSuccess
                    done.complete(ok)
                }

                override fun onFailure(errorCode: Int) {
                    done.complete(false)
                }
            }
        )
        if (!done.await()) throw IllegalStateException("截图失败")
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    fun screenWidth(): Int {
        @Suppress("DEPRECATION")
        return resources.displayMetrics.widthPixels
    }

    fun screenHeight(): Int {
        @Suppress("DEPRECATION")
        return resources.displayMetrics.heightPixels
    }

    // ------------------------------------------------------------------
    // 通知
    // ------------------------------------------------------------------

    private fun showRunningNotification(flowName: String?) {
        val nm = NotificationManagerCompat.from(this)
        if (flowName == null) {
            nm.cancel(NOTIF_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val stopIntent = PendingIntent.getBroadcast(
            this, 0,
            Intent(this, StopReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, AutoPassApp.CHANNEL_RUN)
            .setSmallIcon(R.drawable.ic_stat_autopass)
            .setContentTitle("AutoPass 正在运行")
            .setContentText(flowName)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "停止", stopIntent)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }

    private fun notifyFinished(record: RunRecord) {
        val nm = NotificationManagerCompat.from(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val text = when (record.status) {
            RunStatus.SUCCESS -> "已完成，用时 ${record.durationMs / 1000} 秒"
            RunStatus.FAILED -> "执行失败：${record.error}"
            RunStatus.STOPPED -> "已停止"
        }
        val n = NotificationCompat.Builder(this, AutoPassApp.CHANNEL_RUN)
            .setSmallIcon(R.drawable.ic_stat_autopass)
            .setContentTitle(record.flowName.ifBlank { "AutoPass" })
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { nm.notify(NOTIF_ID + 1, n) }
    }

    companion object {
        const val TAG = "AutoPass"
        const val NOTIF_ID = 1001

        @Volatile
        var instance: A11yService? = null

        val status = MutableStateFlow(ServiceStatus.DISABLED)
        val runState = MutableStateFlow(RunState.IDLE)
        val progress = MutableStateFlow<RunProgress?>(null)
        val recordedSteps = MutableStateFlow<List<Step>>(emptyList())
        val isRecording = MutableStateFlow(false)
        val message = MutableStateFlow<String?>(null)

        /** 当前操作坐标（px），悬浮层据此显示准星标记 */
        val marker = MutableStateFlow<Pair<Int, Int>?>(null)

        /** 最近一次广播的坐标（px）：👁 关掉再打开时立刻用它恢复显示 */
        @Volatile
        var lastMarkerPos: Pair<Int, Int>? = null

        /**
         * 正在运行的流程 id。不管运行是从悬浮层还是主界面发起，
         * 悬浮条都订阅它来同步：显示流程名、暂停时拖准星写回坐标的目标流程。
         */
        val runningFlowId = MutableStateFlow<String?>(null)

        /** takeRecordedSteps 的锁，保证录制结果只被一方消费 */
        private val recordLock = Any()

        /**
         * 原子地取走本次录制的结果并清空缓冲。
         * 完整界面和悬浮层都可能想消费录制结果，用这个方法保证只有一方拿到数据，不会重复添加。
         */
        fun takeRecordedSteps(): List<Step> = synchronized(recordLock) {
            val list = recordedSteps.value
            recordedSteps.value = emptyList()
            list
        }
    }
}

/** 通知栏「停止」按钮 */
class StopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        A11yService.instance?.stopRun()
    }
}
