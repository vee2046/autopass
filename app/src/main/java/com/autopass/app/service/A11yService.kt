package com.autopass.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
class A11yService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val handler = Handler(Looper.getMainLooper())
    private val gestureLock = Mutex()

    private var runJob: Job? = null
    private var baseInfo: AccessibilityServiceInfo? = null

    // 录制缓冲
    private val recPoints = ArrayList<PointF>()
    private var recStart = 0L
    private var recLast = 0L
    private var recFinalizeJob: Job? = null

    private val app: AutoPassApp get() = applicationContext as AutoPassApp

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        status.value = ServiceStatus.ENABLED
        baseInfo = serviceInfo
        Log.i(TAG, "无障碍服务已连接")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        status.value = ServiceStatus.DISABLED
        runState.value = RunState.IDLE
        progress.value = null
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
    // 事件
    // ------------------------------------------------------------------

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (!isRecording.value) return
        // TYPE_TOUCH_EXPLORATION_GESTURE_END == TYPE_VIEW_TOUCH_EXPLORED (0x400)
        if (e.eventType != AccessibilityEvent.TYPE_TOUCH_EXPLORATION_GESTURE_END) return
        handleTouchExplored(e)
    }

    private fun handleTouchExplored(event: AccessibilityEvent) {
        val node = event.source ?: return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return
        val cx = rect.centerX().toFloat()
        val cy = rect.centerY().toFloat()
        val now = SystemClock.uptimeMillis()

        if (recPoints.isEmpty() || now - recLast > 420L) {
            flushRecording()
            recPoints.clear()
            recPoints.add(PointF(cx, cy))
            recStart = now
        } else {
            recPoints.add(PointF(cx, cy))
        }
        recLast = now

        recFinalizeJob?.cancel()
        recFinalizeJob = scope.launch {
            delay(360)
            flushRecording()
        }
    }

    /** 把缓冲的触摸点转成一个步骤 */
    private fun flushRecording() {
        if (recPoints.isEmpty()) return
        val pts = recPoints.toList()
        recPoints.clear()
        val dur = (recLast - recStart).coerceAtLeast(0L)
        val first = pts.first()
        val last = pts.last()
        val dist = hypot(last.x - first.x, last.y - first.y)
        val w = screenWidth().toFloat().coerceAtLeast(1f)
        val h = screenHeight().toFloat().coerceAtLeast(1f)

        val step = if (pts.size == 1 || dist < 26f) {
            Step(
                type = StepType.TAP,
                params = StepParams(x = first.x / w, y = first.y / h, holdMs = 60L)
            )
        } else {
            Step(
                type = StepType.SWIPE,
                params = StepParams(
                    x = first.x / w, y = first.y / h,
                    x2 = last.x / w, y2 = last.y / h,
                    durationMs = max(220L, dur),
                    curve = false
                )
            )
        }
        recordedSteps.value = recordedSteps.value + step
    }

    /**
     * 开关录制模式。触摸探索需要 FLAG_REQUEST_TOUCH_EXPLORATION，
     * 这里在运行时动态设置，避免平时总是占用触摸探索。
     */
    fun setRecordingMode(enabled: Boolean) {
        if (enabled) {
            val info = AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPE_TOUCH_EXPLORATION_GESTURE_END or
                    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            runCatching { serviceInfo = info }
                .onFailure { Log.w(TAG, "设置 serviceInfo 失败", it) }
            val ok = setTouchExploration(true)
            touchExploreAvailable.value = ok
            isRecording.value = true
            recPoints.clear()
            message.value = if (ok) "录制已开始" else "该机型不支持触摸录制，请使用准星取点"
        } else {
            recFinalizeJob?.cancel()
            flushRecording()
            isRecording.value = false
            runCatching { baseInfo?.let { serviceInfo = it } }
            setTouchExploration(false)
        }
    }

    /** 反射调用系统接口开关触摸探索（隐藏 API，失败即降级为准星模式） */
    private fun setTouchExploration(enable: Boolean): Boolean {
        return try {
            val m = AccessibilityService::class.java
                .getMethod("setTouchExplorationEnabled", java.lang.Boolean.TYPE)
            m.invoke(this, enable)
            true
        } catch (t: Throwable) {
            try {
                val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
                val m = android.view.accessibility.AccessibilityManager::class.java
                    .getMethod("setTouchExplorationEnabled", java.lang.Boolean.TYPE)
                m.invoke(am, enable)
                true
            } catch (t2: Throwable) {
                Log.w(TAG, "无法切换触摸探索: ${t2.message}")
                false
            }
        }
    }

    // ------------------------------------------------------------------
    // 运行
    // ------------------------------------------------------------------

    fun startRun(flow: Flow) {
        if (runJob?.isActive == true) {
            message.value = "已有任务正在运行"
            return
        }
        Log.i(TAG, "开始运行流程：${flow.name}（${flow.steps.size} 步）")
        runJob = scope.launch {
            val record = executeFlow(flow)
            app.store.addRun(record)
            app.store.markRun(flow.id)
            runState.value = RunState.IDLE
            progress.value = null
            showRunningNotification(null)
            if (app.settings.notifyOnFinish) {
                notifyFinished(record)
            }
        }
    }

    fun stopRun() {
        runJob?.cancel()
        runJob = null
        runState.value = RunState.IDLE
        progress.value = null
        showRunningNotification(null)
    }

    fun togglePause() {
        runState.value = if (runState.value == RunState.PAUSED) RunState.RUNNING else RunState.PAUSED
    }

    private suspend fun executeFlow(flow: Flow): RunRecord {
        Log.i(TAG, "执行流程 ${flow.name}，共 ${flow.steps.size} 步")
        val startedAt = System.currentTimeMillis()
        val stepRuns = ArrayList<StepRun>()
        var status = RunStatus.SUCCESS
        var error = ""
        var loopIndex = 0

        runState.value = RunState.RUNNING
        val maxLoops = when (flow.loopMode) {
            LoopMode.ONCE -> 1
            LoopMode.N_TIMES -> max(1, flow.loopCount)
            LoopMode.UNTIL_STOPPED -> Int.MAX_VALUE
        }
        showRunningNotification(flow.name)

        try {
            loop@ while (loopIndex < maxLoops) {
                loopIndex++
                for ((idx, step) in flow.steps.withIndex()) {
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
                        elapsedMs = System.currentTimeMillis() - startedAt,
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
                        status = RunStatus.FAILED
                        error = "第 ${idx + 1} 步（${step.type.label}）失败：$err"
                        break@loop
                    }
                }
                if (loopIndex < maxLoops && flow.loopIntervalMs > 0) {
                    delayInterruptible(flow.loopIntervalMs)
                }
            }
        } catch (ce: CancellationException) {
            status = RunStatus.STOPPED
            error = "已手动停止"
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
            if (!dispatchAndAwait(GestureDescription.Builder().addStroke(stroke).build())) {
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
            if (!dispatchAndAwait(GestureDescription.Builder().addStroke(stroke).build())) {
                throw IllegalStateException("滑动手势注入失败")
            }
            gestureGap()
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
        val touchExploreAvailable = MutableStateFlow(false)
        val message = MutableStateFlow<String?>(null)

        /** 当前操作坐标（px），悬浮层据此显示准星标记 */
        val marker = MutableStateFlow<Pair<Int, Int>?>(null)
    }
}

/** 通知栏「停止」按钮 */
class StopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        A11yService.instance?.stopRun()
    }
}
