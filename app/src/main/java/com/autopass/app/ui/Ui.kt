package com.autopass.app.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E5BFF),
    secondary = Color(0xFF00A3A3)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CB2FF),
    secondary = Color(0xFF4FD8D8)
)

@Composable
fun AutoPassTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)

        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** 带标题的分组卡片 */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                trailing?.invoke()
            }
            content()
        }
    }
}

/** 开关行 */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 数字输入行 */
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
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { raw ->
            val n = raw.filter { it.isDigit() }.toLongOrNull() ?: return@OutlinedTextField
            onChange(n.coerceIn(min, max))
        },
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        modifier = modifier
    )
}

/**
 * 悬浮层专用的数字步进器。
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
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "$value $suffix",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = if (onExact != null) {
                    Modifier.clickable { onExact() }
                } else {
                    Modifier
                }
            )
        }
        IconButton(
            onClick = { onChange((value - step).coerceIn(min, max)) },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(Icons.Default.Remove, "减少", Modifier.size(15.dp))
        }
        IconButton(
            onClick = { onChange((value + step).coerceIn(min, max)) },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(Icons.Default.Add, "增加", Modifier.size(15.dp))
        }
    }
}

/** 状态标记 */
@Composable
fun StatusDot(ok: Boolean) {
    Text(
        text = if (ok) "● 已开启" else "● 未开启",
        style = MaterialTheme.typography.bodyMedium,
        color = if (ok) Color(0xFF2E9E5B) else Color(0xFFD9534F)
    )
}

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
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (ok) {
            StatusDot(true)
        } else {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onOpen) { Text("去开启") }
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

/** 圆点图标占位 */
@Composable
fun DotIcon(color: Color = MaterialTheme.colorScheme.primary) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(10.dp)) {
        drawCircle(color)
    }
}
