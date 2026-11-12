@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.model.RunRecord
import com.autopass.app.model.RunStatus
import com.autopass.app.model.StepResult
import com.autopass.app.util.Format

/**
 * 悬浮管理界面 —— 运行历史。
 *
 * 和完整界面的「运行记录」页是同一份数据（store.runs），
 * 这里只是把查看入口搬进悬浮层，不打开全屏界面也能看。
 */
@Composable
fun ManagerRuns(
    runs: List<RunRecord>,
    onBack: () -> Unit,
    onClear: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowBack, "返回", Modifier.size(18.dp))
            }
            Text(
                "运行历史",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f)
            )
            if (runs.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("清空", fontSize = 12.sp) }
            }
        }

        Text(
            "共 ${runs.size} 条记录",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        if (runs.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "还没有运行记录",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "运行一个流程后这里会显示结果",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(runs) { _, run ->
                    RunRow(run)
                }
            }
        }
    }
}

/** 一条运行记录，点开看逐步骤结果 */
@Composable
private fun RunRow(run: RunRecord) {
    var expanded by remember(run.id) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    run.flowName.ifBlank { "（未命名）" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    run.status.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor(run.status)
                )
            }
            Text(
                "${Format.dateTime(run.startedAt)} · ${Format.duration(run.durationMs)} · ${run.trigger}" +
                    if (run.stepRuns.isNotEmpty()) " · ${run.stepRuns.size} 步" else "",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!expanded) return@Column

            if (run.error.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "错误：${run.error}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (run.stepRuns.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                run.stepRuns.sortedBy { it.orderIndex }.forEach { sr ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${sr.orderIndex + 1}. ${stepTypeLabel(sr.typeName)}",
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${sr.result.label} · ${sr.durationMs}ms",
                            fontSize = 10.sp,
                            color = stepResultColor(sr.result)
                        )
                    }
                    if (sr.error.isNotBlank()) {
                        Text(
                            "    ${sr.error}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun statusColor(status: RunStatus): Color = when (status) {
    RunStatus.SUCCESS -> Color(0xFF2E9E5B)
    RunStatus.FAILED -> Color(0xFFD9534F)
    RunStatus.STOPPED -> Color(0xFFB8860B)
}

private fun stepResultColor(result: StepResult): Color = when (result) {
    StepResult.SUCCESS -> Color(0xFF2E9E5B)
    StepResult.FAILED -> Color(0xFFD9534F)
    StepResult.SKIPPED -> Color(0xFF8A8A8A)
}

private fun stepTypeLabel(name: String): String =
    com.autopass.app.model.StepType.from(name).label
