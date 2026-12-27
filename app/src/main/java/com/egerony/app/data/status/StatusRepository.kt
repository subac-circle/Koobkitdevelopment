package com.egerony.app.data.status

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID

/** One status (a text on a colour, or a photo with an optional caption) as the server returns it. */
class StatusItem(
    val id: String,
    val userId: String,
    val name: String,
    val avatarUrl: String?,
    /** "text" or "image" */
    val kind: String,
    val body: String?,
    /** "#RRGGBB" for text statuses */
    val bgColor: String?,
    val mediaPath: String?,
    val createdAt: String?,
    val seen: Boolean,
    /** How many people saw it (only filled for my own statuses). */
    val viewCount: Int,
    val isMine: Boolean,
    /** I muted this person's statuses. */
    val isMuted: Boolean = false,
    /** Needed to open the private chat when I reply to a status. */
    val username: String? = null
)

/** One person who saw my status. */
class StatusViewer(val userId: String, val name: String, val avatarUrl: String?, val viewedAt: String?)

/** All the live statuses of one person, oldest first. */
class StatusPerson(
    val userId: String,
    val name: String,
    val avatarUrl: String?,
    val isMine: Boolean,
    val items: List<StatusItem>
) {
    val allSeen: Boolean get() = items.all { it.seen }
    val isMuted: Boolean get() = items.firstOrNull()?.isMuted == true
    val latestAt: String? get() = items.lastOrNull()?.createdAt
}

@Serializable
private data class StatusDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val kind: String = "text",
    val body: String? = null,
    @SerialName("bg_color") val bgColor: String? = null,
    @SerialName("media_path") val mediaPath: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val seen: Boolean = false,
    @SerialName("view_count") val viewCount: Int = 0,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("is_muted") val isMuted: Boolean = false
)

@Serializable
private data class StatusViewerDto(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("viewed_at") val viewedAt: String? = null
)

/**
 * Chat > Status (24 hours). Everything goes through the database functions status_post / status_feed /
 * status_mark_seen / status_delete (migration 0045); photos live in the private bucket `status-media`.
 */
class StatusRepository(
    private val clientProvider: () -> SupabaseClient,
    private val cacheDir: File,
    private val userId: () -> String?
) {
    private val client: SupabaseClient get() = clientProvider()

    /** My statuses and my contacts' statuses that are still alive, grouped by person per [group]. */
    suspend fun feed(): List<StatusItem> =
        client.postgrest.rpc("status_feed")
            .decodeList<StatusDto>()
            .map { d ->
                StatusItem(
                    d.id, d.userId, d.displayName.ifBlank { "Player" }, d.avatarUrl, d.kind, d.body, d.bgColor,
                    d.mediaPath, d.createdAt, d.seen, d.viewCount, d.isMine, d.isMuted, d.username
                )
            }

    suspend fun postText(body: String, bgColor: String): String =
        client.postgrest.rpc("status_post", buildJsonObject {
            put("p_kind", "text")
            put("p_body", body)
            put("p_bg", bgColor)
            put("p_media_path", JsonNull)
            put("p_meta", JsonNull)
        }).data.trim().trim('"')

    /** Uploads an already shrunk JPEG to my folder and posts it. */
    suspend fun postImage(bytes: ByteArray, width: Int, height: Int, caption: String): String {
        val me = userId() ?: error("Fadlan mar kale gal.")
        val path = "$me/${UUID.randomUUID()}.jpg"
        client.storage.from("status-media").upload(path, bytes)
        return client.postgrest.rpc("status_post", buildJsonObject {
            put("p_kind", "image")
            put("p_body", caption)
            put("p_bg", JsonNull)
            put("p_media_path", path)
            put("p_meta", buildJsonObject {
                put("w", width)
                put("h", height)
            })
        }).data.trim().trim('"')
    }

    suspend fun markSeen(statusId: String) {
        client.postgrest.rpc("status_mark_seen", buildJsonObject { put("p_status", statusId) })
    }

    /** Who saw one of MY statuses (newest first). */
    suspend fun viewers(statusId: String): List<StatusViewer> =
        client.postgrest.rpc("status_viewers", buildJsonObject { put("p_status", statusId) })
            .decodeList<StatusViewerDto>()
            .map { StatusViewer(it.userId, it.displayName.ifBlank { "Player" }, it.avatarUrl, it.viewedAt) }

    suspend fun setMuted(userId: String, muted: Boolean) {
        client.postgrest.rpc("status_set_muted", buildJsonObject {
            put("p_user", userId)
            put("p_muted", muted)
        })
    }

    suspend fun delete(statusId: String) {
        client.postgrest.rpc("status_delete", buildJsonObject { put("p_status", statusId) })
    }

    /** The photo of a status; downloaded once, then read from the phone. */
    suspend fun mediaFile(path: String): File = withContext(Dispatchers.IO) {
        val dir = File(cacheDir, "status_media").apply { mkdirs() }
        val target = File(dir, path.replace('/', '_'))
        if (!target.exists() || target.length() == 0L) {
            val bytes = client.storage.from("status-media").downloadAuthenticated(path)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }
        target
    }

    companion object {
        /** Groups the feed per person: muted people last, then unseen first, then the newest. My own statuses are returned too. */
        fun group(items: List<StatusItem>): List<StatusPerson> =
            items.groupBy { it.userId }
                .map { (uid, list) ->
                    val first = list.first()
                    StatusPerson(uid, first.name, first.avatarUrl, first.isMine, list.sortedBy { it.createdAt.orEmpty() })
                }
                .sortedWith(
                    compareBy<StatusPerson> { it.isMuted }.thenBy { it.allSeen }.thenByDescending { it.latestAt.orEmpty() }
                )
    }
}
