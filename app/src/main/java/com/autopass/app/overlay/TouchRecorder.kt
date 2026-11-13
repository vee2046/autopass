package com.autopass.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepType
import com.autopass.app.service.A11yService
import kotlin.math.hypot
import kotlin.math.max

/**
 * 录制器：在屏幕最上层放一个「透明 + 可触摸」的全屏窗口，
 * 直接把用户的触摸手势捕获下来，转成流程步骤。
 *
 * 为什么不用「触摸探索」（TYPE_VIEW_TOUCH_EXPLORED）：
 *  - 触摸探索必须由用户在系统「无障碍 → 触摸探索」里手动开启，App 无法自行打开；
 *  - 强行调用隐藏 API 在非系统 App 上会被拒绝（实测模拟器直接抛异常）；
 *  - 事件类型还必须在 serviceInfo 里声明才能收到，逻辑很脆。
 *
 * 全屏触摸层的优点：
 *  - 任何机型都能用，不依赖隐藏 API 和系统开关；
 *  - 录制期间下层应用收不到触摸，正好避免误操作；
 *  - 手势分类（点 / 长按 / 滑动）由我们自己判断，规则可控。
 */
class TouchRecorder(private val context: Context) {

    /** 每次识别出一个手势就回调一次 */
    var onStep: ((Step) -> Unit)? = null

    // 录制触摸层：无障碍服务在线时挂它的窗口（TYPE_ACCESSIBILITY_OVERLAY），
    // 否则游戏里这一层会被 setHideOverlayWindows 藏掉
    private val wm: WindowManager
        get() = (A11yService.instance ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null

    // 手势状态
    private var downX = 0f
    private var downY = 0f
    private var upX = 0f
    private var upY = 0f
    private var downTime = 0L
    private var moved = false
    private var multiTouch = false

    private val touchSlop by lazy {
        ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(12f)
    }
    private val longPressTimeout by lazy {
        ViewConfiguration.getLongPressTimeout().toLong().coerceAtLeast(400L)
    }

    val canRecord: Boolean
        get() = A11yService.instance != null || Settings.canDrawOverlays(context)

    /** 开始录制，返回是否成功（没有悬浮窗权限会失败） */
    @SuppressLint("ClickableViewAccessibility")
    fun start(): Boolean {
        if (view != null) return true
        if (!canRecord) return false

        val v = View(context)
        v.setOnTouchListener { _, event -> onTouch(event) }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        return runCatching { wm.addView(v, p) }.onSuccess {
            view = v
        }.isSuccess
    }

    /** 停止录制并移除触摸层 */
    fun stop() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    private fun overlayType(): Int = when {
        A11yService.instance != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else ->
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                upX = downX
                upY = downY
                downTime = SystemClock.uptimeMillis()
                moved = false
                multiTouch = false
            }

            MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true

            MotionEvent.ACTION_MOVE -> {
                upX = event.rawX
                upY = event.rawY
                if (hypot(upX - downX, upY - downY) > touchSlop) moved = true
            }

            MotionEvent.ACTION_UP -> {
                upX = event.rawX
                upY = event.rawY
                if (hypot(upX - downX, upY - downY) > touchSlop) moved = true
                val duration = SystemClock.uptimeMillis() - downTime
                emit(duration)
            }

            MotionEvent.ACTION_CANCEL -> {
                // 手势被系统打断，丢弃
            }
        }
        return true
    }

    /** 把一次手势转成步骤并回调 */
    private fun emit(durationMs: Long) {
        val w = screenWidth().toFloat().coerceAtLeast(1f)
        val h = screenHeight().toFloat().coerceAtLeast(1f)
        val step = when {
            // 多指手势暂不支持，直接忽略
            multiTouch -> return

            // 滑动：起点→终点
            moved -> Step(
                type = StepType.SWIPE,
                params = StepParams(
                    x = downX / w,
                    y = downY / h,
                    x2 = upX / w,
                    y2 = upY / h,
                    durationMs = max(220L, durationMs),
                    curve = false
                )
            )

            // 长按
            durationMs >= longPressTimeout -> Step(
                type = StepType.LONG_PRESS,
                params = StepParams(
                    x = downX / w,
                    y = downY / h,
                    holdMs = durationMs.coerceAtLeast(400L)
                )
            )

            // 普通点击
            else -> Step(
                type = StepType.TAP,
                params = StepParams(
                    x = downX / w,
                    y = downY / h,
                    holdMs = 60L
                )
            )
        }
        onStep?.invoke(step)
    }

    private fun screenWidth(): Int {
        @Suppress("DEPRECATION")
        return context.resources.displayMetrics.widthPixels
    }

    private fun screenHeight(): Int {
        @Suppress("DEPRECATION")
        return context.resources.displayMetrics.heightPixels
    }
}
