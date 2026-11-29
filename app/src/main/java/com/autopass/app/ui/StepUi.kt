package com.autopass.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepType
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.MonoTextStyle
import com.autopass.app.util.Format

/** 步骤的一行摘要文案 */
fun stepSummary(step: Step): String = when (step.type) {
    StepType.TAP -> "点击 (${Format.percent(step.params.x)}, ${Format.percent(step.params.y)})"
    StepType.LONG_PRESS ->
        "长按 ${step.params.holdMs}ms (${Format.percent(step.params.x)}, ${Format.percent(step.params.y)})"

    StepType.SWIPE ->
        "滑动 (${Format.percent(step.params.x)},${Format.percent(step.params.y)}) → " +
                "(${Format.percent(step.params.x2)},${Format.percent(step.params.y2)}) ${step.params.durationMs}ms"

    StepType.WAIT -> "等待 ${step.params.durationMs}ms"
    StepType.LAUNCH_APP -> "启动 ${step.params.packageName.ifBlank { "未指定应用" }}"
    StepType.KEY -> "按键 ${step.params.keyAction}"
    StepType.SCREENSHOT -> "截图"
}

/** 新建步骤时的默认参数 */
fun defaultStep(type: StepType): Step = when (type) {
    StepType.TAP -> Step(type = type)
    StepType.LONG_PRESS -> Step(type = type, params = StepParams(x = 0.5f, y = 0.5f, holdMs = 600))
    StepType.SWIPE -> Step(
        type = type,
        params = StepParams(x = 0.5f, y = 0.8f, x2 = 0.5f, y2 = 0.25f, durationMs = 400)
    )

    StepType.WAIT -> Step(type = type, params = StepParams(durationMs = 1000))
    StepType.LAUNCH_APP -> Step(type = type)
    StepType.KEY -> Step(type = type)
    StepType.SCREENSHOT -> Step(type = type)
}

/**
 * 比例滑杆行。
 *
 * 原来是把标签和百分比拼在一行文字里（"X 坐标：52.3%"），
 * 滑杆本身没有读数，右边挂一个等宽百分比才能一眼看出精确位置。
 */
@Composable
fun RatioSliderRow(
    label: String,
    value: Float,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    val c = AppColors.current
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = c.text2
            )
            Text(
                Format.percent(value),
                style = MonoTextStyle.copy(fontSize = 12.sp),
                fontWeight = FontWeight.SemiBold,
                color = c.text1
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = c.brand,
                activeTrackColor = c.brand,
                inactiveTrackColor = c.surface3
            )
        )
    }
}
