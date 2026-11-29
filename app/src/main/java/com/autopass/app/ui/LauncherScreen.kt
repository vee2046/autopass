package com.autopass.app.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.ButtonShape

/**
 * 启动页 —— 新版 AutoPass 的**唯一**全屏界面（设计稿 screen 15）。
 *
 * 新设计是「悬浮态为主」：所有流程操作都在悬浮面板里完成，
 * 所以 App 本身退化成一个启动器，只负责三件事：
 * 1. 告诉用户 AutoPass 是干什么的；
 * 2. 显示两个关键权限的开关状态（无障碍服务 / 显示在其他应用上层）；
 * 3. 给一个「显示悬浮面板」的入口 —— 点完就把 App 退到后台。
 *
 * 这里刻意不做流程列表 / 设置项 / 卡片网格 / 底部导航：
 * 用户在悬浮层管理流程，App 里再放一份就成了两个信息源。
 */
@Composable
fun LauncherScreen(
    serviceEnabled: Boolean,
    overlayGranted: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onShowFloating: () -> Unit
) {
    val c = AppColors.current
    val context = LocalContext.current
    val version = remember(context) { readVersionName(context) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            /* —— 品牌行 —— */
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BrandMark()
                Column {
                    Text(
                        "AutoPass",
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text1
                    )
                    Text(
                        "本地自动化执行器",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = c.text3
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            /* —— 权限状态 —— */
            Column(
                modifier = Modifier.width(240.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                LauncherPermissionRow(
                    icon = Icons.Outlined.Accessibility,
                    label = "无障碍服务",
                    granted = serviceEnabled,
                    onOpen = onOpenAccessibility
                )
                LauncherPermissionRow(
                    icon = Icons.Outlined.Layers,
                    label = "显示在其他应用上层",
                    granted = overlayGranted,
                    onOpen = onOpenOverlay
                )
            }

            Spacer(Modifier.height(30.dp))

            /* —— 主 CTA —— */
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(ButtonShape)
                    .background(c.brand)
                    .clickable(onClick = onShowFloating),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "显示悬浮面板",
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.onBrand
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                if (version.isBlank()) "数据仅存本机" else "v$version · 数据仅存本机",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = c.text3
            )
        }
    }
}

/**
 * 品牌标记：品牌色圆角方块 + 居中的十字准星图形。
 *
 * 图形用 Canvas 画（四段刻度 + 中心环），不用任何字符或 Unicode 符号冒充图标。
 * 描边颜色取 [AppColors.onBrand]——浅色主题下就是白色，深色主题下是品牌底上的深墨色，
 * 两者对比度都在 WCAG AA 以上。
 */
@Composable
private fun BrandMark(modifier: Modifier = Modifier) {
    val c = AppColors.current
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.brand),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val s = size.minDimension / 24f
            val sw = 1.75f * s
            val ink = c.onBrand
            fun p(x: Float, y: Float) = Offset(x * s, y * s)

            // 十字准星：上 / 下 / 左 / 右 四段刻度
            drawLine(ink, p(12f, 3.5f), p(12f, 8.5f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(ink, p(12f, 15.5f), p(12f, 20.5f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(ink, p(3.5f, 12f), p(8.5f, 12f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(ink, p(15.5f, 12f), p(20.5f, 12f), strokeWidth = sw, cap = StrokeCap.Round)
            // 中心环
            drawCircle(
                color = ink,
                radius = 2.4f * s,
                center = p(12f, 12f),
                style = Stroke(width = sw)
            )
        }
    }
}

/**
 * 权限行：**就绪 = 绿色对勾，未就绪 = 品牌色「去开启」文字**。
 *
 * 不用「● 已开启 / ● 未开启」那种色点文字混排 —— 颜色本身不能是唯一信息载体，
 * 对勾和「去开启」本身就能说明状态。
 *
 * 行高 44dp（不是 40dp）：「去开启」是文字按钮，触控区必须 ≥ 44dp，
 * 行高跟着按钮走，两种状态下的行高保持一致。
 */
@Composable
private fun LauncherPermissionRow(
    icon: ImageVector,
    label: String,
    granted: Boolean,
    onOpen: () -> Unit
) {
    val c = AppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = c.text2
        )
        Text(
            label,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = c.text1,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "已开启",
                modifier = Modifier.size(18.dp),
                tint = c.ok
            )
        } else {
            Text(
                "去开启",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = c.brand,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpen)
                    // padding 放在 clickable 之后：点击区 = 文字 + 内边距 = 44dp
                    .padding(horizontal = 10.dp, vertical = 14.dp)
            )
        }
    }
}

/** 版本号取自包信息（避免和 build.gradle 里的 versionName 走偏），debug 后缀（-debug）不显示 */
private fun readVersionName(context: Context): String =
    runCatching {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            ?.substringBefore('-')
            .orEmpty()
    }.getOrDefault("")
