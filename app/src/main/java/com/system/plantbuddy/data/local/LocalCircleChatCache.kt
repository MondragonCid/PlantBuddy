package com.system.plantbuddy.data.local

import android.content.Context
import android.content.SharedPreferences
import com.system.plantbuddy.data.model.CircleMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class CachedCircleMessage(
    val id: String,
    val circleId: String,
    val senderUserId: String,
    val senderDisplayName: String,
    val body: String,
    val plantId: String? = null,
    val plantName: String = "",
    val createdAtMillis: Long,
)

@Serializable
private data class CachedCircleChatState(
    val messages: List<CachedCircleMessage> = emptyList(),
)

/**
 * Thread-safe local cache & pre-migration fallback for Shared Garden Circle chat messages.
 */
object LocalCircleChatCache {

    private const val PREFS_NAME = "garden_circle_chat_local_cache"
    private const val KEY_STATE = "circle_chat_state_json"
    private const val MAX_CACHED_MESSAGES_PER_CIRCLE = 150

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var prefs: SharedPreferences? = null
    private var cachedState: CachedCircleChatState? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    fun getMessages(circleId: String, currentUserId: String, limit: Int = 100): List<CircleMessage> {
        return synchronized(lock) {
            loadState().messages
                .filter { it.circleId == circleId }
                .sortedWith(compareBy<CachedCircleMessage> { it.createdAtMillis }.thenBy { it.id })
                .takeLast(limit.coerceAtLeast(1))
                .map { it.toDomain(currentUserId) }
        }
    }

    fun replaceMessagesForCircle(circleId: String, messages: List<CircleMessage>) {
        synchronized(lock) {
            val state = loadState()
            val otherCircles = state.messages.filterNot { it.circleId == circleId }
            val updatedForCircle = messages
                .sortedWith(compareBy<CircleMessage> { it.createdAtMillis }.thenBy { it.id })
                .takeLast(MAX_CACHED_MESSAGES_PER_CIRCLE)
                .map { it.toCached() }
            saveState(CachedCircleChatState(otherCircles + updatedForCircle))
        }
    }

    fun upsertMessage(message: CircleMessage) {
        synchronized(lock) {
            val state = loadState()
            val withoutExisting = state.messages.filterNot { it.id == message.id }
            val forCircle = (withoutExisting.filter { it.circleId == message.circleId } + message.toCached())
                .sortedWith(compareBy<CachedCircleMessage> { it.createdAtMillis }.thenBy { it.id })
                .takeLast(MAX_CACHED_MESSAGES_PER_CIRCLE)
            val otherCircles = withoutExisting.filterNot { it.circleId == message.circleId }
            saveState(CachedCircleChatState(otherCircles + forCircle))
        }
    }

    fun removeMessage(circleId: String, messageId: String) {
        synchronized(lock) {
            val state = loadState()
            val filtered = state.messages.filterNot { it.id == messageId && (circleId.isBlank() || it.circleId == circleId) }
            if (filtered.size != state.messages.size) {
                saveState(CachedCircleChatState(filtered))
            }
        }
    }

    private fun CachedCircleMessage.toDomain(currentUserId: String): CircleMessage = CircleMessage(
        id = id,
        circleId = circleId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        body = body,
        plantId = plantId,
        plantName = plantName,
        createdAtMillis = createdAtMillis,
        isMine = senderUserId == currentUserId,
    )

    private fun CircleMessage.toCached(): CachedCircleMessage = CachedCircleMessage(
        id = id,
        circleId = circleId,
        senderUserId = senderUserId,
        senderDisplayName = senderDisplayName,
        body = body,
        plantId = plantId,
        plantName = plantName,
        createdAtMillis = createdAtMillis,
    )

    private fun loadState(): CachedCircleChatState {
        val sp = prefs ?: return CachedCircleChatState()
        cachedState?.let { return it }
        val raw = sp.getString(KEY_STATE, null)
        val decoded = if (raw.isNullOrBlank()) {
            CachedCircleChatState()
        } else {
            try {
                json.decodeFromString<CachedCircleChatState>(raw)
            } catch (_: Exception) {
                CachedCircleChatState()
            }
        }
        cachedState = decoded
        return decoded
    }

    private fun saveState(state: CachedCircleChatState) {
        val sp = prefs ?: return
        cachedState = state
        sp.edit().putString(KEY_STATE, json.encodeToString(state)).apply()
    }
}
