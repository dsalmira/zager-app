package com.zager.app.util

import com.zager.app.data.ActivityWheelPreset
import com.zager.app.data.RealtimeEvent
import com.zager.app.data.ZagerApiClient
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object ActivitySessionStore {
    private val _roomsByKey = MutableStateFlow<Map<String, Map<String, JSONObject>>>(emptyMap())
    val roomsByKey: StateFlow<Map<String, Map<String, JSONObject>>> = _roomsByKey.asStateFlow()

    private val _serverClockOffsetMs = MutableStateFlow(0L)
    val serverClockOffsetMs: StateFlow<Long> = _serverClockOffsetMs.asStateFlow()

    private val _watchReactions = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
    val watchReactions: StateFlow<List<Pair<Long, String>>> = _watchReactions.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private val _presets = MutableStateFlow<List<ActivityWheelPreset>>(
        listOf(
            ActivityWheelPreset("food", "🍜 Hôm nay ăn gì?", listOf("Phở bò", "Bún chả", "Cơm tấm", "Bánh mì", "Mì cay", "Trà sữa + đồ vặt", "Lẩu nướng", "Sushi")),
            ActivityWheelPreset("weekend", "🎉 Đi đâu cuối tuần?", listOf("Cà phê chill", "Xem phim", "Đi ăn lẩu", "Ở nhà chơi game", "Dạo phố / hồ", "Đi bowling", "Karaoke", "Ngủ nướng")),
            ActivityWheelPreset("chore", "🧹 Ai làm việc nhà?", listOf("Người A", "Người B", "Người C", "Cả nhóm cùng làm", "Miễn 1 lượt", "Quay lại lần nữa")),
            ActivityWheelPreset("game", "🎮 Chơi gì bây giờ?", listOf("Caro", "Nối từ", "Vẽ đoán chữ", "Trivia đố vui", "Vẽ chung", "Xem chung YouTube"))
        )
    )
    val presets: StateFlow<List<ActivityWheelPreset>> = _presets.asStateFlow()

    private val _triviaCategories = MutableStateFlow(
        listOf("Tất cả", "Khoa học", "Địa lý", "Lịch sử VN", "Văn hóa & Đời sống", "Công nghệ", "Thể thao & Giải trí", "Đố mẹo")
    )
    val triviaCategories: StateFlow<List<String>> = _triviaCategories.asStateFlow()

    private val loadedKeys = mutableSetOf<String>()
    private var presetsLoaded = false
    private var reactSeq = 1L

    fun dmRoomKey(meId: String, friendId: String): String {
        val pair = listOf(meId, friendId).sorted()
        return "dm:${pair[0]}:${pair[1]}"
    }

    fun groupRoomKey(groupId: String): String = "g:$groupId"

    fun clearAll() {
        _roomsByKey.value = emptyMap()
        _watchReactions.value = emptyList()
        loadedKeys.clear()
    }

    fun handleWsEvent(event: RealtimeEvent.ActivityEvent) {
        if (event.sentAt > 0L) {
            _serverClockOffsetMs.value = event.sentAt - System.currentTimeMillis()
        }
        val roomKey = event.roomKey
        if (roomKey.isBlank()) return
        when (event.action) {
            "error" -> {
                if (!event.error.isNullOrBlank()) _errors.tryEmit(event.error)
                return
            }
            "close" -> {
                val cur = _roomsByKey.value.toMutableMap()
                val slot = cur[roomKey]?.toMutableMap() ?: return
                slot.remove(event.activity)
                cur[roomKey] = slot
                _roomsByKey.value = cur
                return
            }
            "react" -> {
                val em = event.emoji.orEmpty().ifBlank { "❤️" }
                pushLocalReaction(em)
                return
            }
            "strokes" -> {
                val rawArr = event.strokesJson ?: return
                val incoming = runCatching { JSONArray(rawArr) }.getOrNull() ?: return
                val cur = _roomsByKey.value.toMutableMap()
                val slot = cur[roomKey]?.toMutableMap() ?: return
                val existing = slot[event.activity] ?: return
                val copy = JSONObject(existing.toString())
                val arr = copy.optJSONArray("strokes") ?: JSONArray()
                for (i in 0 until incoming.length()) {
                    incoming.optJSONObject(i)?.let { arr.put(it) }
                }
                while (arr.length() > 200) arr.remove(0)
                copy.put("strokes", arr)
                copy.put("_rev", System.nanoTime())
                slot[event.activity] = copy
                cur[roomKey] = slot
                _roomsByKey.value = cur
                return
            }
        }
        val stateStr = event.stateJson ?: return
        val obj = runCatching { JSONObject(stateStr) }.getOrNull() ?: return
        obj.put("_rev", System.nanoTime())
        val cur = _roomsByKey.value.toMutableMap()
        val slot = cur[roomKey]?.toMutableMap() ?: mutableMapOf()
        slot[event.activity] = obj
        cur[roomKey] = slot
        _roomsByKey.value = cur
    }

    fun pushLocalReaction(emoji: String) {
        val nextId = reactSeq++
        val updated = (_watchReactions.value + (nextId to emoji)).takeLast(14)
        _watchReactions.value = updated
    }

    fun appendLocalStroke(roomKey: String, activity: String, strokeObj: JSONObject) {
        val cur = _roomsByKey.value.toMutableMap()
        val slot = cur[roomKey]?.toMutableMap() ?: return
        val existing = slot[activity] ?: return
        val copy = JSONObject(existing.toString())
        val arr = copy.optJSONArray("strokes") ?: JSONArray()
        arr.put(strokeObj)
        while (arr.length() > 200) arr.remove(0)
        copy.put("strokes", arr)
        copy.put("_rev", System.nanoTime())
        slot[activity] = copy
        cur[roomKey] = slot
        _roomsByKey.value = cur
    }

    fun ensureLocalWatchSlot(roomKey: String, groupId: String?) {
        val cur = _roomsByKey.value.toMutableMap()
        val slot = cur[roomKey]?.toMutableMap() ?: mutableMapOf()
        if (!slot.containsKey("watch")) {
            slot["watch"] = JSONObject().apply {
                put("activity", "watch")
                put("roomKey", roomKey)
                if (!groupId.isNullOrBlank()) put("groupId", groupId)
                put("queue", JSONArray())
                put("isPlaying", false)
                put("positionMs", 0L)
            }
            cur[roomKey] = slot
            _roomsByKey.value = cur
        }
    }

    suspend fun ensureRoomLoaded(api: ZagerApiClient, baseUrl: String, token: String, roomKey: String) {
        if (!loadedKeys.add(roomKey)) return
        api.getActivityState(baseUrl, token, roomKey).onSuccess { map ->
            if (map.isEmpty()) return@onSuccess
            val cur = _roomsByKey.value.toMutableMap()
            val slot = cur[roomKey]?.toMutableMap() ?: mutableMapOf()
            map.forEach { (k, v) ->
                v.put("_rev", System.nanoTime())
                slot[k] = v
            }
            cur[roomKey] = slot
            _roomsByKey.value = cur
        }
        if (!presetsLoaded) {
            api.getActivityPresets(baseUrl).onSuccess { (cats, wheelPresets) ->
                if (cats.isNotEmpty()) _triviaCategories.value = cats
                if (wheelPresets.isNotEmpty()) _presets.value = wheelPresets
                presetsLoaded = true
            }
        }
    }

    fun sendAction(
        api: ZagerApiClient,
        roomKey: String,
        groupId: String?,
        friendId: String?,
        activity: String,
        action: String,
        extras: JSONObject = JSONObject()
    ): Boolean {
        val payload = JSONObject(extras.toString()).apply {
            put("type", "activity")
            put("activity", activity)
            put("action", action)
            put("roomKey", roomKey)
            if (!groupId.isNullOrBlank()) put("groupId", groupId)
            if (!friendId.isNullOrBlank()) put("toUserId", friendId)
        }
        val ok = api.sendWsPayload(payload)
        if (!ok) {
            _errors.tryEmit("Chưa kết nối tới máy chủ — đang thử kết nối lại...")
        }
        return ok
    }
}
