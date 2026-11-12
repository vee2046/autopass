@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autopass.app.model.RunRecord
import com.autopass.app.model.RunStatus
import com.autopass.app.model.StepResult
import com.autopass.app.util.Format

@Composable
fun RunsScreen(runs: List<RunRecord>, onBack: () -> Unit, onClear: () -> Unit) {
    var detail by remember { mutableStateOf<RunRecord?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("运行记录") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onClear) { Text("清空") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (runs.isEmpty()) {
                item {
                    Text(
                        "还没有运行记录。运行一次流程后，这里会显示每一步的结果。",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            items(runs, key = { it.id }) { run ->
                RunCard(run) { detail = run }
            }
        }
    }

    detail?.let { record ->
        RunDetailDialog(record) { detail = null }
    }
}

@Composable
private fun RunCard(run: RunRecord, onClick: () -> Unit) {
    val color = when (run.status) {
        RunStatus.SUCCESS -> Color(0xFF2E9E5B)
        RunStatus.FAILED -> Color(0xFFD9534F)
        RunStatus.STOPPED -> Color(0xFF999999)
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    run.flowName.ifBlank { "未命名流程" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(run.status.label, color = color, style = MaterialTheme.typography.labelLarge)
            }
            Text(
                "${Format.dateTime(run.startedAt)} · 用时 ${Format.duration(run.durationMs)} · " +
                        "${run.stepRuns.count { it.result == StepResult.SUCCESS }}/${run.stepRuns.size} 步成功",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (run.error.isNotBlank()) {
                Text(
                    run.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun RunDetailDialog(run: RunRecord, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(run.flowName.ifBlank { "运行详情" }) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "${Format.dateTime(run.startedAt)} · 用时 ${Format.duration(run.durationMs)} · ${run.status.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                run.stepRuns.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${s.orderIndex + 1}. ${s.typeName}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${s.result.label} ${s.durationMs}ms",
                            style = MaterialTheme.typography.bodySmall,
                            color = when (s.result) {
                                StepResult.SUCCESS -> Color(0xFF2E9E5B)
                                StepResult.FAILED -> Color(0xFFD9534F)
                                StepResult.SKIPPED -> Color(0xFF999999)
                            }
                        )
                    }
                    if (s.error.isNotBlank()) {
                        Text(
                            s.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
