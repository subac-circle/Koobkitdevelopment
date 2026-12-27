package com.egerony.app.data.model

import androidx.compose.runtime.Immutable
import java.time.Instant

@Immutable
data class ChatMessage(
    val id: Long,
    val senderId: String,
    val kind: String,
    val body: String?,
    val mediaPath: String?,
    val createdAt: Instant?,
    /** Voice note length in seconds. */
    val secs: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val replyTo: Long? = null
)

@Immutable
data class ChatMember(
    val userId: String,
    val name: String,
    val username: String,
    val lastReadAt: Instant?,
    val avatarUrl: String? = null,
    /** owner | admin | member (groups). */
    val role: String = "member"
)

/** One row of Menu > Chat (from the chat_list RPC): a private chat or a team chat. */
@Immutable
data class ChatListItem(
    val convId: String,
    /** "dm" or "team". */
    val kind: String,
    val title: String,
    val avatarUrl: String?,
    val teamId: String?,
    val lastBody: String?,
    val lastKind: String?,
    val lastAt: Instant?,
    val unread: Int
)

/** A person found by username in "Chat cusub". */
@Immutable
data class ChatUser(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?
)
