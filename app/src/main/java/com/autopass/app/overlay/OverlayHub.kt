package com.autopass.app.overlay

import android.content.Context

/** 全局悬浮层入口 */
object OverlayHub {
    private var controller: OverlayController? = null

    /**
     * 悬浮层「穿透触摸」开关。
     *
     * 无障碍注入的手势是屏幕绝对坐标，落点由最上层可触摸窗口接收 ——
     * 悬浮面板正压在目标上时，自动点击会打在面板自己身上（点中面板的按钮、
     * 甚至把面板下方的 App 拉回前台），目标 App 根本收不到这次点击。
     *
     * 所以在手势注入的那几十~几百毫秒里，把悬浮窗临时置为 FLAG_NOT_TOUCHABLE，
     * 让点击穿过悬浮层落到下层 App。
     *
     * 监听器是**同步**调用的：必须在手势注入之前生效、注入结束后立刻恢复，
     * 走异步回调会赶不上注入时机。
     */
    private var passThrough = false
    private val listeners = LinkedHashSet<(Boolean) -> Unit>()

    val isPassThrough: Boolean get() = passThrough

    fun setPassThrough(on: Boolean) {
        if (passThrough == on) return
        passThrough = on
        listeners.toList().forEach { it(on) }
    }

    /** 注册穿透监听；注册时会立刻同步一次当前状态 */
    fun addPassThroughListener(l: (Boolean) -> Unit) {
        listeners += l
        l(passThrough)
    }

    fun removePassThroughListener(l: (Boolean) -> Unit) {
        listeners -= l
    }

    fun init(context: Context) {
        if (controller == null) controller = OverlayController(context.applicationContext)
    }

    fun get(context: Context): OverlayController {
        if (controller == null) controller = OverlayController(context.applicationContext)
        return controller!!
    }
}
