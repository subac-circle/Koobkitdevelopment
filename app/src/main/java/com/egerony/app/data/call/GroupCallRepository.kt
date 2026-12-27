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

/** The open call of a group, as the chat screen shows it ("Wicitaan socda - 3 qof - Ku biir"). */
class GroupCallInfo(
    val id: String,
    val kind: String,
    val startedByName: String,
    val participants: Int,
    /** I am in this call right now. */
    val joined: Boolean
)

@Serializable
private data class GroupCallInfoDto(
    val id: String,
    val kind: String = "voice",
    @SerialName("started_by_name") val startedByName: String = "",
    val participants: Int = 0,
    val joined: Boolean = false
)

@Serializable
private data class GroupTokenDto(val url: String, val token: String)

/** The group_call_* database functions (migration 0043) and the group-call-token Edge Function. */
class GroupCallRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    private fun arg(id: String) = buildJsonObject { put("p_call", id) }

    /** Starts the call of this group, or returns the one that is already open. */
    suspend fun start(convId: String): String =
        client.postgrest.rpc("group_call_start", buildJsonObject {
            put("p_conv", convId)
            put("p_kind", "voice")
        }).decodeAs<String>()

    suspend fun join(callId: String) {
        client.postgrest.rpc("group_call_join", arg(callId))
    }

    /** Every 20 s while I am in the call: "I am still here" (silent for 60 s = gone). */
    suspend fun heartbeat(callId: String) {
        client.postgrest.rpc("group_call_heartbeat", arg(callId))
    }

    suspend fun leave(callId: String) {
        client.postgrest.rpc("group_call_leave", arg(callId))
    }

    suspend fun active(convId: String): GroupCallInfo? =
        client.postgrest.rpc("group_call_active", buildJsonObject { put("p_conv", convId) })
            .decodeList<GroupCallInfoDto>().firstOrNull()?.let {
                GroupCallInfo(it.id, it.kind, it.startedByName, it.participants, it.joined)
            }

    suspend fun token(callId: String): CallToken {
        val response = client.functions.invoke(
            function = "group-call-token",
            body = buildJsonObject { put("callId", callId) }
        )
        val dto = json.decodeFromString<GroupTokenDto>(response.bodyAsText())
        return CallToken(dto.url, dto.token)
    }
}
