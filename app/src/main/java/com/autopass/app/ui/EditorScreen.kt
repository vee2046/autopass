@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.autopass.app.model.Step
import com.autopass.app.model.StepType
import com.autopass.app.util.Format

fun stepSummary(step: Step): String = when (step.type) {
    StepType.TAP -> "点击 (${Format.percent(step.params.x)}, ${Format.percent(step.params.y)})"
    StepType.LONG_PRESS ->
        "长按 ${step.params.holdMs}ms (${Format.percent(step.params.x)}, ${Format.percent(step.params.y)})"

    StepType.SWIPE ->
        "滑动 (${Format.percent(step.params.x)},${Format.percent(step.params.y)}) → " +
                "(${Format.percent(step.params.x2)},${Format.percent(step.params.y2)}) ${step.params.durationMs}ms"

    StepType.WAIT -> "等待 ${step.params.durationMs}ms"
    StepType.LAUNCH_APP -> "启动 ${step.params.packageName.ifBlank { "未指定应用" }}"
    StepType.KEY -> "按键 ${step.params.keyAction}"
    StepType.SCREENSHOT -> "截图"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    flow: Flow,
    onBack: () -> Unit,
    onSave: (Flow) -> Unit,
    onRun: (Flow) -> Unit,
    onStartRecord: () -> Unit,
    onStopRecord: () -> Unit,
    onOpenCrosshair: () -> Unit,
    isRecording: Boolean,
    incomingSteps: List<Step> = emptyList(),
    onIncomingConsumed: () -> Unit = {}
) {
    var name by remember(flow.id) { mutableStateOf(flow.name) }
    var steps by remember(flow.id) { mutableStateOf(flow.steps) }
    var loopMode by remember(flow.id) { mutableStateOf(flow.loopMode) }
    var loopCount by remember(flow.id) { mutableStateOf(flow.loopCount) }
    var loopInterval by remember(flow.id) { mutableStateOf(flow.loopIntervalMs) }

    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }

    LaunchedEffect(incomingSteps) {
        if (incomingSteps.isNotEmpty()) {
            steps = steps + incomingSteps
            onIncomingConsumed()
        }
    }

    // 外部改动同步：store 里的流程可能被别处更新（暂停运行时拖准星写回坐标、
    // 悬浮层编辑等），而这里的数据流是 store → flow 参数。
    // 本地没有未保存的改动 → 整体采纳外部最新；本地有未保存改动 → 用户优先（保留本地，
    // 避免后台写回把用户正在编辑的内容冲掉；下一次外部变化到来时重新评估）。
    var base by remember(flow.id) { mutableStateOf(flow) }
    LaunchedEffect(flow) {
        if (flow != base) {
            val dirty = name != base.name || steps != base.steps ||
                loopMode != base.loopMode || loopCount != base.loopCount ||
                loopInterval != base.loopIntervalMs
            if (!dirty) {
                name = flow.name
                steps = flow.steps
                loopMode = flow.loopMode
                loopCount = flow.loopCount
                loopInterval = flow.loopIntervalMs
            }
            base = flow
        }
    }

    fun currentFlow(): Flow = flow.copy(
        name = name.ifBlank { "未命名流程" },
        steps = steps,
        loopMode = loopMode,
        loopCount = loopCount,
        loopIntervalMs = loopInterval
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("编辑流程") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("返回") }
                },
                actions = {
                    IconButton(onClick = { onSave(currentFlow()) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "保存")
                    }
                    IconButton(onClick = { onRun(currentFlow()) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "运行")
                    }
                }
            )
        },
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { showAddSheet = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Text(" 添加", maxLines = 1, softWrap = false, fontSize = 13.sp)
                }
                Button(
                    onClick = { if (isRecording) onStopRecord() else onStartRecord() },
                    modifier = Modifier.weight(1f),
                    colors = if (isRecording) {
                        androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    } else {
                        androidx.compose.material3.ButtonDefaults.buttonColors()
                    }
                ) {
                    Icon(Icons.Default.FiberManualRecord, null, modifier = Modifier.size(18.dp))
                    Text(
                        if (isRecording) " 完成" else " 录制",
                        maxLines = 1,
                        softWrap = false,
                        fontSize = 13.sp
                    )
                }
                Button(onClick = onOpenCrosshair, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.MyLocation, null, modifier = Modifier.size(18.dp))
                    Text(" 准星", maxLines = 1, softWrap = false, fontSize = 13.sp)
                }
            }
        }
    ) { padding ->
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SectionCard("基本信息") {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("流程名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LoopSettings(
                        loopMode = loopMode,
                        loopCount = loopCount,
                        loopIntervalMs = loopInterval,
                        onModeChange = { loopMode = it },
                        onCountChange = { loopCount = it },
                        onIntervalChange = { loopInterval = it }
                    )
                }
            }

            item {
                Text(
                    "步骤（${steps.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (steps.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            "还没有步骤。点击「录制」把手机上的操作录下来，或用「添加步骤」手动配置。",
                            Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            itemsIndexed(steps) { index, step ->
                StepCard(
                    index = index,
                    step = step,
                    onEdit = { editingIndex = index },
                    onToggle = {
                        steps = steps.toMutableList().also { list ->
                            list[index] = step.copy(enabled = !step.enabled)
                        }
                    },
                    onDelete = { steps = steps.filterIndexed { i, _ -> i != index } },
                    onDuplicate = {
                        steps = steps.toMutableList().also { list ->
                            list.add(index + 1, step.copy(id = java.util.UUID.randomUUID().toString()))
                        }
                    },
                    onMoveUp = {
                        if (index > 0) {
                            steps = steps.toMutableList().also {
                                val t = it[index - 1]; it[index - 1] = it[index]; it[index] = t
                            }
                        }
                    },
                    onMoveDown = {
                        if (index < steps.size - 1) {
                            steps = steps.toMutableList().also {
                                val t = it[index + 1]; it[index + 1] = it[index]; it[index] = t
                            }
                        }
                    }
                )
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("添加步骤", style = MaterialTheme.typography.titleMedium)
                StepType.entries.forEach { type ->
                    ListItem(
                        headlineContent = { Text(type.label) },
                        supportingContent = { Text(defaultStep(type).let(::stepSummary)) },
                        modifier = Modifier.clickable {
                            steps = steps + defaultStep(type)
                            showAddSheet = false
                        }
                    )
                }
                TextButton(onClick = { showAddSheet = false }) { Text("取消") }
            }
        }
    }

    editingIndex?.let { idx ->
        val step = steps.getOrNull(idx)
        if (step != null) {
            ModalBottomSheet(onDismissRequest = { editingIndex = null }) {
                StepEditSheet(
                    step = step,
                    onDismiss = { editingIndex = null },
                    onSave = { updated ->
                        steps = steps.toMutableList().also { it[idx] = updated }
                        editingIndex = null
                    }
                )
            }
        }
    }
}

fun defaultStep(type: StepType): Step = when (type) {
    StepType.TAP -> Step(type = type)
    StepType.LONG_PRESS -> Step(type = type, params = stepParamsHold(600))
    StepType.SWIPE -> Step(
        type = type,
        params = com.autopass.app.model.StepParams(x = 0.5f, y = 0.8f, x2 = 0.5f, y2 = 0.25f, durationMs = 400)
    )

    StepType.WAIT -> Step(type = type, params = com.autopass.app.model.StepParams(durationMs = 1000))
    StepType.LAUNCH_APP -> Step(type = type)
    StepType.KEY -> Step(type = type)
    StepType.SCREENSHOT -> Step(type = type)
}

private fun stepParamsHold(ms: Long) = com.autopass.app.model.StepParams(
    x = 0.5f, y = 0.5f, holdMs = ms
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoopSettings(
    loopMode: LoopMode,
    loopCount: Int,
    loopIntervalMs: Long,
    onModeChange: (LoopMode) -> Unit,
    onCountChange: (Int) -> Unit,
    onIntervalChange: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = loopMode.label,
                onValueChange = {},
                readOnly = true,
                label = { Text("循环方式") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                LoopMode.entries.forEach { m ->
                    DropdownMenuItem(
                        text = { Text(m.label) },
                        onClick = { onModeChange(m); expanded = false }
                    )
                }
            }
        }
        if (loopMode == LoopMode.N_TIMES) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = loopCount.toString(),
                    onValueChange = { onCountChange(it.filter { c -> c.isDigit() }.toIntOrNull() ?: 1) },
                    label = { Text("重复次数") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                NumberField(
                    label = "轮次间隔",
                    value = loopIntervalMs,
                    modifier = Modifier.weight(1f),
                    onChange = onIntervalChange
                )
            }
        }
    }
}

@Composable
private fun StepCard(
    index: Int,
    step: Step,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = onEdit,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    step.type.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (step.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    buildString {
                        append(stepSummary(step))
                        if (step.repeatCount > 1) append(" × ${step.repeatCount}")
                        if (step.delayBeforeMs > 0) append(" · 前置延迟 ${step.delayBeforeMs}ms")
                        if (step.repeatIntervalMs > 0 && step.repeatCount > 1)
                            append(" · 间隔 ${step.repeatIntervalMs}ms")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = step.enabled, onCheckedChange = { onToggle() })
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "更多")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("编辑") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("复制") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                        onClick = { menuOpen = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("上移") },
                        leadingIcon = { Icon(Icons.Default.ArrowUpward, null) },
                        onClick = { menuOpen = false; onMoveUp() }
                    )
                    DropdownMenuItem(
                        text = { Text("下移") },
                        leadingIcon = { Icon(Icons.Default.ArrowDownward, null) },
                        onClick = { menuOpen = false; onMoveDown() }
                    )
                    DropdownMenuItem(
                        text = { Text("删除") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepEditSheet(
    step: Step,
    onDismiss: () -> Unit,
    onSave: (Step) -> Unit
) {
    var local by remember { mutableStateOf(step) }
    val p = local.params

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("编辑步骤", style = MaterialTheme.typography.titleMedium)

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("启用该步骤")
            Switch(checked = local.enabled, onCheckedChange = { local = local.copy(enabled = it) })
        }

        when (local.type) {
            StepType.TAP, StepType.LONG_PRESS -> {
                RatioSlider("X 坐标", p.x) { v -> local = local.copy(params = p.copy(x = v)) }
                RatioSlider("Y 坐标", p.y) { v -> local = local.copy(params = p.copy(y = v)) }
                if (local.type == StepType.LONG_PRESS) {
                    NumberField(
                        label = "长按时长",
                        value = p.holdMs,
                        min = 100,
                        onChange = { local = local.copy(params = p.copy(holdMs = it)) }
                    )
                } else {
                    NumberField(
                        label = "按压时长",
                        value = p.holdMs,
                        min = 1,
                        max = 2000,
                        onChange = { local = local.copy(params = p.copy(holdMs = it)) }
                    )
                }
            }

            StepType.SWIPE -> {
                RatioSlider("起点 X", p.x) { v -> local = local.copy(params = p.copy(x = v)) }
                RatioSlider("起点 Y", p.y) { v -> local = local.copy(params = p.copy(y = v)) }
                RatioSlider("终点 X", p.x2) { v -> local = local.copy(params = p.copy(x2 = v)) }
                RatioSlider("终点 Y", p.y2) { v -> local = local.copy(params = p.copy(y2 = v)) }
                NumberField(
                    label = "滑动时长",
                    value = p.durationMs,
                    min = 50,
                    max = 10000,
                    onChange = { local = local.copy(params = p.copy(durationMs = it)) }
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("曲线滑动")
                    Switch(
                        checked = p.curve,
                        onCheckedChange = { local = local.copy(params = p.copy(curve = it)) }
                    )
                }
            }

            StepType.WAIT -> {
                NumberField(
                    label = "等待时长",
                    value = p.durationMs,
                    min = 0,
                    max = 600000,
                    onChange = { local = local.copy(params = p.copy(durationMs = it)) }
                )
            }

            StepType.LAUNCH_APP -> {
                OutlinedTextField(
                    value = p.packageName,
                    onValueChange = { local = local.copy(params = p.copy(packageName = it.trim())) },
                    label = { Text("应用包名") },
                    placeholder = { Text("如 com.example.app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "可以用「adb shell pm list packages」查包名",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            StepType.KEY -> {
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = p.keyAction,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("按键") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        listOf("BACK" to "返回", "HOME" to "主页", "RECENTS" to "最近任务", "NOTIF" to "通知栏")
                            .forEach { (v, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        local = local.copy(params = p.copy(keyAction = v))
                                        expanded = false
                                    }
                                )
                            }
                    }
                }
            }

            StepType.SCREENSHOT -> {
                Text(
                    "截图会保存到 App 私有目录 screenshots/，仅本机可见。",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField(
                label = "前置延迟",
                value = local.delayBeforeMs,
                modifier = Modifier.weight(1f),
                onChange = { local = local.copy(delayBeforeMs = it) }
            )
            NumberField(
                label = "重复次数",
                value = local.repeatCount.toLong(),
                min = 1,
                max = 9999,
                modifier = Modifier.weight(1f),
                onChange = { local = local.copy(repeatCount = it.toInt()) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField(
                label = "重复间隔",
                value = local.repeatIntervalMs,
                modifier = Modifier.weight(1f),
                onChange = { local = local.copy(repeatIntervalMs = it) }
            )
            NumberField(
                label = "随机抖动",
                value = local.jitterMs,
                max = 5000,
                modifier = Modifier.weight(1f),
                onChange = { local = local.copy(jitterMs = it) }
            )
        }
        OutlinedTextField(
            value = local.note,
            onValueChange = { local = local.copy(note = it) },
            label = { Text("备注") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) { Text("取消") }
            TextButton(onClick = { onSave(local) }) { Text("保存") }
        }
    }
}

@Composable
fun RatioSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("$label：${Format.percent(value)}", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f
        )
    }
}
