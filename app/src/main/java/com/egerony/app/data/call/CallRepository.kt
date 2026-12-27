package com.egerony.app.data.call

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.OffsetDateTime

/** One call as the server sees it (names of both people included). [ageSecs] = how long ago it started, by the SERVER clock. */
class CallInfo(
    val id: String,
    val kind: String,
    val status: String,
    val callerId: String,
    val calleeId: String,
    val callerName: String,
    val callerAvatar: String?,
    val calleeName: String,
    val calleeAvatar: String?,
    val delivered: Boolean,
    val ageSecs: Int
)

class CallToken(val url: String, val token: String)

/** One line of the "Calls" tab: a finished call with the other person. */
class CallLogEntry(
    val id: String,
    val conversationId: String,
    val video: Boolean,
    /** ended | declined | missed | cancelled */
    val status: String,
    val outgoing: Boolean,
    val peerName: String,
    val peerAvatar: String?,
    val createdAt: java.time.Instant?,
    val secs: Int
)

@Serializable
private data class CallLogDto(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    val kind: String,
    val status: String,
    val outgoing: Boolean = false,
    @SerialName("peer_name") val peerName: String = "",
    @SerialName("peer_avatar") val peerAvatar: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val secs: Int = 0
)

@Serializable
private data class CallInfoDto(
    val id: String,
    val kind: String,
    val status: String,
    @SerialName("caller_id") val callerId: String,
    @SerialName("callee_id") val calleeId: String,
    @SerialName("caller_name") val callerName: String = "",
    @SerialName("caller_avatar") val callerAvatar: String? = null,
    @SerialName("callee_name") val calleeName: String = "",
    @SerialName("callee_avatar") val calleeAvatar: String? = null,
    val delivered: Boolean = false,
    @SerialName("created_at") val createdAt: String,
    @SerialName("server_now") val serverNow: String
)

@Serializable
private data class CallTokenDto(val url: String, val token: String)

/** Talks to the call_* database functions (migration 0038) and the call-token Edge Function. */
class CallRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    private fun arg(id: String) = buildJsonObject { put("p_call", id) }

    /** Starts a call to the other person of this private chat. Returns the call id. */
    suspend fun start(convId: String, kind: String): String =
        client.postgrest.rpc("call_start", buildJsonObject {
            put("p_conv", convId)
            put("p_kind", kind)
        }).decodeAs<String>()

    /** This phone got the ring: the caller's screen changes from "Calling" to "Ringing". */
    suspend fun delivered(id: String) {
        client.postgrest.rpc("call_delivered", arg(id))
    }

    suspend fun answer(id: String) {
        client.postgrest.rpc("call_answer", arg(id))
    }

    suspend fun decline(id: String) {
        client.postgrest.rpc("call_decline", arg(id))
    }

    /** Caller: hang up while ringing ([missed] false) or nobody answered for 60 s ([missed] true). */
    suspend fun cancel(id: String, missed: Boolean) {
        client.postgrest.rpc("call_cancel", buildJsonObject {
            put("p_call", id)
            put("p_missed", missed)
        })
    }

    suspend fun end(id: String) {
        client.postgrest.rpc("call_end", arg(id))
    }

    suspend fun info(id: String): CallInfo? =
        client.postgrest.rpc("call_info", arg(id)).decodeList<CallInfoDto>().firstOrNull()?.let { d ->
            val age = try {
                Duration.between(OffsetDateTime.parse(d.createdAt), OffsetDateTime.parse(d.serverNow)).seconds.toInt()
            } catch (_: Exception) {
                0
            }
            CallInfo(
                d.id, d.kind, d.status, d.callerId, d.calleeId,
                d.callerName, d.callerAvatar, d.calleeName, d.calleeAvatar, d.delivered, age.coerceAtLeast(0)
            )
        }

    /** My finished calls, newest first (migration 0039). */
    suspend fun callLog(limit: Int = 50): List<CallLogEntry> =
        client.postgrest.rpc("call_log", buildJsonObject { put("p_limit", limit) })
            .decodeList<CallLogDto>()
            .map { d ->
                CallLogEntry(
                    d.id, d.conversationId, d.kind == "video", d.status, d.outgoing, d.peerName, d.peerAvatar,
                    try {
                        d.createdAt?.let { OffsetDateTime.parse(it).toInstant() }
                    } catch (_: Exception) {
                        null
                    },
                    d.secs
                )
            }

    /** The call that is ringing for me right now, or null. */
    suspend fun pending(): String? {
        val raw = client.postgrest.rpc("call_pending").data.trim()
        return if (raw.isEmpty() || raw == "null") null else raw.trim('"')
    }

    suspend fun token(callId: String): CallToken {
        val response = client.functions.invoke(
            function = "call-token",
            body = buildJsonObject { put("callId", callId) }
        )
        val dto = json.decodeFromString<CallTokenDto>(response.bodyAsText())
        return CallToken(dto.url, dto.token)
    }
}

/** Short Somali text for a failed call request. */
fun callErrorText(e: Throwable): String {
    val m = e.message.orEmpty()
    return when {
        "user busy" in m -> "Wuu mashquulsan yahay"
        "user unavailable" in m -> "Qofkan lama wici karo"
        "too many calls" in m -> "Wicitaan badan, sug daqiiqad"
        "not authenticated" in m -> "Dib u gal akoonkaaga"
        else -> "Wicitaanka ma bilaaban"
    }
}
