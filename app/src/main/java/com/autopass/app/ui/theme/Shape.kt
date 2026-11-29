package com.autopass.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** 圆角：全功能页 20 / 胶囊条 26 / 卡片 14 / 按钮 14 */
val PanelShape = RoundedCornerShape(20.dp)
val BarShape = RoundedCornerShape(26.dp)
val CrosshairPanelShape = RoundedCornerShape(18.dp)
val BlockShape = RoundedCornerShape(14.dp)
val ButtonShape = RoundedCornerShape(14.dp)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = BlockShape,
    large = RoundedCornerShape(18.dp),
    extraLarge = PanelShape
)
