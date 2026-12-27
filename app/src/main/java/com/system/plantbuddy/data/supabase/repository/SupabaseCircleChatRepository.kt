package com.system.plantbuddy.data.supabase.repository

import com.system.plantbuddy.data.local.LocalCircleChatCache
import com.system.plantbuddy.data.model.CircleChatRealtimeEvent
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.repository.CircleChatRepository
import com.system.plantbuddy.data.repository.SessionExpiredException
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.data.supabase.dto.CircleMemberDto
import com.system.plantbuddy.data.supabase.dto.CircleMessageDto
import com.system.plantbuddy.domain.validator.CircleChatValidator
import com.system.plantbuddy.domain.validator.GardenCircleValidator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/**
 * Supabase-backed repository for Shared Garden Circle group chat messages,
 * combining PostgREST history/mutations with live WebSocket updates via Supabase Realtime.
 * Gracefully falls back to [LocalCircleChatCache] if `20261223_circle_group_chat.sql`
 * has not yet been applied.
 */
class SupabaseCircleChatRepository(
    private val client: SupabaseClient = SupabaseClientProvider.client,
) : CircleChatRepository {

    private suspend fun requireUserId(): String {
        client.auth.awaitInitialization()
        return client.auth.currentUserOrNull()?.id ?: throw SessionExpiredException()
    }

    override suspend fun getMessages(circleId: String, limit: Int): List<CircleMessage> =
        withContext(Dispatchers.IO) {
            if (!GardenCircleValidator.isValidCircleId(circleId)) return@withContext emptyList()
            val userId = requireUserId()
            val clampedLimit = limit.coerceIn(1, MAX_FETCH_LIMIT)
            try {
                val remote = client.from(TABLE_MESSAGES)
                    .select {
                        filter {
                            eq("circle_id", circleId)
                        }
                        order(column = "created_at_millis", order = Order.DESCENDING)
                        limit(count = clampedLimit.toLong())
                    }
                    .decodeList<CircleMessageDto>()
                    .map { dto -> dto.toDomain(currentUserId = userId) }
                    .sortedWith(compareBy<CircleMessage> { it.createdAtMillis }.thenBy { it.id })
                LocalCircleChatCache.replaceMessagesForCircle(circleId, remote)
                remote
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isChatSchemaMissing(e)) {
                    LocalCircleChatCache.getMessages(circleId, userId, clampedLimit)
                } else {
                    throw e
                }
            }
        }

    override suspend fun sendMessage(
        circleId: String,
        body: String,
        plantId: String?,
        plantName: String,
        nowMillis: Long,
    ): CircleMessage = withContext(Dispatchers.IO) {
        val userId = requireUserId()
        val displayName = resolveMemberDisplayName(circleId, userId)
        val sanitizedPlantId = plantId?.trim()?.takeIf { isValidUuid(it) }
        val sanitizedPlantName = CircleChatValidator.sanitizePlantName(plantName)
        val dto = CircleMessageDto(
            id = UUID.randomUUID().toString(),
            circleId = circleId,
            senderUserId = userId,
            senderDisplayName = displayName,
            body = body,
            plantId = sanitizedPlantId,
            plantName = sanitizedPlantName,
            createdAtMillis = nowMillis,
        )

        try {
            client.from(TABLE_MESSAGES).insert(dto)
            val created = dto.toDomain(currentUserId = userId)
            LocalCircleChatCache.upsertMessage(created)
            created
        } catch (e: CancellationException) {
            throw e
        } catch (e: SessionExpiredException) {
            throw e
        } catch (e: Exception) {
            if (isChatSchemaMissing(e)) {
                val localMessage = dto.copy(plantId = plantId?.trim()?.takeIf { it.isNotBlank() })
                    .toDomain(currentUserId = userId)
                LocalCircleChatCache.upsertMessage(localMessage)
                localMessage
            } else {
                throw e
            }
        }
    }

    override suspend fun deleteMessage(circleId: String, messageId: String) {
        withContext(Dispatchers.IO) {
            if (messageId.isBlank()) return@withContext
            val userId = requireUserId()
            try {
                client.from(TABLE_MESSAGES).delete {
                    filter {
                        eq("id", messageId)
                        eq("sender_user_id", userId)
                    }
                }
                LocalCircleChatCache.removeMessage(circleId, messageId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpiredException) {
                throw e
            } catch (e: Exception) {
                if (isChatSchemaMissing(e)) {
                    LocalCircleChatCache.removeMessage(circleId, messageId)
                } else {
                    throw e
                }
            }
        }
    }

    override fun observeCircleMessages(circleId: String): Flow<CircleChatRealtimeEvent> = channelFlow {
        if (!GardenCircleValidator.isValidCircleId(circleId)) return@channelFlow
        val userId = try {
            requireUserId()
        } catch (_: Exception) {
            return@channelFlow
        }

        val channel = client.channel("circle-chat-$circleId-${UUID.randomUUID()}")
        val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = TABLE_MESSAGES
        }

        val collectJob = launch {
            changes.collect { action ->
                when (action) {
                    is PostgresAction.Insert -> {
                        val dto = runCatching { action.decodeRecord<CircleMessageDto>() }.getOrNull()
                        if (dto != null && dto.circleId == circleId) {
                            val domain = dto.toDomain(currentUserId = userId)
                            LocalCircleChatCache.upsertMessage(domain)
                            trySend(CircleChatRealtimeEvent.MessageInserted(domain))
                        }
                    }
                    is PostgresAction.Delete -> {
                        val deletedId = action.oldRecord["id"]?.jsonPrimitive?.contentOrNull
                        if (!deletedId.isNullOrBlank()) {
                            LocalCircleChatCache.removeMessage(circleId, deletedId)
                            trySend(CircleChatRealtimeEvent.MessageDeleted(deletedId))
                        }
                    }
                    else -> Unit
                }
            }
        }

        try {
            channel.subscribe()
            collectJob.join()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Gracefully degrade to pull-on-resume if Realtime socket is unavailable or table isn't published yet.
        } finally {
            collectJob.cancel()
            withContext(NonCancellable) {
                runCatching { channel.unsubscribe() }
                runCatching { client.realtime.removeChannel(channel) }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun resolveMemberDisplayName(circleId: String, userId: String): String {
        val memberName = runCatching {
            client.from(TABLE_MEMBERS)
                .select {
                    filter {
                        eq("circle_id", circleId)
                        eq("user_id", userId)
                    }
                }
                .decodeSingleOrNull<CircleMemberDto>()
                ?.displayName
        }.getOrNull()

        if (!memberName.isNullOrBlank()) {
            return GardenCircleValidator.sanitizeDisplayName(memberName)
        }

        val user = client.auth.currentUserOrNull()
        val metaName = (user?.userMetadata?.get("full_name") ?: user?.userMetadata?.get("name"))
            ?.toString()
            ?.trim('"')
            ?.takeIf { it.isNotBlank() }
        return if (metaName != null) {
            GardenCircleValidator.sanitizeDisplayName(metaName)
        } else {
            GardenCircleValidator.deriveDisplayNameFromEmail(user?.email)
        }
    }

    companion object {
        private const val TABLE_MESSAGES = "garden_circle_messages"
        private const val TABLE_MEMBERS = "garden_circle_members"
        private const val MAX_FETCH_LIMIT = 200

        private fun isValidUuid(value: String): Boolean =
            runCatching { UUID.fromString(value) }.isSuccess

        private fun isChatSchemaMissing(error: Exception): Boolean {
            val message = error.message?.lowercase().orEmpty()
            return SupabasePlantRepository.isSchemaMismatchError(error) ||
                message.contains("garden_circle_messages") && (
                    message.contains("42p01") ||
                        message.contains("pgrst205") ||
                        message.contains("does not exist") ||
                        message.contains("could not find the table")
                    )
        }
    }
}
