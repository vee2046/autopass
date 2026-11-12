package com.autopass.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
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
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 准星取点的目标类型 */
enum class CrossMode(val label: String, val short: String) {
    TAP("点击", "点击"),
    LONG_PRESS("长按", "长按"),
    SWIPE_START("滑动起点", "起点"),
    SWIPE_END("滑动终点", "终点")
}

/**
 * 悬浮控制层：运行控制条 / 录制控制条 / 准星取点。
 * 全部使用原生 View 实现，避免 Compose 挂载到系统窗口带来的生命周期问题。
 *
 * 交互约定（竖版）：
 *  - 所有悬浮面板都是竖向窄条，方便贴在屏幕边缘，不大面积遮挡目标应用
 *  - 准星面板实时显示准星坐标（百分比 + 像素），可用方向键微调，可一键隐藏/显示准星
 */
class OverlayController(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var runRoot: View? = null
    private var runParams: WindowManager.LayoutParams? = null
    private var runStatusView: TextView? = null
    private var runTicker: Job? = null

    private var recRoot: View? = null
    private var recParams: WindowManager.LayoutParams? = null
    private var recStatusView: TextView? = null
    private var recTicker: Job? = null

    private var crossView: CrosshairView? = null
    private var crossParams: WindowManager.LayoutParams? = null
    private var crossPanel: View? = null
    private var crossPanelParams: WindowManager.LayoutParams? = null
    private var crossPosView: TextView? = null
    private var crossToggleBtn: TextView? = null

    /** 准星中心（像素） */
    private var crossCx = 0
    private var crossCy = 0
    private var crossSize = 0
    private var crossMode = CrossMode.TAP
    private var crossAttached = false
    private var pickHandler: ((Float, Float, CrossMode) -> Unit)? = null

    /** 执行时跟随当前步骤位置的标记 */
    private var markerView: CrosshairView? = null
    private var markerParams: WindowManager.LayoutParams? = null

    val canDraw: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    init {
        // 跟随执行中的点击位置，显示一个只读的准星标记
        scope.launch {
            A11yService.marker.collect { pos ->
                if (pos == null) hideMarker() else showMarker(pos.first, pos.second)
            }
        }

        // 运行状态 → 控制条的显示 / 刷新 / 回收。
        // 注意：App 打开后会自动退到后台，Compose 界面在后台不再收集状态流，
        // 所以运行控制条的生命周期必须由这个常驻的原生层自己管，不能交给 Activity。
        scope.launch {
            A11yService.runState.collect { state ->
                when (state) {
                    RunState.RUNNING, RunState.PAUSED -> {
                        showRunPanel()
                        startRunTicker()
                    }

                    RunState.IDLE -> {
                        // 结束后延迟移除，避免长期遮挡目标应用
                        runTicker?.cancel()
                        runTicker = null
                        if (runRoot != null) {
                            scope.launch {
                                delay(3000)
                                if (A11yService.runState.value == RunState.IDLE) hideRunPanel()
                            }
                        }
                    }
                }
            }
        }

        // 录制状态 → 录制控制条
        scope.launch {
            A11yService.isRecording.collect { rec ->
                if (rec) {
                    showRecordPanel()
                    startRecTicker()
                } else {
                    recTicker?.cancel()
                    recTicker = null
                    hideRecordPanel()
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 基础样式
    // ------------------------------------------------------------------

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

    private fun pill(color: Int = 0xE6202433.toInt(), radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x33FFFFFF)
        }

    /** 竖版面板容器 */
    private fun panelRoot(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(10), dp(8), dp(10), dp(10))
        background = pill()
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

    /** 撑满面板宽度的按钮 */
    private fun fullWidth(v: View): View {
        v.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return v
    }

    /** 同一行内等宽分布的按钮 */
    private fun chipW(label: String, onClick: () -> Unit): TextView {
        val t = chip(label, onClick)
        t.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(3)
            marginEnd = dp(3)
        }
        return t
    }

    private fun title(text: String): TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(4))
    }

    private fun statusText(): TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        maxLines = 3
        maxWidth = dp(150)
        setPadding(0, 0, 0, dp(6))
    }

    private fun dragHandle(): TextView = TextView(context).apply {
        text = "≡"
        setTextColor(0x99FFFFFF.toInt())
        textSize = 18f
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(2))
    }

    private fun row(gravityCenter: Boolean = true): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = if (gravityCenter) Gravity.CENTER else Gravity.CENTER_VERTICAL
    }

    // ------------------------------------------------------------------
    // 运行控制条（竖版）
    // ------------------------------------------------------------------

    fun showRunPanel() {
        if (runRoot != null) return
        val root = panelRoot()
        val handle = dragHandle()
        val status = statusText()
        val pause = chip("暂停") { A11yService.instance?.togglePause() }
        val stop = chip("停止") { A11yService.instance?.stopRun() }

        root.addView(handle)
        root.addView(fullWidth(status))
        root.addView(fullWidth(pause))
        root.addView(fullWidth(stop))
        runStatusView = status

        val p = baseParams().apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            // 竖版面板较高，默认贴近屏幕底部
            y = (context.resources.displayMetrics.heightPixels - dp(190)).coerceAtLeast(dp(60))
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        runParams = p
        runRoot = root
        attachDrag(handle, root, p)
        runCatching { wm.addView(root, p) }
            .onFailure { runRoot = null }
    }

    fun updateRunPanel() {
        val status = runStatusView ?: return
        status.text = runProgressText()
    }

    /** 运行中每 500ms 刷新一次进度文本（由常驻层自己驱动，不依赖 Activity） */
    private fun startRunTicker() {
        if (runTicker?.isActive == true) return
        runTicker = scope.launch {
            while (true) {
                updateRunPanel()
                delay(500)
            }
        }
    }

    /** 运行结束后移除控制条，避免长期遮挡目标应用 */
    fun hideRunPanel() {
        runTicker?.cancel()
        runTicker = null
        runRoot?.let { runCatching { wm.removeView(it) } }
        runRoot = null
        runStatusView = null
        runParams = null
    }

    private fun runProgressText(): String {
        val prog = A11yService.progress.value
        val state = A11yService.runState.value
        if (state == RunState.IDLE) return "AutoPass\n就绪"
        if (state == RunState.PAUSED) return "已暂停"
        if (prog == null) return "运行中"
        val loop = if (prog.loopTotal > 0) "\n${prog.loopIndex}/${prog.loopTotal} 轮" else ""
        val secs = prog.elapsedMs / 1000
        return "${prog.flowName}\n${prog.stepIndex}/${prog.totalSteps} 步 · ${secs}s$loop"
    }

    // ------------------------------------------------------------------
    // 录制控制条（竖版）
    // ------------------------------------------------------------------

    fun showRecordPanel(onPick: ((Float, Float, CrossMode) -> Unit)? = null) {
        if (onPick != null) pickHandler = onPick
        if (recRoot != null) return
        val root = panelRoot()
        val handle = dragHandle()
        val status = statusText().apply { text = "● 录制中" }
        val cross = chip("准星取点") { showCrosshair() }
        val done = chip("完成") { A11yService.instance?.setRecordingMode(false) }

        root.addView(handle)
        root.addView(fullWidth(status))
        root.addView(fullWidth(cross))
        root.addView(fullWidth(done))
        recStatusView = status

        val p = baseParams().apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = (context.resources.displayMetrics.heightPixels - dp(180)).coerceAtLeast(dp(60))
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
        status.text = "● 录制中\n已录 $n 步"
    }

    /** 录制中每 500ms 刷新一次已录步数 */
    private fun startRecTicker() {
        if (recTicker?.isActive == true) return
        recTicker = scope.launch {
            while (true) {
                updateRecordPanel()
                delay(500)
            }
        }
    }

    fun hideRecordPanel() {
        recTicker?.cancel()
        recTicker = null
        recRoot?.let { runCatching { wm.removeView(it) } }
        recRoot = null
        recStatusView = null
    }

    // ------------------------------------------------------------------
    // 准星取点（竖版面板 + 可拖动准星）
    // ------------------------------------------------------------------

    fun showCrosshair(callback: ((Float, Float, CrossMode) -> Unit)? = null) {
        if (callback != null) pickHandler = callback
        if (crossSize == 0) {
            crossSize = dp(56)
            crossCx = screenWidth() / 2
            crossCy = screenHeight() / 2
        }
        if (crossView == null) {
            val view = CrosshairView(context, 0xEE2E5BFF.toInt())
            crossView = view
            crossParams = baseParams().apply {
                width = crossSize
                height = crossSize
                gravity = Gravity.TOP or Gravity.START
                flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            attachDrag(view, view, crossParams!!, onMove = { x, y ->
                crossCx = x + crossSize / 2
                crossCy = y + crossSize / 2
                updateCrossPosText()
            })
        }
        attachCrosshair()
        showCrosshairPanel()
    }

    private fun attachCrosshair() {
        if (crossAttached) return
        val view = crossView ?: return
        val p = crossParams ?: return
        p.x = crossCx - crossSize / 2
        p.y = crossCy - crossSize / 2
        runCatching { wm.addView(view, p) }
            .onSuccess { crossAttached = true }
    }

    private fun detachCrosshair() {
        if (!crossAttached) return
        crossView?.let { runCatching { wm.removeView(it) } }
        crossAttached = false
    }

    private fun showCrosshairPanel() {
        if (crossPanel != null) return
        val root = panelRoot()

        root.addView(fullWidth(title("准星取点 · ${crossMode.label}")))

        // 坐标显示
        val pos = TextView(context).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        }
        crossPosView = pos
        root.addView(fullWidth(pos))
        updateCrossPosText()

        // 模式选择（每行两个）
        val modes = CrossMode.entries.toList()
        for (i in modes.indices step 2) {
            val r = row()
            r.addView(chipW(modes[i].short) {
                crossMode = modes[i]
                rebuildCrosshairPanel()
            })
            modes.getOrNull(i + 1)?.let {
                r.addView(chipW(it.short) {
                    crossMode = it
                    rebuildCrosshairPanel()
                })
            }
            root.addView(r)
        }

        // 方向微调
        val upRow = row()
        upRow.addView(chip("↑") { nudge(0, -1) })
        root.addView(upRow)
        val moveRow = row()
        moveRow.addView(chipW("←") { nudge(-1, 0) })
        moveRow.addView(chipW("↓") { nudge(0, 1) })
        moveRow.addView(chipW("→") { nudge(1, 0) })
        root.addView(moveRow)

        // 操作按钮
        val actionRow = row()
        actionRow.addView(chipW("添加") { pickCurrentCrosshair() })
        val toggle = chipW(if (crossAttached) "隐藏" else "显示") { toggleCrosshair() }
        crossToggleBtn = toggle
        actionRow.addView(toggle)
        actionRow.addView(chipW("关闭") { hideCrosshair() })
        root.addView(actionRow)

        val p = baseParams().apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(16)
            flags = flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        crossPanelParams = p
        crossPanel = root
        runCatching { wm.addView(root, p) }.onFailure { crossPanel = null }
    }

    private fun rebuildCrosshairPanel() {
        crossPanel?.let { runCatching { wm.removeView(it) } }
        crossPanel = null
        crossToggleBtn = null
        showCrosshairPanel()
    }

    /** 隐藏 / 显示准星（面板保留，方便继续用方向键调整） */
    private fun toggleCrosshair() {
        if (crossAttached) {
            detachCrosshair()
        } else {
            attachCrosshair()
        }
        crossToggleBtn?.text = if (crossAttached) "隐藏" else "显示"
    }

    /** 按当前准星位置添加一个步骤 */
    private fun pickCurrentCrosshair() {
        val w = screenWidth()
        val h = screenHeight()
        if (w <= 0 || h <= 0) return
        pickHandler?.invoke(crossCx.toFloat() / w, crossCy.toFloat() / h, crossMode)
    }

    /** 方向微调：dx/dy 为屏幕百分比步长 */
    private fun nudge(dx: Int, dy: Int) {
        val w = screenWidth()
        val h = screenHeight()
        if (w <= 0 || h <= 0) return
        crossCx = (crossCx + dx * w / 100).coerceIn(0, w)
        crossCy = (crossCy + dy * h / 100).coerceIn(0, h)
        val p = crossParams
        if (crossAttached && p != null) {
            p.x = crossCx - crossSize / 2
            p.y = crossCy - crossSize / 2
            runCatching { wm.updateViewLayout(crossView, p) }
        }
        updateCrossPosText()
    }

    private fun updateCrossPosText() {
        val v = crossPosView ?: return
        val w = screenWidth()
        val h = screenHeight()
        if (w <= 0 || h <= 0) return
        val px = crossCx.toFloat() / w * 100f
        val py = crossCy.toFloat() / h * 100f
        v.text = String.format(Locale.getDefault(), "X %.1f%% · %dpx\nY %.1f%% · %dpx", px, crossCx, py, crossCy)
    }

    fun hideCrosshair() {
        detachCrosshair()
        crossView = null
        crossPanel?.let { runCatching { wm.removeView(it) } }
        crossPanel = null
        crossPosView = null
        crossToggleBtn = null
    }

    // ------------------------------------------------------------------
    // 执行位置标记
    // ------------------------------------------------------------------

    private fun showMarker(x: Int, y: Int) {
        if (!canDraw) return
        val size = dp(40)
        var view = markerView
        var p = markerParams
        if (view == null || p == null) {
            view = CrosshairView(context, 0xFFFF9500.toInt())
            p = baseParams().apply {
                width = size
                height = size
                gravity = Gravity.TOP or Gravity.START
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
            p.x = x - size / 2
            p.y = y - size / 2
            markerView = view
            markerParams = p
            runCatching { wm.addView(view, p) }.onFailure {
                markerView = null
                markerParams = null
            }
            return
        }
        p.x = x - size / 2
        p.y = y - size / 2
        runCatching { wm.updateViewLayout(view, p) }
    }

    private fun hideMarker() {
        markerView?.let { runCatching { wm.removeView(it) } }
        markerView = null
        markerParams = null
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
        handle.setOnTouchListener { _, ev ->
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
class CrosshairView(context: Context, private val tint: Int = 0xEE2E5BFF.toInt()) : View(context) {
    // 注意：参数名不能叫 color —— 在 Paint.apply { } 里 color 会解析到 Paint.color 自身（隐式 receiver 优先），
    // 导致 this.color = color 变成自赋值，描边永远是黑色。
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        this.color = tint
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = (tint and 0x00FFFFFF) or 0x33000000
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
