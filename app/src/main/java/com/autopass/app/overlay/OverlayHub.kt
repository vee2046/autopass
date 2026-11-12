package com.autopass.app.overlay

import android.content.Context

/** 全局悬浮层入口 */
object OverlayHub {
    private var controller: OverlayController? = null

    fun init(context: Context) {
        if (controller == null) controller = OverlayController(context.applicationContext)
    }

    fun get(context: Context): OverlayController {
        if (controller == null) controller = OverlayController(context.applicationContext)
        return controller!!
    }
}
