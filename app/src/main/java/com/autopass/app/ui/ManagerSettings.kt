package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.PanelShape

/* ------------------------------------------------------------------ *
 *  悬浮层子面板 —— 权限中心 / 设置
 *
 *  两个面板都是「整块替换」悬浮面板内容，不叠加任何浮层：
 *  悬浮窗的 ComposeView 挂在系统窗口上，没有 Activity 的 window token，
 *  任何 AlertDialog / Dialog / BottomSheet 都会抛 BadTokenException 把 App 崩掉，
 *  所以这里只用普通布局实现（连 DropdownMenu 都不用）。
 *
 *  面板宽度由 FloatingManager 统一给（236dp），这里只写 fillMaxWidth()，不写死宽度。
 * ------------------------------------------------------------------ */

/**
 * 悬浮层 —— 权限中心。
 *
 * 5 项权限：全部就绪才能稳定跑流程，所以标题栏右侧给一个「就绪 x/5」，
 * 下面一条细进度条把就绪度可视化；未就绪的项右侧是「去开启」文字按钮，
 * 直接跳系统设置页（跳转逻辑在 FloatingManager 里接 Permissions）。
 */
@Composable
fun ManagerPermissions(
    serviceOn: Boolean,
    overlayOk: Boolean,
    notificationOk: Boolean,
    batteryOk: Boolean,
    restrictedOk: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenNotification: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenRestricted: () -> Unit,
    onBack: () -> Unit
) {
    val c = AppColors.current
    val readyCount = listOf(serviceOn, overlayOk, notificationOk, batteryOk, restrictedOk).count { it }

    PanelSurface(modifier = Modifier.fillMaxWidth(), shape = PanelShape) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)
        ) {
            // —— 标题栏：返回 + 标题 + 就绪计数 ——
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PanelIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回"
                )
                Text(
                    "权限",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp)
                )
                Text(
                    "就绪 $readyCount/5",
                    fontSize = 11.sp,
                    color = c.text3
                )
            }

            Spacer(Modifier.height(8.dp))

            // —— 就绪度进度条：已就绪部分 ok 绿，未满用 surface3 ——
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.surface3)
            ) {
                if (readyCount > 0) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(readyCount / 5f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(c.ok)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // —— 5 条权限 ——
            PermissionItem(
                icon = Icons.Outlined.Accessibility,
                title = "无障碍服务",
                ok = serviceOn,
                onOpen = onOpenAccessibility
            )
            PermissionItem(
                icon = Icons.Outlined.Layers,
                title = "显示在其他应用上层",
                ok = overlayOk,
                onOpen = onOpenOverlay
            )
            PermissionItem(
                icon = Icons.Outlined.Notifications,
                title = "通知",
                ok = notificationOk,
                onOpen = onOpenNotification
            )
            PermissionItem(
                icon = Icons.Outlined.BatterySaver,
                title = "忽略电池优化",
                ok = batteryOk,
                onOpen = onOpenBattery
            )
            PermissionItem(
                icon = Icons.Outlined.Lock,
                title = "允许受限设置",
                ok = restrictedOk,
                onOpen = onOpenRestricted
            )

            Spacer(Modifier.height(8.dp))

            Text(
                "部分品牌系统会额外限制后台运行",
                fontSize = 11.sp,
                color = c.text3
            )
        }
    }
}

/**
 * 悬浮层 —— 设置。
 *
 * 三组：执行参数（步进器）/ 行为（开关）/ 数据（导入导出与清空）。
 * 全屏 App 退化成启动页后，这里就是唯一的设置入口。
 *
 * 注意：步进器的「精确输入」这里传 onExact = null ——
 * 悬浮层拿不到输入法焦点，精确数值要回前台 Activity 弹原生数字框，
 * 由 FloatingManager 统一接前缀回调后分发到 MainActivity 的 EXTRA_NUMBER_* 通道。
 */
@Composable
fun ManagerSettings(
    defaultIntervalMs: Long,
    defaultJitterMs: Long,
    gestureGapMs: Long,
    keepScreenOn: Boolean,
    notifyOnFinish: Boolean,
    showStepMarker: Boolean,
    onDefaultInterval: (Long) -> Unit,
    onDefaultJitter: (Long) -> Unit,
    onGestureGap: (Long) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onNotifyOnFinish: (Boolean) -> Unit,
    onShowStepMarker: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClearRuns: () -> Unit,
    /** 打开独立的权限中心面板（设计稿 screen 11） */
    onOpenPermissions: () -> Unit = {},
    onBack: () -> Unit
) {
    val c = AppColors.current

    PanelSurface(modifier = Modifier.fillMaxWidth(), shape = PanelShape) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp)
        ) {
            // —— 标题栏 ——
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PanelIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回"
                )
                Text(
                    "设置",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp)
                )
                // 权限中心入口（独立面板，就绪度在那边显示）
                // 紧凑文字按钮：触控区按「紧凑图标钮 ≥ 32dp」下限给足
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenPermissions() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "权限",
                        fontSize = 12.sp,
                        color = c.brand,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // 内容比一屏高：整体可滚动，并限制在 420dp 以内（不超过屏高 60%），
            // 避免悬浮面板顶出屏幕外。
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // —— 执行参数 ——
                SectionLabel("执行参数")
                NumberStepper(
                    label = "步骤间隔",
                    value = defaultIntervalMs,
                    suffix = "ms",
                    min = 0,
                    max = 600000,
                    step = 50,
                    modifier = Modifier.fillMaxWidth(),
                    onChange = onDefaultInterval,
                    // 精确输入由 FloatingManager 统一接前缀回调（回前台 Activity 弹原生数字框）
                    onExact = null
                )
                NumberStepper(
                    label = "随机抖动",
                    value = defaultJitterMs,
                    suffix = "ms",
                    min = 0,
                    max = 60000,
                    step = 10,
                    modifier = Modifier.fillMaxWidth(),
                    onChange = onDefaultJitter,
                    // 精确输入由 FloatingManager 统一接前缀回调（回前台 Activity 弹原生数字框）
                    onExact = null
                )
                NumberStepper(
                    label = "手势间隔",
                    value = gestureGapMs,
                    suffix = "ms",
                    min = 0,
                    max = 60000,
                    step = 10,
                    modifier = Modifier.fillMaxWidth(),
                    onChange = onGestureGap,
                    // 精确输入由 FloatingManager 统一接前缀回调（回前台 Activity 弹原生数字框）
                    onExact = null
                )

                Hairline()

                // —— 行为 ——
                SectionLabel("行为")
                SwitchRow(
                    title = "保持屏幕常亮",
                    checked = keepScreenOn,
                    onCheckedChange = onKeepScreenOn
                )
                SwitchRow(
                    title = "运行结束通知",
                    checked = notifyOnFinish,
                    onCheckedChange = onNotifyOnFinish
                )
                SwitchRow(
                    title = "显示点击位置",
                    subtitle = "运行时在屏幕上标出当前点击的坐标",
                    checked = showStepMarker,
                    onCheckedChange = onShowStepMarker
                )

                Hairline()

                // —— 数据 ——
                SectionLabel("数据")
                DataAction("导出全部流程", onExport)
                DataAction("导入流程", onImport)
                DataAction("清空运行记录", onClearRuns, danger = true)

                Hairline()

                // —— 更新 ——
                SectionLabel("更新")
                UpdateRow()

                Spacer(Modifier.height(8.dp))

                Text(
                    "数据仅保存在本机；仅在点「检查更新」时联网一次",
                    fontSize = 11.sp,
                    color = c.text3
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/* ------------------------------------------------------------------ *
 *  内部小组件
 * ------------------------------------------------------------------ */

/**
 * 标题栏的返回按钮。
 *
 * 单独画而不是用 Ui.kt 里的 PanelToolButton：后者只有 28dp，
 * 低于「紧凑图标钮 ≥ 32dp」的触控区下限。视觉上保持一致（8dp 圆角 + 18dp 图标）。
 */
@Composable
private fun PanelIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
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

/** 一条权限：24dp 图标 + 名称 + 右侧状态 */
@Composable
private fun PermissionItem(
    icon: ImageVector,
    title: String,
    ok: Boolean,
    onOpen: () -> Unit
) {
    val c = AppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = if (ok) c.ok else c.text2
        )
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = c.text1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 4.dp)
        )
        if (ok) {
            StatusChip(ok = true, onLabel = "已开启", offLabel = "未开启")
        } else {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "去开启",
                    fontSize = 12.sp,
                    color = c.brand,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
        }
    }
}

/** 分组小标题 */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        color = AppColors.current.text3,
        modifier = Modifier.padding(start = 2.dp, top = 8.dp, bottom = 4.dp)
    )
}

/** 分组之间的 1px 分隔线 */
@Composable
private fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AppColors.current.hairline)
    )
}

/** 数据分组里的小文字按钮（清空用危险色） */
@Composable
private fun DataAction(
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    val c = AppColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (danger) c.danger else c.brand,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}
