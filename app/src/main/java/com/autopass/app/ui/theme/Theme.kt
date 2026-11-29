package com.autopass.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Material3 的 colorScheme 只有 20 个槽位，装不下「运行 / 暂停 / 录制 / 危险 / 准星」
 * 这一整套语义色。悬浮层里这几种颜色是**状态识别**（蓝色 = 引擎在跑，琥珀 = 进度被冻住），
 * 不能再塞进 primary / error 里凑合，所以单独开一份 [AutoPassColors]。
 */
@Immutable
data class AutoPassColors(
    val isDark: Boolean,
    val brand: Color,
    val onBrand: Color,
    val brandSoft: Color,
    val run: Color,
    val pause: Color,
    val rec: Color,
    val danger: Color,
    val ok: Color,
    val crosshair: Color,
    val bg: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val surface4: Color,
    val border: Color,
    val borderStrong: Color,
    val text1: Color,
    val text2: Color,
    val text3: Color,
    val glassBg: Color,
    val glassBorder: Color,
    val hairline: Color
)

private val DarkColors = AutoPassColors(
    isDark = true,
    brand = BrandDark,
    onBrand = BrandInkDark,
    brandSoft = Color(0x244C8DFF),
    run = RunDark,
    pause = PauseDark,
    rec = RecDark,
    danger = DangerDark,
    ok = OkDark,
    crosshair = CrosshairYellow,
    bg = BgDark,
    surface1 = Surface1Dark,
    surface2 = Surface2Dark,
    surface3 = Surface3Dark,
    surface4 = Surface4Dark,
    border = BorderDark,
    borderStrong = BorderStrongDark,
    text1 = Text1Dark,
    text2 = Text2Dark,
    text3 = Text3Dark,
    glassBg = Color(0xEA12161F),
    glassBorder = Color(0x17FFFFFF),
    hairline = Color(0x12FFFFFF)
)

private val LightColors = AutoPassColors(
    isDark = false,
    brand = BrandLight,
    onBrand = BrandInkLight,
    brandSoft = Color(0x1A2563EB),
    run = RunLight,
    pause = PauseLight,
    rec = RecLight,
    danger = DangerLight,
    ok = OkLight,
    crosshair = CrosshairYellowLight,
    bg = BgLight,
    surface1 = Surface1Light,
    surface2 = Surface2Light,
    surface3 = Surface3Light,
    surface4 = Surface4Light,
    border = BorderLight,
    borderStrong = BorderStrongLight,
    text1 = Text1Light,
    text2 = Text2Light,
    text3 = Text3Light,
    glassBg = Color(0xEAFFFFFF),
    glassBorder = Color(0x1A101828),
    hairline = Color(0x14101828)
)

val LocalAutoPassColors = staticCompositionLocalOf { DarkColors }

/** 取语义色：AutoPassColors.current.xxx */
object AppColors {
    val current: AutoPassColors
        @Composable @ReadOnlyComposable get() = LocalAutoPassColors.current
}

/**
 * App 主题。
 *
 * **刻意不使用 dynamicLightColorScheme / dynamicDarkColorScheme**：
 * Android 12+ 的动态取色会用系统壁纸色覆盖品牌蓝，悬浮层在别人手机上会变成
 * 完全不同的颜色，破坏「品牌识别 + 状态识别」两套用色规则。这里固定深/浅两套。
 */
@Composable
fun AutoPassTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.brand,
            onPrimary = colors.onBrand,
            primaryContainer = colors.brandSoft,
            onPrimaryContainer = colors.brand,
            secondary = colors.run,
            onSecondary = colors.bg,
            tertiary = colors.pause,
            background = colors.bg,
            onBackground = colors.text1,
            surface = colors.surface1,
            onSurface = colors.text1,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.text2,
            surfaceContainerHighest = colors.surface4,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            error = colors.danger,
            onError = colors.bg,
            scrim = Color(0xB805070B)
        )
    } else {
        lightColorScheme(
            primary = colors.brand,
            onPrimary = colors.onBrand,
            primaryContainer = colors.brandSoft,
            onPrimaryContainer = colors.brand,
            secondary = colors.run,
            onSecondary = colors.bg,
            tertiary = colors.pause,
            background = colors.bg,
            onBackground = colors.text1,
            surface = colors.surface1,
            onSurface = colors.text1,
            surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.text2,
            surfaceContainerHighest = colors.surface4,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            error = colors.danger,
            onError = colors.onBrand,
            scrim = Color(0x9905070B)
        )
    }

    CompositionLocalProvider(LocalAutoPassColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
