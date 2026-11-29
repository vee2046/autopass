package com.autopass.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * AutoPass 设计 token —— 深色 / 浅色两套色板。
 *
 * 与 docs/ui-redesign/tokens.css 一一对应，改这里要同步改那边。
 * 关键决策：**关闭 Android 12+ 动态取色**。
 * 原来的 dynamicLightColorScheme 会用系统壁纸色覆盖品牌蓝，
 * 在强调「品牌识别」的悬浮层里会导致同一条流程在不同手机上颜色都不一样。
 */

// —— 品牌 ——
val BrandDark = Color(0xFF4C8DFF)
val BrandLight = Color(0xFF2563EB)
val BrandInkDark = Color(0xFF04122B)
val BrandInkLight = Color(0xFFFFFFFF)

// —— 背景层级（深→浅）——
val BgDark = Color(0xFF0B0E14)
val Surface1Dark = Color(0xFF12161F)
val Surface2Dark = Color(0xFF1A1F2B)
val Surface3Dark = Color(0xFF232936)
val Surface4Dark = Color(0xFF2C3442)

val BgLight = Color(0xFFF5F7FA)
val Surface1Light = Color(0xFFFFFFFF)
val Surface2Light = Color(0xFFF1F4F9)
val Surface3Light = Color(0xFFE7ECF3)
val Surface4Light = Color(0xFFD8E0EA)

// —— 描边 ——
val BorderDark = Color(0xFF2A3140)
val BorderStrongDark = Color(0xFF3A4354)
val BorderLight = Color(0xFFDCE3ED)
val BorderStrongLight = Color(0xFFC3CEDD)

// —— 文字（text-3 已调到 WCAG AA ≥ 4.5:1）——
val Text1Dark = Color(0xFFE8ECF5)
val Text2Dark = Color(0xFF9AA5B8)
val Text3Dark = Color(0xFF7C879A)
val Text1Light = Color(0xFF101828)
val Text2Light = Color(0xFF4A5568)
val Text3Light = Color(0xFF6C7586)

// —— 语义状态 ——
val RunDark = Color(0xFF2FD3A5)
val RunLight = Color(0xFF0F9D76)
val PauseDark = Color(0xFFFFB020)
val PauseLight = Color(0xFFB45309)
val RecDark = Color(0xFFFF4D5E)
val RecLight = Color(0xFFDC2626)
val DangerDark = Color(0xFFFF6B76)
val DangerLight = Color(0xFFDC2626)
val OkDark = Color(0xFF35D07F)
val OkLight = Color(0xFF15803D)

/** 执行位置准星的产品识别色：必须在任何 App 背景上都一眼可见，所以明黄且两个主题都用 */
val CrosshairYellow = Color(0xFFFFF200)
val CrosshairYellowLight = Color(0xFFB58900)
