@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.model.Flow
import com.autopass.app.model.LoopMode
import com.autopass.app.model.Step
import com.autopass.app.model.StepParams
import com.autopass.app.model.StepType
import java.util.UUID

/**
 * 悬浮管理界面 —— 列表页。
 * 全部交互都在悬浮层完成，不需要打开全屏界面。
 */
@Composable
fun ManagerScreen(
    flows: List<Flow>,
    serviceOn: Boolean,
    overlayOk: Boolean,
    recording: Boolean,
    runActive: Boolean,
    runPaused: Boolean,
    runFlowName: String?,
    onPauseToggle: () -> Unit,
    onStopRun: () -> Unit,
    onRun: (Flow) -> Unit,
    onEdit: (Flow) -> Unit,
    onDelete: (Flow) -> Unit,
    onDuplicate: (Flow) -> Unit,
    onToggleFavorite: (Flow) -> Unit,
    onNew: () -> Unit,
    onRecord: () -> Unit,
    onCrosshair: () -> Unit,
    onOpenRuns: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenFull: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onSwitchCompact: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        // 标题栏：按住拖动整个悬浮窗
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
                }
        ) {
            Icon(Icons.Default.Fullscreen, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text(
                "AutoPass",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSwitchCompact, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.OpenInFull, "收起为悬浮条", Modifier.size(18.dp))
            }
            IconButton(onClick = onOpenRuns, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.History, "运行历史", Modifier.size(18.dp))
            }
            IconButton(onClick = onOpenFull, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Settings, "完整界面", Modifier.size(18.dp))
            }
        }

        // 状态行：运行/暂停中在右侧显示运行控制按钮，控制的是正在执行的流程（单一数据源 A11yService.runState）
        val statusText = when {
            !serviceOn -> "⚠ 无障碍未开启，无法执行"
            recording -> "● 录制中"
            runActive -> if (runPaused) "● 已暂停 · ${runFlowName ?: ""}" else "● 运行中 · ${runFlowName ?: ""}"
            else -> "● 已就绪 · ${flows.size} 个流程"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                statusText,
                fontSize = 12.sp,
                color = if (!serviceOn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            if (runActive) {
                IconButton(onClick = onPauseToggle, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (runPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        if (runPaused) "继续" else "暂停",
                        Modifier.size(18.dp),
                        tint = if (runPaused) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onStopRun, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Stop, "停止", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        if (!serviceOn || !overlayOk) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!serviceOn) {
                    MiniButton("开无障碍", onOpenAccessibility)
                }
                if (!overlayOk) {
                    MiniButton("开悬浮窗", onOpenOverlay)
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // 流程列表
        if (flows.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有流程，点下面的「新建」", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(flows) { _, flow ->
                    FlowRow(
                        flow = flow,
                        onRun = { onRun(flow) },
                        onEdit = { onEdit(flow) },
                        onDuplicate = { onDuplicate(flow) },
                        onFavorite = { onToggleFavorite(flow) },
                        onDelete = { onDelete(flow) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniButton("＋ 新建", onNew, primary = true)
            MiniButton(if (recording) "● 完成录制" else "● 录制", onRecord)
            MiniButton("◎ 准星", onCrosshair)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniButton("导出", onExport)
            MiniButton("导入", onImport)
        }
    }
}

/**
 * 运行态悬浮条（简化版界面）。
 *
 * 脚本只有「运行 / 停止」两个状态，全部用图标按钮，竖排显示（节约横向屏幕空间）：
 * ⏸/▶ 暂停继续（空闲态 ▶ 直接运行） / ⏹ 停止 / 👁 指针显隐 / ⤢ 切换到全功能面板。
 * 整条可拖动。
 */
@Composable
fun FloatingRunBar(
    flowName: String,
    paused: Boolean,
    active: Boolean,
    pointerOn: Boolean,
    progressLine: String?,
    message: String? = null,
    onPauseToggle: () -> Unit,
    onStop: () -> Unit,
    onTogglePointer: () -> Unit,
    onSwitchFull: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Text(
            flowName,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 80.dp)
        )
        Text(
            when {
                !active -> "已暂停 · 待运行"
                paused -> "已暂停"
                else -> (progressLine ?: "运行中")
            },
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 80.dp)
        )
        if (active && paused) {
            Text(
                "拖准星调位置",
                fontSize = 8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.widthIn(max = 80.dp)
            )
        }
        message?.let {
            Text(
                it,
                fontSize = 8.sp,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 80.dp)
            )
        }
        // ⏸ 暂停 / ▶ 继续：暂停保持执行状态，只暂停脚本；空闲态 ▶ 直接运行当前流程
        IconButton(
            onClick = onPauseToggle,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                if (active && !paused) Icons.Default.Pause else Icons.Default.PlayArrow,
                when {
                    !active -> "运行"
                    paused -> "继续"
                    else -> "暂停"
                }, Modifier.size(22.dp),
                tint = if (!active || paused) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
        // ⏹ 停止
        IconButton(onClick = onStop, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Default.Stop, "停止", Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.error
            )
        }
        // 👁 指针显隐
        IconButton(onClick = onTogglePointer, modifier = Modifier.size(40.dp)) {
            Icon(
                if (pointerOn) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                if (pointerOn) "隐藏指针" else "显示指针",
                Modifier.size(20.dp)
            )
        }
        // ⤢ 切换到全功能面板
        IconButton(onClick = onSwitchFull, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.OpenInFull, "切换到全功能面板", Modifier.size(18.dp))
        }
    }
}

/** 录制态悬浮条：已录步数 / 准星取点 / 完成录制。按钮竖排，整条可拖动 */
@Composable
fun FloatingRecordBar(
    recorded: Int,
    onCrosshair: () -> Unit,
    onDone: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Icon(
            Icons.Default.FiberManualRecord, null, Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Text("录制中", fontWeight = FontWeight.Bold, fontSize = 10.sp)
        Text(
            "已录 $recorded 步",
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        IconButton(onClick = onCrosshair, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.MyLocation, "准星取点", Modifier.size(20.dp))
        }
        IconButton(onClick = onDone, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Default.Check, "完成录制", Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * 删除确认。
 *
 * 注意：这里不能用 AlertDialog —— 悬浮面板的 ComposeView 挂在系统窗口上，
 * 没有 Activity 的 window token，弹窗会抛 BadTokenException 直接把 App 崩掉。
 * 所以做成「整块面板替换」的普通布局。
 */
@Composable
fun DeleteConfirm(name: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "删除流程",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            "确定删除「$name」吗？此操作不可撤销。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 14.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("取消", fontSize = 12.sp)
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("删除", fontSize = 12.sp)
            }
        }
    }
}

/** 列表中的一条流程 */
@Composable
private fun FlowRow(
    flow: Flow,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    flow.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onEdit() }
                )
                IconButton(onClick = onFavorite, modifier = Modifier.size(30.dp)) {
                    Icon(
                        if (flow.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        "收藏",
                        Modifier.size(16.dp),
                        tint = if (flow.favorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                buildString {
                    append("${flow.steps.size} 步 · ${flow.loopMode.label}")
                    if (flow.loopMode == LoopMode.N_TIMES) append(" ×${flow.loopCount}")
                    if (flow.runCount > 0) append(" · 已跑 ${flow.runCount} 次")
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onRun, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.PlayArrow, "运行", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, "编辑", Modifier.size(15.dp))
                }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCopy, "复制", Modifier.size(15.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, "删除", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * 悬浮管理界面 —— 编辑页（新增 / 修改流程）。
 */
@Composable
fun ManagerEditor(
    flow: Flow,
    onSave: (Flow) -> Unit,
    onCancel: () -> Unit,
    onChange: (Flow) -> Unit = {},
    onRename: (Flow) -> Unit = {},
    onTextRequest: (flowId: String, stepId: String, field: String) -> Unit = { _, _, _ -> },
    onNumberRequest: (flowId: String, stepId: String?, field: String, value: Long, min: Long, max: Long) -> Unit =
        { _, _, _, _, _, _ -> },
    onCrosshair: () -> Unit = {},
    onRecord: () -> Unit = {}
) {
    var local by remember(flow.id) { mutableStateOf(flow) }
    var expandedStep by remember { mutableStateOf<String?>(null) }

    // 外部改动同步回来。
    // 编辑器里的每一次修改都会立刻落库（悬浮层没有键盘，改完必须马上存），
    // 所以 store 永远是最新的一份，直接覆盖本地状态即可。
    // 覆盖的场景：前台原生对话框输入的数字、准星取点 / 录制追加的步骤。
    LaunchedEffect(flow.updatedAt) {
        if (flow.updatedAt != local.updatedAt) local = flow
    }

    // 任何改动立即落库（悬浮层无法用键盘输入，所以必须自动保存）
    fun update(f: Flow) {
        local = f
        onChange(f)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        // 整个编辑器放进一个可滚动的列表里：
        // 悬浮面板高度有限，内容再长也不会把「添加步骤」挤出屏幕。
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ArrowBack, "返回", Modifier.size(18.dp))
                    }
                    Text(
                        if (flow.steps.isEmpty() && flow.name.startsWith("新流程")) "新建流程" else "编辑流程",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onSave(local) }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Check,
                            "保存",
                            Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "流程名称",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(local.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    TextButton(onClick = { onRename(local) }) { Text("重命名", fontSize = 12.sp) }
                }
            }

            item {
                Column {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("循环", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LoopMode.entries.forEach { m ->
                            FilterChip(
                                selected = local.loopMode == m,
                                onClick = { update(local.copy(loopMode = m)) },
                                label = { Text(m.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    if (local.loopMode == LoopMode.N_TIMES) {
                        Spacer(Modifier.height(6.dp))
                        NumberStepper(
                            label = "重复次数",
                            value = local.loopCount.toLong(),
                            suffix = "次",
                            min = 1,
                            max = 100000,
                            step = 1,
                            modifier = Modifier.fillMaxWidth(),
                            onChange = { update(local.copy(loopCount = it.toInt())) },
                            onExact = {
                                onNumberRequest(
                                    local.id, null, "loopCount", local.loopCount.toLong(), 1L, 100000L
                                )
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    "步骤 · ${local.steps.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (local.steps.isEmpty()) {
                item {
                    Text(
                        "还没有步骤，在下面选一个添加",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }

            itemsIndexed(local.steps) { index, step ->
                Column {
                    StepRow(
                        index = index,
                        step = step,
                        expanded = expandedStep == step.id,
                        onToggle = { expandedStep = if (expandedStep == step.id) null else step.id },
                        onEnabled = { update(local.replaceStep(step.id) { it.copy(enabled = !it.enabled) }) },
                        onUp = { update(local.moveStep(index, -1)) },
                        onDown = { update(local.moveStep(index, 1)) },
                        onDelete = {
                            update(local.copy(steps = local.steps.filterIndexed { i, _ -> i != index }))
                            expandedStep = null
                        }
                    )
                    if (expandedStep == step.id) {
                        StepParamsEditor(
                            step = step,
                            onEditText = { field ->
                                onTextRequest(local.id, step.id, field)
                            },
                            onEditNumber = { field, value, min, max ->
                                onNumberRequest(local.id, step.id, field, value, min, max)
                            }
                        ) { newStep ->
                            update(local.replaceStep(step.id) { newStep })
                        }
                    }
                }
            }

            item {
                Column {
                    Text("添加步骤", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniButton("◎ 准星取点", onCrosshair)
                        MiniButton("● 录制", onRecord)
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowChips(
                        StepType.entries.toList(),
                        label = { it.label },
                        onPick = { type ->
                            val s = defaultStep(type).copy(id = UUID.randomUUID().toString())
                            update(local.copy(steps = local.steps + s))
                            expandedStep = s.id
                        }
                    )
                }
            }
        }
    }
}

/** 步骤行 */
@Composable
private fun StepRow(
    index: Int,
    step: Step,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEnabled: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        onClick = onToggle,
        colors = CardDefaults.cardColors(
            containerColor = if (expanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${index + 1}. ${step.type.label}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = step.enabled, onCheckedChange = { onEnabled() })
            IconButton(onClick = onUp, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, "上移", Modifier.size(15.dp))
            }
            IconButton(onClick = onDown, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, "下移", Modifier.size(15.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Delete, "删除", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
            }
        }
        Text(
            stepSummary(step),
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
        )
    }
}

/** 步骤参数编辑（行内展开，不用 BottomSheet） */
@Composable
private fun StepParamsEditor(
    step: Step,
    onEditText: (field: String) -> Unit = {},
    onEditNumber: (field: String, value: Long, min: Long, max: Long) -> Unit = { _, _, _, _ -> },
    onChange: (Step) -> Unit
) {
    val p = step.params
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
    ) {
        when (step.type) {
            StepType.TAP, StepType.LONG_PRESS -> {
                RatioSlider("X 坐标", p.x) { v -> onChange(step.copy(params = p.copy(x = v))) }
                RatioSlider("Y 坐标", p.y) { v -> onChange(step.copy(params = p.copy(y = v))) }
                if (step.type == StepType.LONG_PRESS) {
                    NumberStepper(
                        label = "长按时长",
                        value = p.holdMs,
                        suffix = "ms",
                        min = 100,
                        max = 60000,
                        step = 100,
                        modifier = Modifier.fillMaxWidth(),
                        onChange = { onChange(step.copy(params = p.copy(holdMs = it))) },
                        onExact = { onEditNumber("holdMs", p.holdMs, 100L, 60000L) }
                    )
                }
            }

            StepType.SWIPE -> {
                RatioSlider("起点 X", p.x) { v -> onChange(step.copy(params = p.copy(x = v))) }
                RatioSlider("起点 Y", p.y) { v -> onChange(step.copy(params = p.copy(y = v))) }
                RatioSlider("终点 X", p.x2) { v -> onChange(step.copy(params = p.copy(x2 = v))) }
                RatioSlider("终点 Y", p.y2) { v -> onChange(step.copy(params = p.copy(y2 = v))) }
                NumberStepper(
                    label = "滑动时长",
                    value = p.durationMs,
                    suffix = "ms",
                    min = 50,
                    max = 60000,
                    step = 50,
                    modifier = Modifier.fillMaxWidth(),
                    onChange = { onChange(step.copy(params = p.copy(durationMs = it))) },
                    onExact = { onEditNumber("durationMs", p.durationMs, 50L, 60000L) }
                )
            }

            StepType.WAIT -> {
                NumberStepper(
                    label = "等待时长",
                    value = p.durationMs,
                    suffix = "ms",
                    min = 0,
                    max = 600000,
                    step = 100,
                    modifier = Modifier.fillMaxWidth(),
                    onChange = { onChange(step.copy(params = p.copy(durationMs = it))) },
                    onExact = { onEditNumber("durationMs", p.durationMs, 0L, 600000L) }
                )
            }

            StepType.LAUNCH_APP -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("应用包名", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            p.packageName.ifBlank { "未设置" },
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { onEditText("packageName") }) { Text("输入", fontSize = 12.sp) }
                }
            }

            StepType.KEY -> {
                Text("按键", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowChips(
                    listOf("BACK" to "返回", "HOME" to "主页", "RECENTS" to "最近任务", "NOTIF" to "通知栏"),
                    label = { it.second },
                    onPick = { onChange(step.copy(params = p.copy(keyAction = it.first))) }
                )
            }

            StepType.SCREENSHOT -> {
                Text("截图保存到 App 私有目录，无需参数", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(4.dp))
        NumberStepper(
            label = "前置延迟",
            value = step.delayBeforeMs,
            suffix = "ms",
            min = 0,
            max = 600000,
            step = 100,
            modifier = Modifier.fillMaxWidth(),
            onChange = { onChange(step.copy(delayBeforeMs = it)) },
            onExact = { onEditNumber("delayBeforeMs", step.delayBeforeMs, 0L, 600000L) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NumberStepper(
                label = "重复",
                value = step.repeatCount.toLong(),
                suffix = "次",
                min = 1,
                max = 100000,
                step = 1,
                modifier = Modifier.weight(1f),
                onChange = { onChange(step.copy(repeatCount = it.toInt())) },
                onExact = { onEditNumber("repeatCount", step.repeatCount.toLong(), 1L, 100000L) }
            )
            NumberStepper(
                label = "间隔",
                value = step.repeatIntervalMs,
                suffix = "ms",
                min = 0,
                max = 600000,
                step = 50,
                modifier = Modifier.weight(1f),
                onChange = { onChange(step.copy(repeatIntervalMs = it)) },
                onExact = { onEditNumber("repeatIntervalMs", step.repeatIntervalMs, 0L, 600000L) }
            )
        }
        NumberStepper(
            label = "随机抖动",
            value = step.jitterMs,
            suffix = "ms",
            min = 0,
            max = 60000,
            step = 10,
            modifier = Modifier.fillMaxWidth(),
            onChange = { onChange(step.copy(jitterMs = it)) },
            onExact = { onEditNumber("jitterMs", step.jitterMs, 0L, 60000L) }
        )
    }
}

/** 横向排列的 chip 组 */
@Composable
private fun <T> FlowChips(items: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { item ->
                    FilterChip(
                        selected = false,
                        onClick = { onPick(item) },
                        label = { Text(label(item), fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}

/** 小按钮 */
@Composable
private fun MiniButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = false
) {
    Text(
        text,
        fontSize = 12.sp,
        color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (primary) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

/** 替换某一步 */
private fun Flow.replaceStep(stepId: String, transform: (Step) -> Step): Flow =
    copy(steps = steps.map { if (it.id == stepId) transform(it) else it })

/** 上下移动某一步 */
private fun Flow.moveStep(index: Int, delta: Int): Flow {
    val target = index + delta
    if (target < 0 || target >= steps.size) return this
    val list = steps.toMutableList()
    val tmp = list[index]
    list[index] = list[target]
    list[target] = tmp
    return copy(steps = list)
}
