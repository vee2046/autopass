package com.autopass.app.model

import kotlinx.serialization.Serializable
import java.util.UUID

/** 支持的动作类型 */
@Serializable
enum class StepType(val label: String) {
    TAP("点击"),
    LONG_PRESS("长按"),
    SWIPE("滑动"),
    WAIT("等待"),
    LAUNCH_APP("启动应用"),
    KEY("按键"),
    SCREENSHOT("截图");

    companion object {
        fun from(name: String?): StepType = entries.firstOrNull { it.name == name } ?: TAP
    }
}

/** 步骤参数（坐标统一用 0f~1f 的相对比例，保证换机型可用） */
@Serializable
data class StepParams(
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val x2: Float = 0.5f,
    val y2: Float = 0.5f,
    val holdMs: Long = 60L,
    val durationMs: Long = 400L,
    val curve: Boolean = false,
    val packageName: String = "",
    val keyAction: String = "BACK",
    val text: String = ""
)

@Serializable
data class Step(
    val id: String = UUID.randomUUID().toString(),
    val type: StepType = StepType.TAP,
    val enabled: Boolean = true,
    val delayBeforeMs: Long = 0L,
    val repeatCount: Int = 1,
    val repeatIntervalMs: Long = 500L,
    val jitterMs: Long = 0L,
    val note: String = "",
    val params: StepParams = StepParams()
)

@Serializable
enum class LoopMode(val label: String) {
    ONCE("执行一次"),
    N_TIMES("重复 N 次"),
    UNTIL_STOPPED("一直执行")
}

@Serializable
data class Flow(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "未命名流程",
    val description: String = "",
    val loopMode: LoopMode = LoopMode.ONCE,
    val loopCount: Int = 1,
    val loopIntervalMs: Long = 1000L,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastRunAt: Long = 0L,
    val runCount: Int = 0,
    val steps: List<Step> = emptyList()
)

@Serializable
enum class RunStatus(val label: String) {
    SUCCESS("成功"),
    FAILED("失败"),
    STOPPED("已停止")
}

@Serializable
enum class StepResult(val label: String) {
    SUCCESS("成功"),
    FAILED("失败"),
    SKIPPED("跳过")
}

@Serializable
data class StepRun(
    val stepId: String = "",
    val orderIndex: Int = 0,
    val typeName: String = "",
    val startedAt: Long = 0L,
    val durationMs: Long = 0L,
    val result: StepResult = StepResult.SUCCESS,
    val error: String = ""
)

@Serializable
data class RunRecord(
    val id: String = UUID.randomUUID().toString(),
    val flowId: String = "",
    val flowName: String = "",
    val startedAt: Long = 0L,
    val endedAt: Long = 0L,
    val durationMs: Long = 0L,
    val status: RunStatus = RunStatus.SUCCESS,
    val trigger: String = "手动",
    val error: String = "",
    val stepRuns: List<StepRun> = emptyList()
)

/** 导出文件结构 */
@Serializable
data class FlowFile(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val flows: List<Flow> = emptyList()
)
