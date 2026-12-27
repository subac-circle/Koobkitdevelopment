package com.egerony.app.data.chat

import com.egerony.app.data.profile.findAccount
import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.model.ChatListItem
import com.egerony.app.data.model.ChatMember
import com.egerony.app.data.model.ChatMessage
import com.egerony.app.data.model.ChatUser
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.OffsetDateTime

@Serializable
private data class ConvDto(val id: String, val title: String? = null)

@Serializable
private data class ConvInfoDto(
    val id: String,
    val kind: String = "dm",
    val title: String? = null,
    @SerialName("send_mode") val sendMode: String = "all"
)

/** What kind of conversation this is ("dm" | "group" | "team") and its name. */
class ConvInfo(val kind: String, val title: String, val sendMode: String = "all") {
    /** A group where only owner / admins can send messages. */
    val adminsOnly: Boolean get() = sendMode == "admins"
}

@Serializable
private data class MsgDto(
    val id: Long,
    @SerialName("sender_id") val senderId: String,
    val kind: String = "text",
    val body: String? = null,
    @SerialName("media_path") val mediaPath: String? = null,
    @SerialName("media_meta") val mediaMeta: JsonObject? = null,
    @SerialName("reply_to") val replyTo: Long? = null,
    @SerialName("created_at") val createdAt: String
)

@Serializable
private data class ChatListDto(
    @SerialName("conv_id") val convId: String,
    val kind: String = "dm",
    val title: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("team_id") val teamId: String? = null,
    @SerialName("last_body") val lastBody: String? = null,
    @SerialName("last_kind") val lastKind: String? = null,
    @SerialName("last_at") val lastAt: String? = null,
    val unread: Int = 0
)

/** A pinned message of a chat (migration 0063; at most 5 per chat). */
@Serializable
data class ChatPin(
    @SerialName("message_id") val messageId: Long,
    val kind: String = "text",
    val body: String? = null,
    @SerialName("sender_id") val senderId: String = ""
)

/** A first message from someone who is not a friend (migration 0062). */
@Serializable
data class RequestMessage(
    val body: String? = null,
    val kind: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class MessageRequest(
    @SerialName("conv_id") val convId: String,
    @SerialName("sender_id") val senderId: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("first_body") val firstBody: String? = null,
    @SerialName("first_kind") val firstKind: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
    val status: String = "pending"
)

@Serializable
private data class ChatUserDto(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
private data class MsgInsert(
    @SerialName("conversation_id") val conversationId: String,
    val body: String,
    @SerialName("reply_to") val replyTo: Long? = null
)

@Serializable
private data class MediaInsert(
    @SerialName("conversation_id") val conversationId: String,
    val kind: String,
    @SerialName("media_path") val mediaPath: String,
    @SerialName("media_meta") val mediaMeta: JsonObject
)

@Serializable
private data class MemberDto(
    @SerialName("user_id") val userId: String,
    @SerialName("last_read_at") val lastReadAt: String,
    val role: String = "member"
)

@Serializable
private data class ProfileLite(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
private data class BlockedRef(@SerialName("blocked_id") val blockedId: String)

@Serializable
private data class MembersBundle(val members: List<MemberDto>, val profiles: List<ProfileLite>)

private fun parseInstant(iso: String?): Instant? = try {
    if (iso.isNullOrBlank()) null else OffsetDateTime.parse(iso).toInstant()
} catch (e: Exception) {
    null
}

private fun ChatListDto.toItem() = ChatListItem(
    convId = convId,
    kind = kind,
    title = title?.takeIf { it.isNotBlank() } ?: "Chat",
    avatarUrl = avatarUrl,
    teamId = teamId,
    lastBody = lastBody,
    lastKind = lastKind,
    lastAt = parseInstant(lastAt),
    unread = unread
)

private fun toMembers(bundle: MembersBundle): List<ChatMember> {
    val byId = bundle.profiles.associateBy { it.id }
    return bundle.members.map { m ->
        val p = byId[m.userId]
        ChatMember(
            userId = m.userId,
            name = p?.displayName?.takeIf { it.isNotBlank() } ?: p?.username ?: "?",
            username = p?.username.orEmpty(),
            lastReadAt = parseInstant(m.lastReadAt),
            avatarUrl = p?.avatarUrl?.takeIf { it.isNotBlank() },
            role = m.role
        )
    }
}

private fun MsgDto.toDomain() = ChatMessage(
    id = id,
    senderId = senderId,
    kind = kind,
    body = body,
    mediaPath = mediaPath,
    createdAt = parseInstant(createdAt),
    secs = mediaMeta?.get("secs")?.jsonPrimitive?.intOrNull,
    width = mediaMeta?.get("w")?.jsonPrimitive?.intOrNull,
    height = mediaMeta?.get("h")?.jsonPrimitive?.intOrNull,
    replyTo = replyTo
)

/**
 * Team chat data. Row Level Security lets only members of a conversation read or write it;
 * the coach opens the chat once (RPC) and the roster keeps the members in sync (database trigger).
 */
class ChatRepository(
    private val clientProvider: () -> SupabaseClient,
    private val cache: OfflineCache,
    private val cacheDir: File
) {
    private val client: SupabaseClient get() = clientProvider()

    /** The id of the team's chat, or null when the coach has not created it yet. */
    suspend fun teamChatId(teamId: String): String? =
        cache.read<List<ConvDto>>("chat_conv:$teamId") {
            client.from("chat_conversations")
                .select(Columns.list("id", "title")) { filter { eq("team_id", teamId) } }
                .decodeList<ConvDto>()
        }.firstOrNull()?.id

    // ---- instant (saved) answers: used to paint a chat at once, the fresh data follows ----

    suspend fun cachedTeamChatId(teamId: String): String? = withContext(Dispatchers.IO) {
        cache.peek<List<ConvDto>>("chat_conv:$teamId")?.firstOrNull()?.id
    }

    suspend fun cachedLatest(convId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        cache.peek<List<MsgDto>>("chat_msgs:$convId").orEmpty().map { it.toDomain() }
    }

    suspend fun cachedMembers(convId: String): List<ChatMember> = withContext(Dispatchers.IO) {
        cache.peek<MembersBundle>("chat_members:$convId")?.let { toMembers(it) }.orEmpty()
    }

    suspend fun cachedChatList(): List<ChatListItem>? = withContext(Dispatchers.IO) {
        cache.peek<List<ChatListDto>>("chat_list")?.map { it.toItem() }
    }

    /** Coach only (enforced in the database). Safe to call again: returns the same chat. */
    suspend fun openTeamChat(teamId: String): String =
        client.postgrest.rpc("chat_open_team_chat", buildJsonObject { put("p_team", teamId) })
            .decodeAs<String>()

    // ---- private chats (migration 0033) ----

    /** My chats (private + team), newest first. Saved for offline reading. */
    suspend fun chatList(): List<ChatListItem> =
        cache.read<List<ChatListDto>>("chat_list") {
            client.postgrest.rpc("chat_list").decodeList<ChatListDto>()
        }.map { it.toItem() }

    /** Up to 10 people whose username starts with [query] (at least 2 letters; the database enforces it). */
    suspend fun findUsers(query: String): List<ChatUser> =
        client.postgrest.rpc("chat_find_users", buildJsonObject { put("p_query", query) })
            .decodeList<ChatUserDto>()
            .map {
                ChatUser(
                    userId = it.userId,
                    username = it.username,
                    displayName = it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.username,
                    avatarUrl = it.avatarUrl
                )
            }

    suspend fun findAccount(query: String): List<com.egerony.app.data.profile.AccountHit> =
        client.findAccount(query)

    /** Opens (or creates) the private chat with [username]; the same chat for both people. */
    suspend fun openDm(username: String): String =
        client.postgrest.rpc("chat_open_dm", buildJsonObject { put("p_username", username) })
            .decodeAs<String>()

    /** Newest 50 messages, newest first. Saved for offline reading. */
    suspend fun latest(convId: String): List<ChatMessage> =
        cache.read<List<MsgDto>>("chat_msgs:$convId") {
            client.from("chat_messages")
                .select {
                    filter { eq("conversation_id", convId) }
                    order("id", Order.DESCENDING)
                    limit(50)
                }
                .decodeList<MsgDto>()
        }.map { it.toDomain() }

    /** The 50 messages before [beforeId], newest first. */
    suspend fun older(convId: String, beforeId: Long): List<ChatMessage> =
        client.from("chat_messages")
            .select {
                filter {
                    eq("conversation_id", convId)
                    lt("id", beforeId)
                }
                order("id", Order.DESCENDING)
                limit(50)
            }
            .decodeList<MsgDto>()
            .map { it.toDomain() }

    suspend fun send(convId: String, text: String, replyTo: Long? = null): ChatMessage =
        client.from("chat_messages")
            .insert(MsgInsert(convId, text, replyTo)) { select() }
            .decodeSingle<MsgDto>()
            .toDomain()

    private suspend fun insertMedia(convId: String, kind: String, path: String, meta: JsonObject): ChatMessage =
        client.from("chat_messages")
            .insert(MediaInsert(convId, kind, path, meta)) { select() }
            .decodeSingle<MsgDto>()
            .toDomain()

    /** Uploads a voice note (.m4a) to the private chat-media bucket and posts it. */
    suspend fun sendVoice(convId: String, file: File, secs: Int): ChatMessage {
        val path = "$convId/${UUID.randomUUID()}.m4a"
        client.storage.from("chat-media").upload(path, file.readBytes())
        return insertMedia(convId, "voice", path, buildJsonObject { put("secs", secs) })
    }

    /** Uploads an already shrunk JPEG and posts it. */
    suspend fun sendImage(convId: String, bytes: ByteArray, width: Int, height: Int): ChatMessage {
        val path = "$convId/${UUID.randomUUID()}.jpg"
        client.storage.from("chat-media").upload(path, bytes)
        return insertMedia(convId, "image", path, buildJsonObject {
            put("w", width)
            put("h", height)
        })
    }

    /** The file for a media message; downloaded once, then read from the phone (also offline). */
    suspend fun mediaFile(path: String): File = withContext(Dispatchers.IO) {
        val dir = File(cacheDir, "chat_media").apply { mkdirs() }
        val target = File(dir, path.replace('/', '_'))
        if (!target.exists() || target.length() == 0L) {
            val bytes = client.storage.from("chat-media").downloadAuthenticated(path)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }
        target
    }

    /**
     * The members with their photos. The read receipts (last_read_at) are fetched every time; the
     * profiles (name, username, photo) are reused from the saved copy unless [refreshProfiles].
     */
    suspend fun members(convId: String, refreshProfiles: Boolean = false): List<ChatMember> {
        val key = "chat_members:$convId"
        val bundle = cache.read<MembersBundle>(key) {
            val members = client.from("chat_members")
                .select(Columns.list("user_id", "last_read_at", "role")) { filter { eq("conversation_id", convId) } }
                .decodeList<MemberDto>()
            val ids = members.map { it.userId }
            val have = cache.peek<MembersBundle>(key)?.profiles.orEmpty().associateBy { it.id }
            val missing = ids.filter { refreshProfiles || it !in have }
            val fetched = if (missing.isEmpty()) {
                emptyList()
            } else {
                client.from("public_profiles")
                    .select(Columns.list("id", "display_name", "username", "avatar_url")) { filter { isIn("id", missing) } }
                    .decodeList<ProfileLite>()
            }
            val fetchedIds = fetched.map { it.id }.toSet()
            val profiles = fetched + ids.filter { it !in fetchedIds }.mapNotNull { have[it] }
            MembersBundle(members, profiles)
        }
        return toMembers(bundle)
    }

    // ---- group chats (migration 0041) ----

    private fun ConvInfoDto.toInfo() = ConvInfo(kind, title.orEmpty(), sendMode)

    suspend fun convInfo(convId: String): ConvInfo? =
        cache.read<List<ConvInfoDto>>("chat_info:$convId") {
            client.from("chat_conversations")
                .select(Columns.list("id", "kind", "title", "send_mode")) { filter { eq("id", convId) } }
                .decodeList<ConvInfoDto>()
        }.firstOrNull()?.toInfo()

    suspend fun cachedConvInfo(convId: String): ConvInfo? = withContext(Dispatchers.IO) {
        cache.peek<List<ConvInfoDto>>("chat_info:$convId")?.firstOrNull()?.toInfo()
    }

    private fun ids(list: List<String>) = buildJsonArray { list.forEach { add(it) } }

    /** Creates the group (I am the owner) and returns its conversation id. */
    suspend fun createGroup(title: String, memberIds: List<String>, adminsOnly: Boolean = false): String =
        client.postgrest.rpc("chat_create_group", buildJsonObject {
            put("p_title", title)
            put("p_members", ids(memberIds))
            put("p_admins_only", adminsOnly)
        }).decodeAs<String>()

    /** The people I already chat with (my private chats): the list to pick group members from (migration 0042). */
    suspend fun contacts(): List<ChatUser> =
        client.postgrest.rpc("chat_contacts").decodeList<ChatUserDto>().map {
            ChatUser(
                userId = it.userId,
                username = it.username,
                displayName = it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.username,
                avatarUrl = it.avatarUrl
            )
        }

    /** Only the owner (creator) can make or remove admins. */
    suspend fun groupSetAdmin(convId: String, userId: String, admin: Boolean) {
        client.postgrest.rpc("chat_group_set_admin", buildJsonObject {
            put("p_conv", convId)
            put("p_user", userId)
            put("p_admin", admin)
        })
    }

    /** "all" = everyone can send, "admins" = only owner / admins. */
    suspend fun groupSetSendMode(convId: String, mode: String) {
        client.postgrest.rpc("chat_group_set_send_mode", buildJsonObject {
            put("p_conv", convId)
            put("p_mode", mode)
        })
    }

    suspend fun groupAdd(convId: String, memberIds: List<String>) {
        client.postgrest.rpc("chat_group_add", buildJsonObject {
            put("p_conv", convId)
            put("p_members", ids(memberIds))
        })
    }

    suspend fun groupRemove(convId: String, userId: String) {
        client.postgrest.rpc("chat_group_remove", buildJsonObject {
            put("p_conv", convId)
            put("p_user", userId)
        })
    }

    suspend fun groupRename(convId: String, title: String) {
        client.postgrest.rpc("chat_group_rename", buildJsonObject {
            put("p_conv", convId)
            put("p_title", title)
        })
    }

    suspend fun groupLeave(convId: String) {
        client.postgrest.rpc("chat_group_leave", buildJsonObject { put("p_conv", convId) })
    }

    // ---- safety: block, report, delete ----

    // ---- star / pin / saved contact (migration 0063) ----

    suspend fun starred(convId: String): Set<Long> =
        client.postgrest.rpc("chat_starred", buildJsonObject { put("p_conv", convId) }).decodeList<Long>().toSet()

    suspend fun star(messageId: Long, on: Boolean) {
        client.postgrest.rpc("chat_star", buildJsonObject { put("p_message", messageId); put("p_on", on) })
    }

    suspend fun pins(convId: String): List<ChatPin> =
        client.postgrest.rpc("chat_pins", buildJsonObject { put("p_conv", convId) }).decodeList<ChatPin>()

    suspend fun pin(messageId: Long) {
        client.postgrest.rpc("chat_pin", buildJsonObject { put("p_message", messageId) })
    }

    suspend fun unpin(messageId: Long) {
        client.postgrest.rpc("chat_unpin", buildJsonObject { put("p_message", messageId) })
    }

    /** Saves [first] [last] as MY name for the person with this username. */
    suspend fun saveContact(username: String, first: String, last: String) {
        client.postgrest.rpc("contact_save", buildJsonObject {
            put("p_username", username.trim().removePrefix("@"))
            put("p_first", first)
            put("p_last", last)
        })
    }

    // ---- message requests (migration 0062) ----

    suspend fun requests(): List<MessageRequest> =
        client.postgrest.rpc("chat_requests_list").decodeList<MessageRequest>()

    /** The first (max 5) messages of a request, oldest first. */
    suspend fun requestMessages(convId: String): List<RequestMessage> =
        client.postgrest.rpc("chat_request_messages", buildJsonObject { put("p_conv", convId) }).decodeList<RequestMessage>()

    suspend fun requestsCount(): Int =
        client.postgrest.rpc("chat_requests_count").decodeAs<Int>()

    suspend fun acceptRequest(convId: String) {
        client.postgrest.rpc("chat_request_accept", buildJsonObject { put("p_conv", convId) })
    }

    suspend fun ignoreRequest(convId: String) {
        client.postgrest.rpc("chat_request_ignore", buildJsonObject { put("p_conv", convId) })
    }

    suspend fun blockRequest(convId: String) {
        client.postgrest.rpc("chat_request_block", buildJsonObject { put("p_conv", convId) })
    }

    suspend fun block(userId: String) {
        client.postgrest.rpc("chat_block_user", buildJsonObject { put("p_user", userId) })
    }

    suspend fun unblock(userId: String) {
        client.postgrest.rpc("chat_unblock_user", buildJsonObject { put("p_user", userId) })
    }

    suspend fun report(messageId: Long, reason: String) {
        client.postgrest.rpc(
            "report_chat_message",
            buildJsonObject {
                put("p_message", messageId)
                put("p_reason", reason)
            }
        )
    }

    /** Delete for everyone: the sender (or the team chat owner). Everyone in the chat loses the message. */
    suspend fun deleteMessage(convId: String, messageId: Long) {
        client.postgrest.rpc("chat_delete_message", buildJsonObject { put("p_message", messageId) })
        dropFromSaved(convId, messageId)
    }

    /** Delete for me: only I stop seeing the message (migration 0034). */
    suspend fun hideMessage(convId: String, messageId: Long) {
        client.postgrest.rpc("chat_hide_message", buildJsonObject { put("p_message", messageId) })
        dropFromSaved(convId, messageId)
    }

    /** Keeps the offline copy in step, so a deleted message does not come back while offline. */
    private fun dropFromSaved(convId: String, messageId: Long) {
        val key = "chat_msgs:$convId"
        cache.peek<List<MsgDto>>(key)?.let { saved -> cache.write(key, saved.filterNot { it.id == messageId }) }
    }

    /** The people I blocked (only I can see this list). */
    suspend fun blocked(): List<ChatMember> {
        val ids = client.from("chat_blocks")
            .select(Columns.list("blocked_id"))
            .decodeList<BlockedRef>()
            .map { it.blockedId }
        if (ids.isEmpty()) return emptyList()
        return client.from("public_profiles")
            .select(Columns.list("id", "display_name", "username")) { filter { isIn("id", ids) } }
            .decodeList<ProfileLite>()
            .map { p ->
                ChatMember(
                    userId = p.id,
                    name = p.displayName?.takeIf { it.isNotBlank() } ?: p.username ?: "?",
                    username = p.username.orEmpty(),
                    lastReadAt = null
                )
            }
    }

    suspend fun markRead(convId: String) {
        client.postgrest.rpc("chat_mark_read", buildJsonObject { put("p_conv", convId) })
    }

    /**
     * Calls [onChange] once after subscribing and again on every new or changed message or read
     * receipt in this chat. Runs until cancelled; if the connection drops it waits and reconnects.
     */
    suspend fun listen(convId: String, onChange: suspend () -> Unit) {
        while (true) {
            val channel = client.realtime.channel("chat-$convId-${System.nanoTime()}")
            try {
                val msgs = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_messages"
                    filter("conversation_id", FilterOperator.EQ, convId)
                }
                val reads = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_members"
                    filter("conversation_id", FilterOperator.EQ, convId)
                }
                channel.subscribe(blockUntilSubscribed = true)
                onChange() // after subscribing, so nothing is missed in between
                merge(msgs, reads).collect { onChange() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                delay(5_000)
            } finally {
                withContext(NonCancellable) {
                    try {
                        client.realtime.removeChannel(channel)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
