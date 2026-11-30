@file:OptIn(ExperimentalMaterial3Api::class)

package com.autopass.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autopass.app.model.Flow
import com.autopass.app.model.LoopMode
import com.autopass.app.model.Step
import com.autopass.app.model.StepType
import com.autopass.app.ui.theme.AppColors
import com.autopass.app.ui.theme.StepColors
import java.util.UUID

/**
 * 悬浮管理界面 —— **全功能页**（设计稿 screen 04 / 05 / 06 / 11）。
 *
 * 结构（自上而下）：
 * 1. panel-top  40dp：状态点 + 状态文字 + 工具按钮（历史 / 设置 / 收起；运行时追加暂停 / 停止）
 * 2. 权限缺失警示块（仅缺权限时出现）
 * 3. panel-body 流程列表（可滚动）
 * 4. panel-foot 44dp：新建 / 录制 / 导入 / 导出
 *
 * 约束（悬浮层没有 window token）：
 * - 不允许 AlertDialog / Dialog / ModalBottomSheet / DropdownMenu；
 *   「选择 / 确认」一律用整块面板替换或行内展开。
 * - 宽度由 FloatingManager 给（236dp），这里只用 fillMaxWidth() 适配。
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
    /** 正在运行的流程 id —— 按 id 匹配而不是名字，避免两个同名流程同时高亮 */
    runFlowId: String? = null,
    /** 运行中的进度文案，例如「3/12 步 · 8s」；非运行态为 null */
    runProgressText: String? = null,
    onPauseToggle: () -> Unit,
    onStopRun: () -> Unit,
    onRun: (Flow) -> Unit,
    onEdit: (Flow) -> Unit,
    onDelete: (Flow) -> Unit,
    onDuplicate: (Flow) -> Unit,
    onToggleFavorite: (Flow) -> Unit,
    onNew: () -> Unit,
    onRecord: () -> Unit,
    onOpenRuns: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenFull: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onSwitchCompact: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    message: String? = null
) {
    val c = AppColors.current
    // 行内展开的流程（点「更多」后在该行下方展开操作行，不弹任何浮层）
    var expandedFlowId by remember { mutableStateOf<String?>(null) }

    val statusColor: Color = when {
        !serviceOn -> c.pause          // 权限缺失 = 琥珀
        recording -> c.rec             // 录制中 = 红
        runPaused -> c.pause           // 暂停 = 琥珀
        else -> c.ok                   // 就绪 / 运行中 = 绿
    }
    val statusText = when {
        !serviceOn -> "权限缺失"
        recording -> "录制中"
        runActive && runPaused -> withFlowName("已暂停", runFlowName)
        runActive -> withFlowName("运行中", runFlowName)
        else -> "就绪 · ${flows.size} 个流程"
    }

    PanelSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {

            /* ---------------- ① 顶部行（40dp） ---------------- */
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(start = 10.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDot(color = statusColor, pulsing = serviceOn && runActive && !runPaused)
                Spacer(Modifier.width(8.dp))

                // 状态文字 + 拖动区（文字右侧的空白也是拖动区）
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectDragGestures { _, amount -> onDrag(amount.x, amount.y) }
                        }
                ) {
                    Text(
                        statusText,
                        fontSize = 12.sp,
                        color = c.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clickable { onOpenFull() }
                    )
                }

                if (runActive) {
                    PanelToolButton(
                        onClick = onPauseToggle,
                        icon = if (runPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (runPaused) "继续" else "暂停",
                        tint = if (runPaused) c.brand else c.text2
                    )
                    PanelToolButton(
                        onClick = onStopRun,
                        icon = Icons.Filled.Stop,
                        contentDescription = "停止",
                        tint = c.danger
                    )
                }
                // 运行中让位给「⏸ ■」：历史 / 设置暂时隐去，把宽度留给流程名（设计稿 05）
                if (!runActive) {
                    PanelToolButton(
                        onClick = onOpenRuns,
                        icon = Icons.Filled.History,
                        contentDescription = "运行历史"
                    )
                    PanelToolButton(
                        onClick = onOpenSettings,
                        icon = Icons.Filled.Settings,
                        contentDescription = "设置"
                    )
                }
                PanelToolButton(
                    onClick = onSwitchCompact,
                    icon = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "收起为窄条"
                )
            }

            /* ---------------- 运行中进度行（设计稿 05：「3/12 步 · 8s」） ---------------- */
            if (runActive && !runProgressText.isNullOrBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 26.dp, end = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        runProgressText!!,
                        fontSize = 11.sp,
                        color = c.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            /* ---------------- 权限缺失警示块 ---------------- */
            if (!serviceOn || !overlayOk) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.pause.copy(alpha = 0.08f))
                        .border(1.dp, c.pause.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 8.dp)
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            if (!serviceOn) "未开启无障碍，无法执行" else "未开启悬浮窗权限",
                            fontSize = 12.sp,
                            color = c.pause,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinePill("开无障碍", !serviceOn, onOpenAccessibility)
                            OutlinePill("开悬浮窗", !overlayOk, onOpenOverlay)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            /* ---------------- 瞬时提示条（A11yService 的错误提示） ---------------- */
            if (!message.isNullOrBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.pause.copy(alpha = 0.10f))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        message,
                        fontSize = 11.sp,
                        color = c.pause,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            /* ---------------- ② 流程列表 ---------------- */
            if (flows.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("还没有流程", fontSize = 12.sp, color = c.text3)
                }
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .padding(horizontal = 10.dp)
                ) {
                    itemsIndexed(flows) { index, flow ->
                        FlowRow(
                            flow = flow,
                            running = runActive && runFlowId != null && flow.id == runFlowId,
                            expanded = expandedFlowId == flow.id,
                            last = index == flows.lastIndex,
                            onRun = { onRun(flow) },
                            onMore = {
                                expandedFlowId = if (expandedFlowId == flow.id) null else flow.id
                            },
                            onEdit = { onEdit(flow) },
                            onDuplicate = { onDuplicate(flow) },
                            onFavorite = { onToggleFavorite(flow) },
                            onDelete = { onDelete(flow) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            /* ---------------- ③ 底部操作行（44dp） ---------------- */
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.hairline)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                FootItem(
                    icon = Icons.Filled.Add,
                    label = "新建",
                    tint = c.text2,
                    modifier = Modifier.weight(1f),
                    onClick = onNew
                )
                FootItem(
                    icon = if (recording) Icons.Filled.Check else Icons.Filled.FiberManualRecord,
                    label = "录制",
                    tint = if (recording) c.brand else c.rec,
                    modifier = Modifier.weight(1f),
                    onClick = onRecord
                )
                FootItem(
                    icon = Icons.Filled.FileDownload,
                    label = "导入",
                    tint = c.text2,
                    modifier = Modifier.weight(1f),
                    onClick = onImport
                )
                FootItem(
                    icon = Icons.Filled.FileUpload,
                    label = "导出",
                    tint = c.text2,
                    modifier = Modifier.weight(1f),
                    onClick = onExport
                )
            }
        }
    }
}

/**
 * 删除确认（设计稿 screen 10）。
 *
 * 注意：这里不能用 AlertDialog —— 悬浮面板的 ComposeView 挂在系统窗口上，
 * 没有 Activity 的 window token，弹窗会抛 BadTokenException 直接把 App 崩掉。
 * 所以做成「整块面板替换」的普通布局。
 */
@Composable
fun DeleteConfirm(name: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val c = AppColors.current
    PanelSurface(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "删除「$name」？",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.text1,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "此操作不可撤销",
                fontSize = 12.sp,
                color = c.text3
            )
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 取消：描边
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, c.border, RoundedCornerShape(14.dp))
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", fontSize = 13.sp, color = c.text2)
                }
                // 删除：危险红实心
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.danger)
                        .clickable { onConfirm() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "删除",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onError
                    )
                }
            }
        }
    }
}

/**
 * 悬浮管理界面 —— 编辑页（设计稿 screen 07 / 08）。
 *
 * 悬浮层没有输入法焦点，所以这里没有 TextField：
 * 名称走「重命名」回前台弹原生框，数值走「− / +」微调 + 点数值回前台弹原生数字框。
 * 所有改动立即落库（onChange）。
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
    onRecord: () -> Unit = {},
    /** 正在编辑的流程恰好是当前在跑的流程：提示一句「编辑不影响这一轮」 */
    runningHint: Boolean = false
) {
    val c = AppColors.current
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

    PanelSurface(Modifier.fillMaxWidth()) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
        ) {
            /* ---------------- 标题栏 ---------------- */
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PanelToolButton(
                        onClick = onCancel,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回"
                    )
                    Text(
                        if (flow.steps.isEmpty() && flow.name.startsWith("新流程")) "新建流程" else "编辑流程",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    PanelToolButton(
                        onClick = { onSave(local) },
                        icon = Icons.Filled.Check,
                        contentDescription = "保存",
                        tint = c.brand
                    )
                }
            }

            /* ---------------- 运行中提示 ---------------- */
            if (runningHint) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = c.pause
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "该流程正在运行，编辑不影响这一轮",
                            fontSize = 11.sp,
                            color = c.text3
                        )
                    }
                }
            }

            /* ---------------- 名称行 ---------------- */
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        local.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onRename(local) }) {
                        Text("重命名", fontSize = 12.sp, color = c.brand)
                    }
                }
            }

            /* ---------------- 循环模式 ---------------- */
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                ) {
                    Text("循环", fontSize = 12.sp, color = c.text3)
                    Spacer(Modifier.height(4.dp))
                    SegmentedControl(
                        items = LoopMode.entries.toList(),
                        selected = local.loopMode,
                        label = { it.label },
                        modifier = Modifier.fillMaxWidth()
                    ) { m -> update(local.copy(loopMode = m)) }
                    if (local.loopMode == LoopMode.N_TIMES) {
                        Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(6.dp))
                }
            }

            /* ---------------- 步骤列表 ---------------- */
            item {
                Text(
                    "步骤 · ${local.steps.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text3,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 2.dp)
                )
            }

            if (local.steps.isEmpty()) {
                item {
                    Text(
                        "还没有步骤，在下面选一个添加",
                        fontSize = 11.sp,
                        color = c.text3,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            itemsIndexed(local.steps) { index, step ->
                Column {
                    StepRow(
                        step = step,
                        expanded = expandedStep == step.id,
                        onToggle = {
                            expandedStep = if (expandedStep == step.id) null else step.id
                        },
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
                            onEditText = { field -> onTextRequest(local.id, step.id, field) },
                            onEditNumber = { field, value, min, max ->
                                onNumberRequest(local.id, step.id, field, value, min, max)
                            }
                        ) { newStep ->
                            update(local.replaceStep(step.id) { newStep })
                        }
                    }
                }
            }

            /* ---------------- 添加步骤 ---------------- */
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text("添加步骤", fontSize = 12.sp, color = c.text3)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip(
                            text = "准星取点",
                            icon = Icons.Filled.MyLocation,
                            tint = c.crosshair,
                            onClick = onCrosshair
                        )
                        MiniChip(
                            text = "录制",
                            icon = Icons.Filled.FiberManualRecord,
                            tint = c.rec,
                            onClick = onRecord
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    StepType.entries.toList().chunked(3).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.forEach { type ->
                                MiniChip(
                                    text = type.label,
                                    icon = null,
                                    tint = c.text2,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val s = defaultStep(type).copy(id = UUID.randomUUID().toString())
                                    update(local.copy(steps = local.steps + s))
                                    expandedStep = s.id
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

/* ====================================================================== *
 *  组件
 * ====================================================================== */

/** 顶部状态点：8dp 圆点（运行中呼吸） */
@Composable
private fun StatusDot(color: Color, pulsing: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "statusPulse")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "statusPulseAlpha"
    )
    Box(
        Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = if (pulsing) pulse else 1f))
    )
}

/** 描边小胶囊（权限提示里的「开无障碍 / 开悬浮窗」） */
@Composable
private fun OutlinePill(text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = AppColors.current
    Box(
        Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(999.dp))
            .border(1.dp, if (enabled) c.glassBorder else c.border, RoundedCornerShape(999.dp))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 11.sp,
            color = if (enabled) c.text2 else c.text3,
            maxLines = 1
        )
    }
}

/** 紧凑图标按钮（32dp 触控区） */
@Composable
private fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, Modifier.size(iconSize), tint = tint)
    }
}

/** 底部操作行的一项：20dp 图标 + 10sp 标签 */
@Composable
private fun FootItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = AppColors.current
    Column(
        modifier
            .fillMaxHeight()
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, label, Modifier.size(20.dp), tint = tint)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 10.sp, color = c.text3, maxLines = 1)
    }
}

/** 小 chip（添加步骤区） */
@Composable
private fun MiniChip(
    text: String,
    icon: ImageVector?,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = AppColors.current
    Row(
        modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.surface2)
            .border(1.dp, c.border, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(14.dp), tint = tint)
        }
        Text(text, fontSize = 11.sp, color = c.text1, maxLines = 1)
    }
}

/** 列表中的一条流程 */
@Composable
private fun FlowRow(
    flow: Flow,
    running: Boolean,
    expanded: Boolean,
    last: Boolean,
    onRun: () -> Unit,
    onMore: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    val c = AppColors.current
    Column(
        Modifier
            .fillMaxWidth()
            // 正在运行的那一行：左侧 2dp 品牌色竖条
            .drawBehind {
                if (running) {
                    drawRect(color = c.brand, size = Size(2.dp.toPx(), size.height))
                }
            }
            .padding(start = if (running) 8.dp else 0.dp, end = 4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                flow.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.text1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconAction(
                icon = Icons.Filled.PlayArrow,
                contentDescription = "运行",
                tint = c.brand,
                iconSize = 16.dp,
                onClick = onRun
            )
            IconAction(
                icon = Icons.Filled.MoreVert,
                contentDescription = "更多",
                tint = c.text2,
                iconSize = 18.dp,
                onClick = onMore
            )
        }
        Text(
            flowMetaLine(flow),
            fontSize = 11.sp,
            color = c.text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (expanded) {
            Spacer(Modifier.height(4.dp))
            // 展开区上方的虚线分隔
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .drawBehind {
                        drawLine(
                            color = c.hairline,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                        )
                    }
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(
                    icon = Icons.Filled.Edit,
                    contentDescription = "编辑",
                    tint = c.text2,
                    iconSize = 18.dp,
                    onClick = onEdit
                )
                IconAction(
                    icon = Icons.Filled.ContentCopy,
                    contentDescription = "复制",
                    tint = c.text2,
                    iconSize = 18.dp,
                    onClick = onDuplicate
                )
                IconAction(
                    icon = if (flow.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = "收藏",
                    tint = if (flow.favorite) c.pause else c.text2,
                    iconSize = 18.dp,
                    onClick = onFavorite
                )
                IconAction(
                    icon = Icons.Filled.Delete,
                    contentDescription = "删除",
                    tint = c.danger,
                    iconSize = 18.dp,
                    onClick = onDelete
                )
            }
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

/** 步骤行（30dp 高，底部 hairline） */
@Composable
private fun StepRow(
    step: Step,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEnabled: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit
) {
    val c = AppColors.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 类型色方块
            Box(
                Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(StepColors.of(step.type))
            )
            Spacer(Modifier.width(7.dp))
            // 类型名 + 摘要（点这一块展开参数）
            Row(
                Modifier
                    .weight(1f)
                    .clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    step.type.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.text1,
                    maxLines = 1
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stepSummary(step),
                    fontSize = 11.sp,
                    color = c.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            MiniToggle(checked = step.enabled, onCheckedChange = { onEnabled() })
            IconAction(
                icon = Icons.Filled.KeyboardArrowUp,
                contentDescription = "上移",
                tint = c.text2,
                iconSize = 16.dp,
                onClick = onUp
            )
            IconAction(
                icon = Icons.Filled.KeyboardArrowDown,
                contentDescription = "下移",
                tint = c.text2,
                iconSize = 16.dp,
                onClick = onDown
            )
            IconAction(
                icon = Icons.Filled.Delete,
                contentDescription = "删除",
                tint = c.danger,
                iconSize = 16.dp,
                onClick = onDelete
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.hairline)
        )
    }
}

/** 小开关（28 × 16，行内启用 / 禁用） */
@Composable
private fun MiniToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = AppColors.current
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 14.dp else 2.dp,
        animationSpec = tween(140),
        label = "toggleKnob"
    )
    Box(
        Modifier
            .width(28.dp)
            .height(16.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) c.brandSoft else Color.Transparent)
            .border(1.dp, if (checked) c.brand else c.borderStrong, RoundedCornerShape(999.dp))
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .padding(start = knobOffset)
                .size(10.dp)
                .clip(CircleShape)
                .background(if (checked) c.text1 else c.text3)
        )
    }
}

/** 步骤参数编辑（行内展开，不用 BottomSheet / Dialog） */
@Composable
private fun StepParamsEditor(
    step: Step,
    onEditText: (field: String) -> Unit = {},
    onEditNumber: (field: String, value: Long, min: Long, max: Long) -> Unit = { _, _, _, _ -> },
    onChange: (Step) -> Unit
) {
    val c = AppColors.current
    val p = step.params
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 19.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (step.type) {
            StepType.TAP, StepType.LONG_PRESS -> {
                RatioSliderRow("X 坐标", p.x) { v -> onChange(step.copy(params = p.copy(x = v))) }
                RatioSliderRow("Y 坐标", p.y) { v -> onChange(step.copy(params = p.copy(y = v))) }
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
                RatioSliderRow("起点 X", p.x) { v -> onChange(step.copy(params = p.copy(x = v))) }
                RatioSliderRow("起点 Y", p.y) { v -> onChange(step.copy(params = p.copy(y = v))) }
                RatioSliderRow("终点 X", p.x2) { v -> onChange(step.copy(params = p.copy(x2 = v))) }
                RatioSliderRow("终点 Y", p.y2) { v -> onChange(step.copy(params = p.copy(y2 = v))) }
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
                    Text(
                        "应用包名",
                        fontSize = 11.sp,
                        color = c.text2,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        p.packageName.ifBlank { "未设置" },
                        fontSize = 11.sp,
                        color = c.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onEditText("packageName") }) {
                        Text("输入", fontSize = 12.sp, color = c.brand)
                    }
                }
            }

            StepType.KEY -> {
                Text("按键", fontSize = 11.sp, color = c.text2)
                FlowChips(
                    listOf("BACK" to "返回", "HOME" to "主页", "RECENTS" to "最近任务", "NOTIF" to "通知栏"),
                    label = { it.second },
                    onPick = { onChange(step.copy(params = p.copy(keyAction = it.first))) }
                )
            }

            StepType.SCREENSHOT -> {
                Text("截图保存到 App 私有目录，无需参数", fontSize = 11.sp, color = c.text3)
            }
        }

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
        // 「重复」和「间隔」各占一整行：236dp 宽里并排放不下标签，标签会被挤掉
        NumberStepper(
            label = "重复",
            value = step.repeatCount.toLong(),
            suffix = "次",
            min = 1,
            max = 100000,
            step = 1,
            modifier = Modifier.fillMaxWidth(),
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
            modifier = Modifier.fillMaxWidth(),
            onChange = { onChange(step.copy(repeatIntervalMs = it)) },
            onExact = { onEditNumber("repeatIntervalMs", step.repeatIntervalMs, 0L, 600000L) }
        )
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

/** 横向排列的 chip 组（3 列换行） */
@Composable
private fun <T> FlowChips(items: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    val c = AppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        items.chunked(3).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { item ->
                    Box(
                        Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.surface2)
                            .border(1.dp, c.border, RoundedCornerShape(8.dp))
                            .clickable { onPick(item) }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label(item), fontSize = 11.sp, color = c.text1, maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/* ====================================================================== *
 *  文案
 * ====================================================================== */

/** 状态文案里的流程名：没有名字时就不带「· 」尾巴 */
private fun withFlowName(prefix: String, flowName: String?): String =
    if (flowName.isNullOrBlank()) prefix else "$prefix · $flowName"

/** 流程行的第二行：「12 步 · 循环 · 上次 10:24」 */
private fun flowMetaLine(flow: Flow): String {    val sb = StringBuilder()
    sb.append("${flow.steps.size} 步 · ")
    sb.append(
        when (flow.loopMode) {
            LoopMode.ONCE -> "单次"
            LoopMode.N_TIMES -> "循环 ×${flow.loopCount}"
            LoopMode.UNTIL_STOPPED -> "循环"
        }
    )
    if (flow.lastRunAt > 0) {
        sb.append(" · 上次 ")
        sb.append(shortRelativeTime(flow.lastRunAt))
    }
    return sb.toString()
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
