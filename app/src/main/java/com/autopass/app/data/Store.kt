package com.autopass.app.data

import android.content.Context
import android.content.SharedPreferences
import com.autopass.app.model.Flow
import com.autopass.app.model.FlowFile
import com.autopass.app.model.RunRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 纯本地存储：流程与运行记录都以 JSON 文件保存在 app 私有目录。
 * 不申请存储权限，也没有任何网络访问。
 */
class Store(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val flowSerializer = ListSerializer(Flow.serializer())
    private val runSerializer = ListSerializer(RunRecord.serializer())

    private val _flows = MutableStateFlow<List<Flow>>(emptyList())
    val flows = _flows.asStateFlow()

    private val _runs = MutableStateFlow<List<RunRecord>>(emptyList())
    val runs = _runs.asStateFlow()

    init {
        loadFlows()
        loadRuns()
    }

    private fun flowFile() = File(appContext.filesDir, "flows.json")
    private fun runFile() = File(appContext.filesDir, "runs.json")

    private fun loadFlows() {
        val f = flowFile()
        if (!f.exists()) return
        runCatching { json.decodeFromString(flowSerializer, f.readText()) }
            .onSuccess { _flows.value = it }
            .onFailure { _flows.value = emptyList() }
    }

    private fun loadRuns() {
        val f = runFile()
        if (!f.exists()) return
        runCatching { json.decodeFromString(runSerializer, f.readText()) }
            .onSuccess { _runs.value = it.takeLast(MAX_RUNS) }
            .onFailure { _runs.value = emptyList() }
    }

    private fun persistFlows() {
        runCatching { flowFile().writeText(json.encodeToString(flowSerializer, _flows.value)) }
    }

    private fun persistRuns() {
        runCatching { runFile().writeText(json.encodeToString(runSerializer, _runs.value)) }
    }

    // ---------- 流程 ----------

    fun upsertFlow(flow: Flow) {
        val updated = flow.copy(updatedAt = System.currentTimeMillis())
        val list = _flows.value.toMutableList()
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) list[idx] = updated else list.add(0, updated)
        _flows.value = list
        persistFlows()
    }

    fun deleteFlow(id: String) {
        _flows.value = _flows.value.filterNot { it.id == id }
        persistFlows()
    }

    fun duplicateFlow(id: String): Flow? {
        val src = _flows.value.firstOrNull { it.id == id } ?: return null
        val copy = src.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = src.name + " 副本",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            lastRunAt = 0L,
            runCount = 0,
            steps = src.steps.map { it.copy(id = java.util.UUID.randomUUID().toString()) }
        )
        _flows.value = listOf(copy) + _flows.value
        persistFlows()
        return copy
    }

    fun toggleFavorite(id: String) {
        val list = _flows.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
        _flows.value = list
        persistFlows()
    }

    fun markRun(flowId: String) {
        val list = _flows.value.map {
            if (it.id == flowId) it.copy(lastRunAt = System.currentTimeMillis(), runCount = it.runCount + 1) else it
        }
        _flows.value = list
        persistFlows()
    }

    fun getFlow(id: String): Flow? = _flows.value.firstOrNull { it.id == id }

    // ---------- 运行记录 ----------

    fun addRun(record: RunRecord) {
        _runs.value = (_runs.value + record).takeLast(MAX_RUNS)
        persistRuns()
    }

    fun clearRuns() {
        _runs.value = emptyList()
        persistRuns()
    }

    // ---------- 导入导出 ----------

    fun exportFlows(flows: List<Flow>): String =
        json.encodeToString(FlowFile.serializer(), FlowFile(flows = flows))

    /** 返回导入的流程数量，失败抛异常由调用方提示 */
    fun importFlows(text: String): Int {
        val file = json.decodeFromString(FlowFile.serializer(), text)
        if (file.flows.isEmpty()) return 0
        val existing = _flows.value
        val merged = file.flows.map { f ->
            val clash = existing.any { it.id == f.id }
            if (clash) f.copy(id = java.util.UUID.randomUUID().toString()) else f
        }
        _flows.value = merged + existing
        persistFlows()
        return merged.size
    }

    companion object {
        const val MAX_RUNS = 200
    }
}

/** 轻量偏好设置 */
class Settings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("autopass_settings", Context.MODE_PRIVATE)

    var defaultIntervalMs: Long
        get() = prefs.getLong("default_interval", 500L)
        set(v) = prefs.edit().putLong("default_interval", v).apply()

    var defaultJitterMs: Long
        get() = prefs.getLong("default_jitter", 0L)
        set(v) = prefs.edit().putLong("default_jitter", v).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", true)
        set(v) = prefs.edit().putBoolean("keep_screen_on", v).apply()

    var notifyOnFinish: Boolean
        get() = prefs.getBoolean("notify_finish", true)
        set(v) = prefs.edit().putBoolean("notify_finish", v).apply()

    var gestureGapMs: Long
        get() = prefs.getLong("gesture_gap", 60L)
        set(v) = prefs.edit().putLong("gesture_gap", v).apply()

    /** 是否已经问过一次通知权限，避免反复打扰 */
    var notifAsked: Boolean
        get() = prefs.getBoolean("notif_asked", false)
        set(v) = prefs.edit().putBoolean("notif_asked", v).apply()

    /** 运行时是否显示「点击位置」准星标记 */
    var showStepMarker: Boolean
        get() = prefs.getBoolean("show_step_marker", true)
        set(v) {
            prefs.edit().putBoolean("show_step_marker", v).apply()
            _showStepMarkerFlow.value = v
        }

    /**
     * showStepMarker 的响应式镜像：悬浮条 👁 图标、主界面设置开关、
     * 执行标记的实时显隐都订阅它，保证三处永远一致。
     */
    private val _showStepMarkerFlow =
        MutableStateFlow(prefs.getBoolean("show_step_marker", true))
    val showStepMarkerFlow = _showStepMarkerFlow.asStateFlow()
}
