package com.example.autoclicker.data.repository

import com.example.autoclicker.data.db.ScriptDao
import com.example.autoclicker.data.db.ScriptEntity
import com.example.autoclicker.model.ActionType
import com.example.autoclicker.model.Script
import com.example.autoclicker.model.ScriptEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ScriptRepository(private val scriptDao: ScriptDao) {

    fun getAllScripts(): Flow<List<Script>> {
        return scriptDao.getAll().map { entities ->
            entities.map { it.toScript() }
        }
    }

    suspend fun saveScript(name: String, events: List<ScriptEvent>, loopCount: Int = 1, intervalMs: Long = 1000L): Long {
        validateScript(name, events, loopCount, intervalMs)
        val eventsJson = eventsToJson(events)
        val entity = ScriptEntity(
            name = name,
            eventsJson = eventsJson,
            loopCount = loopCount,
            intervalMs = intervalMs
        )
        return withContext(Dispatchers.IO) {
            scriptDao.insert(entity)
        }
    }

    suspend fun deleteScript(id: Long) {
        val entity = withContext(Dispatchers.IO) { scriptDao.getById(id) } ?: return
        withContext(Dispatchers.IO) {
            scriptDao.delete(entity)
        }
    }

    suspend fun renameScript(id: Long, name: String) {
        withContext(Dispatchers.IO) {
            scriptDao.rename(id, name)
        }
    }

    suspend fun getScript(id: Long): Script? {
        return withContext(Dispatchers.IO) {
            scriptDao.getById(id)?.toScript()
        }
    }

    suspend fun updateSettings(id: Long, loopCount: Int, intervalMs: Long) {
        val entity = withContext(Dispatchers.IO) { scriptDao.getById(id) } ?: return
        val updated = entity.copy(loopCount = loopCount, intervalMs = intervalMs)
        withContext(Dispatchers.IO) {
            scriptDao.insert(updated)
        }
    }

    suspend fun importFromJson(jsonStr: String): Long {
        return withContext(Dispatchers.IO) {
            require(jsonStr.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) {
                "导入文件不能超过 ${MAX_IMPORT_BYTES / 1024 / 1024}MB"
            }
            val events = parseEventsFromJson(jsonStr)
            val jsonObj = JSONObject(jsonStr)
            val name = jsonObj.optString("name", "导入_${System.currentTimeMillis() % 100000}").trim()
            val loopCount = jsonObj.optInt("loopCount", 1)
            val intervalMs = jsonObj.optLong("intervalMs", 1000L)
            validateScript(name, events, loopCount, intervalMs)
            val eventsJson = eventsToJson(events)
            val entity = ScriptEntity(
                name = name,
                eventsJson = eventsJson,
                loopCount = loopCount,
                intervalMs = intervalMs
            )
            scriptDao.insert(entity)
        }
    }

    private fun parseEventsFromJson(jsonStr: String): List<ScriptEvent> {
        val jsonObj = JSONObject(jsonStr)
        val eventsArray = jsonObj.optJSONArray("events")
            ?: throw IllegalArgumentException("缺少 events 数组")
        require(eventsArray.length() in 1..MAX_EVENT_COUNT) {
            "脚本操作数量必须在 1..$MAX_EVENT_COUNT 之间"
        }
        return parseEvents(eventsArray.toString())
    }

    private fun validateScript(
        name: String,
        events: List<ScriptEvent>,
        loopCount: Int,
        intervalMs: Long
    ) {
        require(name.isNotBlank()) { "脚本名称不能为空" }
        require(name.length <= MAX_NAME_LENGTH) { "脚本名称不能超过 $MAX_NAME_LENGTH 个字符" }
        require(events.size in 1..MAX_EVENT_COUNT) {
            "脚本操作数量必须在 1..$MAX_EVENT_COUNT 之间"
        }
        require(loopCount in 0..MAX_LOOP_COUNT) {
            "循环次数必须在 0..$MAX_LOOP_COUNT 之间"
        }
        require(intervalMs in 0L..MAX_INTERVAL_MS) {
            "循环间隔必须在 0..$MAX_INTERVAL_MS 毫秒之间"
        }
        events.forEachIndexed { index, event ->
            require(event.xPercent.isFinite() && event.xPercent in 0f..1f) {
                "第 ${index + 1} 个操作的 X 坐标无效"
            }
            require(event.yPercent.isFinite() && event.yPercent in 0f..1f) {
                "第 ${index + 1} 个操作的 Y 坐标无效"
            }
            require(event.delayMs in 0L..MAX_EVENT_DELAY_MS) {
                "第 ${index + 1} 个操作的延迟无效"
            }
            event.durationMs?.let {
                require(it in 1L..MAX_ACTION_DURATION_MS) {
                    "第 ${index + 1} 个操作的持续时间无效"
                }
            }
            if (event.actionType == ActionType.SWIPE) {
                val endX = event.endXPercent
                val endY = event.endYPercent
                require(endX != null && endX.isFinite() && endX in 0f..1f) {
                    "第 ${index + 1} 个滑动操作的终点 X 坐标无效"
                }
                require(endY != null && endY.isFinite() && endY in 0f..1f) {
                    "第 ${index + 1} 个滑动操作的终点 Y 坐标无效"
                }
            }
        }
    }

    fun exportToJson(script: Script): String {
        val json = JSONObject().apply {
            put("name", script.name)
            put("loopCount", script.loopCount)
            put("intervalMs", script.intervalMs)
            put("createdAt", script.createdAt)
            put("events", JSONArray().apply {
                script.events.forEach { event ->
                    put(JSONObject().apply {
                        put("xPercent", event.xPercent.toDouble())
                        put("yPercent", event.yPercent.toDouble())
                        put("delayMs", event.delayMs)
                        put("actionType", event.actionType.name)
                        event.endXPercent?.let { put("endXPercent", it.toDouble()) }
                        event.endYPercent?.let { put("endYPercent", it.toDouble()) }
                        event.durationMs?.let { put("durationMs", it) }
                    })
                }
            })
        }
        return json.toString(2)
    }

    private fun eventsToJson(events: List<ScriptEvent>): String {
        val array = JSONArray()
        events.forEach { event ->
            array.put(JSONObject().apply {
                put("xPercent", event.xPercent.toDouble())
                put("yPercent", event.yPercent.toDouble())
                put("delayMs", event.delayMs)
                put("actionType", event.actionType.name)
                event.endXPercent?.let { put("endXPercent", it.toDouble()) }
                event.endYPercent?.let { put("endYPercent", it.toDouble()) }
                event.durationMs?.let { put("durationMs", it) }
            })
        }
        return array.toString()
    }

    private fun ScriptEntity.toScript(): Script {
        val eventList = parseEvents(eventsJson)
        return Script(
            id = id,
            name = name,
            events = eventList,
            loopCount = loopCount,
            intervalMs = intervalMs,
            createdAt = createdAt
        )
    }

    private fun parseEvents(json: String): List<ScriptEvent> {
        val array = JSONArray(json)
        val events = mutableListOf<ScriptEvent>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            events.add(
                ScriptEvent(
                    xPercent = obj.getDouble("xPercent").toFloat(),
                    yPercent = obj.getDouble("yPercent").toFloat(),
                    delayMs = obj.getLong("delayMs"),
                    actionType = ActionType.valueOf(obj.getString("actionType")),
                    endXPercent = if (obj.has("endXPercent")) obj.getDouble("endXPercent").toFloat() else null,
                    endYPercent = if (obj.has("endYPercent")) obj.getDouble("endYPercent").toFloat() else null,
                    durationMs = if (obj.has("durationMs")) obj.getLong("durationMs") else null
                )
            )
        }
        return events
    }

    companion object {
        const val MAX_IMPORT_BYTES = 2 * 1024 * 1024
        const val MAX_EVENT_COUNT = 10_000
        const val MAX_LOOP_COUNT = 1_000_000
        const val MAX_INTERVAL_MS = 86_400_000L

        private const val MAX_NAME_LENGTH = 100
        private const val MAX_EVENT_DELAY_MS = 86_400_000L
        private const val MAX_ACTION_DURATION_MS = 600_000L
    }
}
