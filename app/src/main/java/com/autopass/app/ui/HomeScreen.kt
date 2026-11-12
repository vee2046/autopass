@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autopass.app.model.Flow
import com.autopass.app.model.LoopMode
import com.autopass.app.util.Format

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    flows: List<Flow>,
    serviceEnabled: Boolean,
    overlayGranted: Boolean,
    onOpenFlow: (Flow) -> Unit,
    onRunFlow: (Flow) -> Unit,
    onNewFlow: () -> Unit,
    onRecordFlow: () -> Unit,
    onQuickClicker: () -> Unit,
    onOpenRuns: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onDeleteFlow: (Flow) -> Unit,
    onDuplicateFlow: (Flow) -> Unit,
    onToggleFavorite: (Flow) -> Unit
) {
    var showNewDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AutoPass", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenRuns) {
                        Icon(Icons.Default.History, contentDescription = "运行记录")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("新建流程") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!serviceEnabled || !overlayGranted) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("需要开启权限", fontWeight = FontWeight.SemiBold)
                            Text(
                                buildString {
                                    if (!serviceEnabled) append("· 无障碍服务：用于模拟点击与滑动\n")
                                    if (!overlayGranted) append("· 悬浮窗：用于控制运行与录制\n")
                                    append("点下面的按钮直接跳到对应的系统设置页。")
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!serviceEnabled) {
                                    TextButton(onClick = onOpenAccessibility) { Text("开无障碍") }
                                }
                                if (!overlayGranted) {
                                    TextButton(onClick = onOpenOverlay) { Text("开悬浮窗") }
                                }
                                TextButton(onClick = onOpenSettings) { Text("全部设置") }
                            }
                        }
                    }
                }
            }

            if (flows.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("还没有流程", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "录制一段操作，或手动添加点击/滑动步骤",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { showNewDialog = true }) { Text("创建第一个流程") }
                    }
                }
            }

            items(flows, key = { it.id }) { flow ->
                FlowCard(
                    flow = flow,
                    onOpen = { onOpenFlow(flow) },
                    onRun = { onRunFlow(flow) },
                    onDelete = { onDeleteFlow(flow) },
                    onDuplicate = { onDuplicateFlow(flow) },
                    onToggleFavorite = { onToggleFavorite(flow) }
                )
            }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("新建流程") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        showNewDialog = false
                        onNewFlow()
                    }) { Text("空白流程（手动添加步骤）") }
                    TextButton(onClick = {
                        showNewDialog = false
                        onRecordFlow()
                    }) { Text("录制新操作") }
                    TextButton(onClick = {
                        showNewDialog = false
                        onQuickClicker()
                    }) { Text("单点连点器（重复点一个位置）") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun FlowCard(
    flow: Flow,
    onOpen: () -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    flow.name.ifBlank { "未命名流程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    buildString {
                        append("${flow.steps.size} 步 · ${flow.loopMode.label}")
                        if (flow.loopMode == LoopMode.N_TIMES) append(" × ${flow.loopCount}")
                        append(" · 上次 ${Format.dateTime(flow.lastRunAt)}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRun) {
                Icon(Icons.Default.PlayArrow, contentDescription = "运行")
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("编辑") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; onOpen() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (flow.favorite) "取消收藏" else "收藏") },
                        leadingIcon = {
                            Icon(
                                if (flow.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                                null
                            )
                        },
                        onClick = { menuOpen = false; onToggleFavorite() }
                    )
                    DropdownMenuItem(
                        text = { Text("复制") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                        onClick = { menuOpen = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("删除") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuOpen = false; confirmDelete = true }
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除流程") },
            text = { Text("确定删除「${flow.name}」？该操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}
