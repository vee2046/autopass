package com.autopass.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.autopass.app.model.StepType

/**
 * 7 种步骤类型的识别色。
 *
 * 全局统一：编辑器的步骤时间轴、步骤列表、悬浮面板的步骤行、运行记录的步骤结果，
 * 用的都是这一份颜色。看到颜色就知道动作类型，不用读文字。
 */
object StepColors {
    val Tap = Color(0xFF4C8DFF)
    val LongPress = Color(0xFFA78BFA)
    val Swipe = Color(0xFF2FD3A5)
    val Wait = Color(0xFF8A93A6)
    val LaunchApp = Color(0xFFFFA657)
    val Key = Color(0xFF38BDF8)
    val Screenshot = Color(0xFFF472B6)

    /** 类型 → 颜色 */
    fun of(type: StepType): Color = when (type) {
        StepType.TAP -> Tap
        StepType.LONG_PRESS -> LongPress
        StepType.SWIPE -> Swipe
        StepType.WAIT -> Wait
        StepType.LAUNCH_APP -> LaunchApp
        StepType.KEY -> Key
        StepType.SCREENSHOT -> Screenshot
    }
}
