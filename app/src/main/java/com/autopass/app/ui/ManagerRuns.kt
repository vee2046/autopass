@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.model.Flow
import com.autopass.app.model.RunRecord
import com.autopass.app.model.RunStatus
import com.autopass.app.ui.theme.AppColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 悬浮管理界面 —— 运行历史（设计稿 screen 09）。
 *
 * 整块替换面板内容，不是弹层：悬浮层没有 window token，任何 Dialog 都会崩。
 * 每行：状态点 + 流程名 + 时间；下面一行是进度 / 耗时；失败的行再补一行红色错误信息。
 */
@Composable
fun ManagerRuns(
    runs: List<RunRecord>,
    onBack: () -> Unit,
    onClear: () -> Unit,
    flows: List<Flow> = emptyList()
) {
    val c = AppColors.current
    PanelSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            /* 标题行：返回 + 「运行记录」 + 清空 */
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PanelToolButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回"
                )
                Text(
                    "运行记录",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (runs.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text("清空", fontSize = 11.sp, color = c.text3)
                    }
                }
            }

            if (runs.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("还没有运行记录", fontSize = 12.sp, color = c.text3)
                }
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .padding(horizontal = 10.dp)
                ) {
                    itemsIndexed(runs) { index, run ->
                        RunRow(
                            run = run,
                            totalSteps = flows.firstOrNull { it.id == run.flowId }?.steps?.size,
                            last = index == runs.lastIndex
                        )
                    }
                }
            }
        }
    }
}

/** 一条运行记录 */
@Composable
private fun RunRow(run: RunRecord, totalSteps: Int?, last: Boolean) {
    val c = AppColors.current
    val dotColor: Color = when (run.status) {
        RunStatus.SUCCESS -> c.ok        // 成功 = 绿
        RunStatus.FAILED -> c.danger     // 失败 = 红
        RunStatus.STOPPED -> c.text3     // 已停止 = 灰
    }
    val done = run.stepRuns.size
    val total = totalSteps ?: done

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                run.flowName.ifBlank { "（未命名）" },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.text1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                shortRelativeTime(run.startedAt),
                fontSize = 11.sp,
                color = c.text3,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(1.dp))
        Text(
            if (totalSteps != null) "$done/$total 步 · ${shortDuration(run.durationMs)}"
            else "$done 步 · ${shortDuration(run.durationMs)}",
            fontSize = 11.sp,
            color = c.text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (run.error.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                run.error,
                fontSize = 11.sp,
                color = c.danger,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.hairline)
            )
        }
    }
}

/* ====================================================================== *
 *  时间 / 时长文案
 * ====================================================================== */

/**
 * 相对时间：今天 = 10:24，昨天 = 昨天，本周内 = 周一，更早 = 09-12。
 */
internal fun shortRelativeTime(ts: Long): String {
    if (ts <= 0) return ""
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    val days = daysBetween(cal, now)
    return when {
        days == 0 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
        days == 1 -> "昨天"
        days in 2..6 -> weekDayName(cal)
        else -> SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(ts))
    }
}

/** 紧凑时长：6s / 240ms */
internal fun shortDuration(ms: Long): String =
    if (ms < 1000) "${ms}ms" else "${(ms + 500) / 1000}s"

/** 相隔几天（按自然日算，忽略时分秒） */
private fun daysBetween(from: Calendar, to: Calendar): Int {
    val a = (from.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val b = (to.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return Math.round((b.timeInMillis - a.timeInMillis) / 86400000.0).toInt()
}

/** 周一 / 周二 … */
private fun weekDayName(cal: Calendar): String = when (cal.get(Calendar.DAY_OF_WEEK)) {
    Calendar.MONDAY -> "周一"
    Calendar.TUESDAY -> "周二"
    Calendar.WEDNESDAY -> "周三"
    Calendar.THURSDAY -> "周四"
    Calendar.FRIDAY -> "周五"
    Calendar.SATURDAY -> "周六"
    else -> "周日"
}
