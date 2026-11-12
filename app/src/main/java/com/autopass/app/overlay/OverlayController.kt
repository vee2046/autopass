package com.autopass.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.autopass.app.service.A11yService
import com.autopass.app.service.RunState

/** 准星取点的目标类型 */
enum class CrossMode(val label: String) {
    TAP("点击"),
    LONG_PRESS("长按"),
    SWIPE_START("滑动起点"),
    SWIPE_END("滑动终点")
}

/**
 * 悬浮控制层：运行控制条 / 录制控制条 / 准星取点。
 * 全部使用原生 View 实现，避免 Compose 挂载到系统窗口带来的生命周期问题。
 */
class OverlayController(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var runRoot: View? = null
    private var runParams: WindowManager.LayoutParams? = null
    private var runStatusView: TextView? = null

    private var recRoot: View? = null
    private var recParams: WindowManager.LayoutParams? = null
    private var recStatusView: TextView? = null

    private var crossRoot: View? = null
    private var crossParams: WindowManager.LayoutParams? = null
    private var crossPanel: View? = null
    private var crossPanelParams: WindowManager.LayoutParams? = null

    private var crossX = 0
    private var crossY = 0
    private var crossMode = CrossMode.TAP
    private var pickHandler: ((Float, Float, CrossMode) -> Unit)? = null

    val canDraw: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    private fun baseParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun pill(color: Int = 0xE6202433.toInt(), radius: Int = 22): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x33FFFFFF)
        }

    private fun chip(label: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = pill(0x33FFFFFF, 16)
            setOnClickListener { onClick() }
        }

    private fun statusText(): TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 13f
        setPadding(dp(4), 0, dp(8), 0)
        maxLines = 1
    }

    private fun dragHandle(): TextView = TextView(context).apply {
        text = "≡"
        setTextColor(0x99FFFFFF.toInt())
        textSize = 18f
        setPadding(dp(8), 0, dp(4), 0)
    }

    // ------------------------------------------------------------------
    // 运行控制条
    // ------------------------------------------------------------------

    fun showRunPanel() {
        if (runRoot != null) return
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = pill()
        }
        val handle = dragHandle()
        val status = statusText()
        val pause = chip("暂停") { A11yService.instance?.togglePause() }
        val stop = chip("停止") { A11yService.instance?.stopRun() }

        root.addView(handle)
        root.addView(status)
        root.addView(pause)
        root.addView(stop)
        runStatusView = status

        val p = baseParams().apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            // 默认贴近屏幕底部，避开顶部状态栏与列表
            y = (context.resources.displayMetrics.heightPixels - dp(110)).coerceAtLeast(dp(120))
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        runParams = p
        runRoot = root
        attachDrag(handle, root, p)
        runCatching { wm.addView(root, p) }
            .onFailure { runRoot = null }
    }

    fun updateRunPanel() {
        val root = runRoot ?: return
        val status = runStatusView ?: return
        status.text = runProgressText()
    }

    /** 运行结束后移除控制条，避免长期遮挡目标应用 */
    fun hideRunPanel() {
        runRoot?.let { runCatching { wm.removeView(it) } }
        runRoot = null
        runStatusView = null
        runParams = null
    }

    private fun runProgressText(): String {
        val prog = A11yService.progress.value
        val state = A11yService.runState.value
        if (state == RunState.IDLE) return "AutoPass 就绪"
        if (state == RunState.PAUSED) return "已暂停"
        if (prog == null) return "运行中"
        val loop = if (prog.loopTotal > 0) " ${prog.loopIndex}/${prog.loopTotal}" else ""
        val secs = prog.elapsedMs / 1000
        return "${prog.flowName} · ${prog.stepIndex}/${prog.totalSteps}$loop · ${secs}s"
    }

    // ------------------------------------------------------------------
    // 录制控制条
    // ------------------------------------------------------------------

    fun showRecordPanel(onPick: ((Float, Float, CrossMode) -> Unit)? = null) {
        if (onPick != null) pickHandler = onPick
        if (recRoot != null) return
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = pill()
        }
        val handle = dragHandle()
        val status = statusText().apply { text = "● 录制中" }
        val cross = chip("准星取点") { showCrosshair() }
        val done = chip("完成") { A11yService.instance?.setRecordingMode(false) }

        root.addView(handle)
        root.addView(status)
        root.addView(cross)
        root.addView(done)
        recStatusView = status

        val p = baseParams().apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(180)
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        recParams = p
        recRoot = root
        attachDrag(handle, root, p)
        runCatching { wm.addView(root, p) }
            .onFailure { recRoot = null }
    }

    fun updateRecordPanel() {
        val status = recStatusView ?: return
        val n = A11yService.recordedSteps.value.size
        status.text = "● 录制中 · $n 步"
    }

    fun hideRecordPanel() {
        recRoot?.let { runCatching { wm.removeView(it) } }
        recRoot = null
        recStatusView = null
    }

    // ------------------------------------------------------------------
    // 准星取点
    // ------------------------------------------------------------------

    fun showCrosshair(callback: ((Float, Float, CrossMode) -> Unit)? = null) {
        if (callback != null) pickHandler = callback
        if (crossRoot != null) return
        val size = dp(56)
        val view = CrosshairView(context)
        val p = baseParams().apply {
            width = size
            height = size
            gravity = Gravity.TOP or Gravity.START
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        crossX = dp(120)
        crossY = dp(400)
        p.x = crossX
        p.y = crossY
        crossParams = p
        crossRoot = view
        attachDrag(view, view, p, onMove = { x, y ->
            crossX = x
            crossY = y
        })
        runCatching { wm.addView(view, p) }.onFailure { crossRoot = null }
        showCrosshairPanel()
    }

    private fun showCrosshairPanel() {
        if (crossPanel != null) return
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = pill()
        }
        val modeLabel = TextView(context).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
            text = "当前：${crossMode.label}"
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        CrossMode.entries.forEach { mode ->
            val c = chip(mode.label) {
                crossMode = mode
                rebuildCrosshairPanel()
            }
            row.addView(c)
            row.addView(space())
        }
        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row2.addView(chip("添加") {
            val w = screenWidth()
            val h = screenHeight()
            val cx = crossX + dp(28)
            val cy = crossY + dp(28)
            pickHandler?.invoke(cx.toFloat() / w, cy.toFloat() / h, crossMode)
        })
        row2.addView(space())
        row2.addView(chip("关闭") { hideCrosshair() })
        row2.addView(space())

        root.addView(modeLabel)
        root.addView(row)
        root.addView(row2)

        val p = baseParams().apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(40)
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        crossPanelParams = p
        crossPanel = root
        runCatching { wm.addView(root, p) }.onFailure { crossPanel = null }
    }

    private fun rebuildCrosshairPanel() {
        crossPanel?.let { runCatching { wm.removeView(it) } }
        crossPanel = null
        showCrosshairPanel()
    }

    fun hideCrosshair() {
        crossRoot?.let { runCatching { wm.removeView(it) } }
        crossRoot = null
        crossPanel?.let { runCatching { wm.removeView(it) } }
        crossPanel = null
    }

    private fun space(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(6), dp(1))
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private fun attachDrag(
        handle: View,
        root: View,
        lp: WindowManager.LayoutParams,
        onMove: ((Int, Int) -> Unit)? = null
    ) {
        var startX = 0f
        var startY = 0f
        handle.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.rawX - lp.x
                    startY = ev.rawY - lp.y
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    lp.x = (ev.rawX - startX).toInt()
                    lp.y = (ev.rawY - startY).toInt()
                    runCatching { wm.updateViewLayout(root, lp) }
                    onMove?.invoke(lp.x, lp.y)
                    true
                }

                else -> false
            }
        }
    }

    fun screenWidth(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width()
        } else {
            @Suppress("DEPRECATION")
            context.resources.displayMetrics.widthPixels
        }
    }

    fun screenHeight(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.height()
        } else {
            @Suppress("DEPRECATION")
            context.resources.displayMetrics.heightPixels
        }
    }
}

/** 准星：圆环 + 十字 */
@SuppressLint("ViewConstructor")
class CrosshairView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0xEE2E5BFF.toInt()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x332E5BFF
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) / 2f
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, r - 4f, fill)
        canvas.drawCircle(cx, cy, r - 4f, paint)
        canvas.drawLine(cx - r, cy, cx + r, cy, paint)
        canvas.drawLine(cx, cy - r, cx, cy + r, paint)
    }
}
