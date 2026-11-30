package com.autopass.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.BarShape
import com.autopass.app.ui.theme.BlockShape

/** 简化悬浮条的三种状态 */
enum class FloatingBarState { IDLE, RUNNING, PAUSED }

/**
 * 简化版悬浮条 —— 34 × 126 的窄胶囊，**内部零文字、零字符**，只有 4 个图标按钮：
 *
 * 1. 执行 / 暂停（同一个按钮换图标与颜色）
 * 2. 停止
 * 3. 准星（运行时显示点击位置的标记开关）
 * 4. 切换到全功能页
 *
 * 左侧内缘有一条 3dp 竖向进度线：
 * - 空闲：没有轨道
 * - 运行：品牌蓝填充
 * - 暂停：琥珀色填充（蓝 = 引擎在跑，琥珀 = 进度被冻住）
 *
 * 没有这层区分的话，暂停态的 ▶ 和空闲态的 ▶ 长得一模一样，用户分不出来。
 *
 * 尺寸演进：52 × 184（初版）→ 47 × 166（v0.3.4，缩 10%）→ **34 × 126**（v0.3.5）。
 * 这一版按「边距压到最小 + 按钮垂直间距减半」重排：
 * - 外框四周只留 1dp 边距；
 * - 按钮 40 → 30dp、图标统一 20dp，图标之间的视觉间隙 18 → 10dp（约减半）；
 * - 按钮之间额外只留 1dp。
 *
 * 代价是触控区从 44dp 一路降到 30dp —— 悬浮条压在别人的 App 上，
 * 省下来的那几十 dp 屏幕比触控余量值钱。进度线因此缩到 3dp 并让出内缘，
 * 免得跟按钮叠在一起。
 */
@Composable
fun FloatingRunBar(
    state: FloatingBarState,
    progress: Float,
    pointerOn: Boolean,
    onRunOrPause: () -> Unit,
    onStop: () -> Unit,
    onTogglePointer: () -> Unit,
    onSwitchFull: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val c = AppColors.current
    val running = state == FloatingBarState.RUNNING
    val paused = state == FloatingBarState.PAUSED

    Box(
        Modifier
            .width(34.dp)
            .height(126.dp)
            .clip(BarShape)
            .background(c.glassBg)
            .border(1.dp, c.glassBorder, BarShape)
            .pointerInput(Unit) {
                detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
            }
    ) {
        // 左内缘竖向进度线
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 1.5.dp)
                .width(3.dp)
                .fillMaxHeight()
                .padding(vertical = 12.dp)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (running || paused) {
                            if (c.isDark) Color(0x1FFFFFFF) else Color(0x1F101828)
                        } else {
                            Color.Transparent
                        }
                    )
            )
            if (running || paused) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .fillMaxHeight(progress.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (paused) c.pause else c.brand)
                )
            }
        }

        // 4 个按钮竖排：按钮之间只留 1dp，图标统一 20dp
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 1.dp, vertical = 1.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            // ① 执行 / 暂停
            IconButton(
                onClick = onRunOrPause,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (running) "暂停" else if (paused) "继续" else "运行",
                    modifier = Modifier.size(20.dp),
                    tint = if (paused) c.pause else c.brand
                )
            }
            // ② 停止
            IconButton(
                onClick = onStop,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = "停止",
                    modifier = Modifier.size(20.dp),
                    tint = if (running || paused) c.danger else c.text3.copy(alpha = 0.72f)
                )
            }
            // ③ 准星标记显隐
            IconButton(
                onClick = onTogglePointer,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = if (pointerOn) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = if (pointerOn) "隐藏点击位置标记" else "显示点击位置标记",
                    modifier = Modifier.size(20.dp),
                    tint = c.crosshair
                )
            }
            // ④ 切换到全功能页
            IconButton(
                onClick = onSwitchFull,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.OpenInFull,
                    contentDescription = "切换到全功能面板",
                    modifier = Modifier.size(20.dp),
                    tint = c.text2
                )
            }
        }
    }
}

/**
 * 录制态悬浮条 —— 48 宽的窄条：
 * 脉动红点 + 已录步数 / 准星取点 / 完成录制。
 *
 * 红点和步数是并排的，不是叠在一起的：步数徽标比红点大，
 * 叠压会直接把「正在录制」的红点整个盖掉，看起来只剩一坨红色。
 */
@Composable
fun FloatingRecordBar(
    recorded: Int,
    onCrosshair: () -> Unit,
    onDone: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val c = AppColors.current
    val pulse = rememberInfiniteTransition(label = "rec")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recAlpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(48.dp)
            .clip(BarShape)
            .background(c.glassBg)
            .border(1.dp, c.glassBorder, BarShape)
            .pointerInput(Unit) {
                detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
            }
            .padding(vertical = 17.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(c.rec.copy(alpha = alpha))
            )
            Spacer(Modifier.width(5.dp))
            Box(
                Modifier
                    .clip(BlockShape)
                    .background(if (c.isDark) Color(0x1AFFFFFF) else Color(0x0F101828))
                    .border(1.dp, c.glassBorder, BlockShape)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                androidx.compose.material3.Text(
                    "$recorded",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = c.text1
                )
            }
        }
        Spacer(Modifier.size(13.dp))
        IconButton(onClick = onCrosshair, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Outlined.MyLocation, "准星取点",
                Modifier.size(22.dp),
                tint = c.crosshair
            )
        }
        Spacer(Modifier.size(13.dp))
        IconButton(onClick = onDone, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Filled.Check, "完成录制",
                Modifier.size(22.dp),
                tint = c.brand
            )
        }
    }
}
