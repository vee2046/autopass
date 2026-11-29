package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.BlockShape
import com.autopass.app.ui.theme.BrandInkDark

/* ------------------------------------------------------------------ *
 *  通用分组卡片
 * ------------------------------------------------------------------ */

/** 带标题的分组卡片 */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val c = AppColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = BlockShape,
        colors = CardDefaults.cardColors(containerColor = c.surface2)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.text1
                )
                trailing?.invoke()
            }
            content()
        }
    }
}

/* ------------------------------------------------------------------ *
 *  开关 / 状态
 * ------------------------------------------------------------------ */

/** 开关行 */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = AppColors.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text1)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.text3
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onBrand,
                checkedTrackColor = c.brand,
                checkedBorderColor = c.brand,
                uncheckedThumbColor = c.text3,
                uncheckedTrackColor = Color.Transparent,
                uncheckedBorderColor = c.borderStrong
            )
        )
    }
}

/**
 * 状态标记：**颜色 + 文字双编码**。
 *
 * 原来是一段「● 已开启 / ● 未开启」，颜色和文字混在一行里，
 * 现在拆成独立的小圆点 + 文字，且颜色本身也带语义（绿=就绪，红=未就绪）。
 */
@Composable
fun StatusChip(ok: Boolean, onLabel: String = "已就绪", offLabel: String = "未就绪") {
    val c = AppColors.current
    val color = if (ok) c.ok else c.danger
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            if (ok) onLabel else offLabel,
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}

/* ------------------------------------------------------------------ *
 *  数字输入
 * ------------------------------------------------------------------ */

/** 数字输入行（全屏界面用，可以调起键盘） */
@Composable
fun NumberField(
    label: String,
    value: Long,
    suffix: String = "ms",
    min: Long = 0,
    max: Long = 600000,
    modifier: Modifier = Modifier,
    onChange: (Long) -> Unit
) {
    val c = AppColors.current
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { raw ->
            val n = raw.filter { it.isDigit() }.toLongOrNull() ?: return@OutlinedTextField
            onChange(n.coerceIn(min, max))
        },
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.brand,
            unfocusedBorderColor = c.border,
            focusedLabelColor = c.brand,
            unfocusedLabelColor = c.text3,
            cursorColor = c.brand
        ),
        modifier = modifier
    )
}

/**
 * 数字步进器（悬浮层专用）。
 *
 * 悬浮面板挂在系统窗口上，拿不到输入法焦点，文字输入框在部分 ROM 上根本弹不出键盘。
 * 所以改成「− / + 微调 + 点数值精确输入」：
 * - 「− / +」完全在悬浮层内完成，不需要键盘；
 * - 点数值会回前台 Activity 弹原生数字输入框（见 MainActivity 的 EXTRA_NUMBER_*）。
 */
@Composable
fun NumberStepper(
    label: String,
    value: Long,
    suffix: String = "ms",
    min: Long = 0,
    max: Long = 600000,
    step: Long = 100,
    modifier: Modifier = Modifier,
    onChange: (Long) -> Unit,
    onExact: (() -> Unit)? = null
) {
    val c = AppColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = c.text2,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = { onChange((value - step).coerceIn(min, max)) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(Icons.Default.Remove, "减少", Modifier.size(16.dp), tint = c.text2)
        }
        Text(
            "$value $suffix",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = c.text1,
            modifier = Modifier
                .widthIn(min = 52.dp)
                .clip(RoundedCornerShape(8.dp))
                .then(if (onExact != null) Modifier.clickable { onExact() } else Modifier)
                .padding(horizontal = 4.dp)
        )
        IconButton(
            onClick = { onChange((value + step).coerceIn(min, max)) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(Icons.Default.Add, "增加", Modifier.size(16.dp), tint = c.text2)
        }
    }
}

/* ------------------------------------------------------------------ *
 *  分段控件（替代 ExposedDropdownMenuBox）
 * ------------------------------------------------------------------ */

/**
 * 分段控件。
 *
 * 循环模式只有「执行一次 / 重复 N 次 / 一直执行」三个互斥选项，
 * 用下拉菜单要多点一次，而且看不出还有别的选项。分段控件一眼看全、一次点到。
 */
@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    val c = AppColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (c.isDark) Color(0x08FFFFFF) else Color(0x08101828))
            .border(1.dp, c.glassBorder, RoundedCornerShape(999.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEach { item ->
            val on = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (on) c.brandSoft else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(item),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) c.brand else c.text3,
                    maxLines = 1
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ *
 *  权限
 * ------------------------------------------------------------------ */

/** 权限行 */
@Composable
fun PermissionRow(
    title: String,
    description: String,
    ok: Boolean,
    onOpen: () -> Unit,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    val c = AppColors.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text1)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = c.text3
            )
        }
        if (ok) {
            StatusChip(ok = true, onLabel = "已开启", offLabel = "未开启")
        } else {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onOpen) { Text("去开启", fontSize = 12.sp) }
                if (secondaryText != null && onSecondary != null) {
                    TextButton(
                        onClick = onSecondary,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(secondaryText, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ *
 *  悬浮层容器
 * ------------------------------------------------------------------ */

/**
 * 悬浮面板的玻璃底板。
 *
 * 悬浮窗挂在系统窗口上，没有真正的背景模糊（Compose 的 blur 不是 backdrop-filter），
 * 所以用「半透明底色 + 一像素描边」模拟毛玻璃观感。
 */
@Composable
fun PanelSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = com.autopass.app.ui.theme.PanelShape,
    content: @Composable () -> Unit
) {
    val c = AppColors.current
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.glassBg)
            .border(1.dp, c.glassBorder, shape)
    ) {
        content()
    }
}

/** 面板标题栏里的图标按钮 */
@Composable
fun PanelToolButton(
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = AppColors.current.text2
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription,
            Modifier.size(18.dp),
            tint = tint
        )
    }
}

/** 圆点图标占位 */
@Composable
fun DotIcon(color: Color = MaterialTheme.colorScheme.primary) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(10.dp)) {
        drawCircle(color)
    }
}
