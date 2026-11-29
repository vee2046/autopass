package com.autopass.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 准星取点的目标类型 */
enum class CrossMode(val label: String, val short: String) {
    TAP("点击", "点击"),
    LONG_PRESS("长按", "长按"),
    SWIPE_START("滑动起点", "起点"),
    SWIPE_END("滑动终点", "终点")
}

/** 准星十字线颜色：黑（压在明黄圆盘上切成四象限），与设计稿 screen 13 一致 */
const val CROSS_TINT = 0xFF1A1A1A.toInt()

/** 悬浮玻璃底：深色玻璃 92% 不透明 */
private const val GLASS_BG = 0xEA12161F.toInt()

/** 取点面板专用：浮在任意 App 之上，必须完全不透明 */
private const val PANEL_SOLID = 0xFF12161F.toInt()

/** 玻璃描边：白 9% */
private const val GLASS_BORDER = 0x17FFFFFF

/** 主文字色（与主题 text-1 对齐） */
private const val TEXT_1 = 0xFFE8ECF5.toInt()

/** 次文字色（与主题 text-2 对齐） */
private const val TEXT_2 = 0xCC9AA5B8.toInt()

/**
 * 悬浮控制层：准星取点 / 执行位置标记。
 * （运行控制条、录制控制条已并入悬浮窗 FloatingManager，这里只保留工具类悬浮层）
 * 全部使用原生 View 实现，避免 Compose 挂载到系统窗口带来的生命周期问题。
 *
 * 交互约定（竖版）：
 *  - 准星面板实时显示准星坐标（百分比 + 像素），可用方向键微调，可一键隐藏/显示准星
 */
class OverlayController(private val context: Context) {

    // 悬浮窗口的 WindowManager：无障碍服务在线时改用它的（TYPE_ACCESSIBILITY_OVERLAY），
    // 不受游戏 setHideOverlayWindows 隐藏影响；否则退回普通 TYPE_APPLICATION_OVERLAY。
    // 取点准星、执行位置标记都必须在这层，否则游戏里看不见。
    private val wm: WindowManager
        get() = (A11yService.instance ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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

    /** 暂停中标记可拖动；松手回调 (屏幕px x, y)，悬浮层据此把坐标写回当前步骤 */
    var onMarkerDrop: ((Int, Int) -> Unit)? = null
    private var markerPaused = false
    private var markerGrabDx = 0f
    private var markerGrabDy = 0f

    val canDraw: Boolean
        get() = A11yService.instance != null ||
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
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
        // 暂停中：标记变为可拖动（用户可微调当前步骤坐标），恢复/结束后变回只读
        scope.launch {
            A11yService.runState.collect { s ->
                markerPaused = s == RunState.PAUSED
                applyMarkerDraggable()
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

    private fun overlayType(): Int = when {
        // 无障碍服务在线：免悬浮窗权限，且不被游戏 setHideOverlayWindows 隐藏
        A11yService.instance != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else ->
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun pill(color: Int = GLASS_BG, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), GLASS_BORDER)
        }

    /** 竖版面板容器 */
    private fun panelRoot(color: Int = GLASS_BG): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(10), dp(8), dp(10), dp(10))
        background = pill(color)
    }

    private fun chip(label: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(TEXT_1)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = pill(0x1AFFFFFF, 16)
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

    /** 自绘方向箭头（居中单颗） */
    private fun arrowChip(dir: Int, onClick: () -> Unit): View =
        ArrowView(context, dir).apply {
            background = pill(0x1AFFFFFF, 16)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(40))
        }

    /** 自绘方向箭头（行内等宽分布） */
    private fun arrowChipW(dir: Int, onClick: () -> Unit): View =
        ArrowView(context, dir).apply {
            background = pill(0x1AFFFFFF, 16)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
            }
        }

    private fun title(text: String): TextView = TextView(context).apply {
        setTextColor(TEXT_1)
        textSize = 14f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(4))
    }

    private fun row(gravityCenter: Boolean = true): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = if (gravityCenter) Gravity.CENTER else Gravity.CENTER_VERTICAL
    }

    // ------------------------------------------------------------------
    // 取点回调
    // ------------------------------------------------------------------

    /**
     * 注册 / 更新「准星取点」的回调。
     * 运行控制条、录制控制条都已并入悬浮窗（FloatingManager），
     * 这里只保留准星取点和执行位置标记；谁开启录制，谁注册自己的回调。
     */
    fun setPickHandler(callback: ((Float, Float, CrossMode) -> Unit)?) {
        pickHandler = callback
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
            val view = CrosshairView(context, CROSS_TINT)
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
        // 取点面板浮在任意 App 之上，底下可能是彩色界面 —— 用不透明底，避免内容透出来干扰读数。
        val root = panelRoot(PANEL_SOLID)

        root.addView(fullWidth(title("准星取点 · ${crossMode.label}")))

        // 坐标显示
        val pos = TextView(context).apply {
            setTextColor(TEXT_2)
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

        // 方向微调（自绘箭头，不使用 Unicode 字符）
        val upRow = row()
        upRow.addView(arrowChip(0) { nudge(0, -1) })
        root.addView(upRow)
        val moveRow = row()
        moveRow.addView(arrowChipW(1) { nudge(-1, 0) })
        moveRow.addView(arrowChipW(2) { nudge(0, 1) })
        moveRow.addView(arrowChipW(3) { nudge(1, 0) })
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
            // 固定宽度：wrap_content + weight 行会让行内 chip 撑满整屏（实测 780px），
            // 设计稿要求 200dp 窄面板底部居中。
            width = dp(200)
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
            // 黑色十字 + 明黄实心底盘，深色游戏画面上最清晰
            view = CrosshairView(context, CROSS_TINT)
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
            runCatching { wm.addView(view, p) }
                .onSuccess { applyMarkerDraggable() }
                .onFailure {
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

    /**
     * 暂停中标记可拖动（去掉 FLAG_NOT_TOUCHABLE + 挂触摸监听），
     * 恢复执行 / 结束后变回只读，避免干扰正常操作。
     */
    private fun applyMarkerDraggable() {
        val v = markerView ?: return
        val p = markerParams ?: return
        v.setOnTouchListener(if (markerPaused) markerTouchListener else null)
        val newFlags = if (markerPaused) {
            p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (newFlags != p.flags) {
            p.flags = newFlags
            runCatching { wm.updateViewLayout(v, p) }
        }
    }

    /** 标记拖动：窗口实时跟手，松手把标记中心（屏幕px）回调出去 */
    private val markerTouchListener = View.OnTouchListener { _, ev ->
        val v = markerView ?: return@OnTouchListener false
        val p = markerParams ?: return@OnTouchListener false
        val size = p.width
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                markerGrabDx = ev.rawX - (p.x + size / 2f)
                markerGrabDy = ev.rawY - (p.y + size / 2f)
                true
            }

            MotionEvent.ACTION_MOVE -> {
                p.x = (ev.rawX - markerGrabDx - size / 2f).toInt()
                p.y = (ev.rawY - markerGrabDy - size / 2f).toInt()
                runCatching { wm.updateViewLayout(v, p) }
                true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onMarkerDrop?.invoke(p.x + size / 2, p.y + size / 2)
                true
            }

            else -> false
        }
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

/** 准星：明黄色实心圆盘 + 黑色十字（不描边圆环，十字直接把黄盘切成四象限） */@SuppressLint("ViewConstructor")
class CrosshairView(context: Context, private val tint: Int = CROSS_TINT) : View(context) {
    // 注意：参数名不能叫 color —— 在 Paint.apply { } 里 color 会解析到 Paint.color 自身（隐式 receiver 优先），
    // 导致 this.color = color 变成自赋值，描边永远是黑色。
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        this.color = tint
    }

    /** 明黄色实心背景（完全不透明），深色画面上也能看清 */
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = 0xFFFFF200.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) / 2f
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, r - 4f, fill)
        canvas.drawLine(cx - r, cy, cx + r, cy, paint)
        canvas.drawLine(cx, cy - r, cx, cy + r, paint)
    }
}

/**
 * 方向箭头（自绘，不用 Unicode 字符 —— 不同系统字形粗细不一，且部分 ROM 缺字）。
 * dir：0=上 1=左 2=下 3=右
 */
@SuppressLint("ViewConstructor")
class ArrowView(context: Context, private val dir: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = TEXT_1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.22f
        val path = Path()
        when (dir) {
            0 -> { path.moveTo(cx - r, cy + r); path.lineTo(cx, cy - r); path.lineTo(cx + r, cy + r) }
            1 -> { path.moveTo(cx + r, cy - r); path.lineTo(cx - r, cy); path.lineTo(cx + r, cy + r) }
            2 -> { path.moveTo(cx - r, cy - r); path.lineTo(cx, cy + r); path.lineTo(cx + r, cy - r) }
            else -> { path.moveTo(cx - r, cy - r); path.lineTo(cx + r, cy); path.lineTo(cx - r, cy + r) }
        }
        canvas.drawPath(path, p)
    }
}
