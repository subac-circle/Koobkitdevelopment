package com.egerony.app.data.livekit

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Z6a: "LiveKit-kaaga". The secret goes to the Edge Function once and is never readable again. */
data class LivekitStatus(val configured: Boolean, val url: String?)

/** One project of Koobkit's pool (owner only). usedPct = the larger of minutes / limit and GB / limit. */
data class PoolItem(
    val id: String, val label: String, val host: String, val active: Boolean,
    val minutes: Int, val gb: Double, val limitMinutes: Int, val limitGb: Int, val usedPct: Int,
    val players: Int = 0, val referees: Int = 0, val viewers: Int = 0
)

/** What the dashboard shows for one project: name, estimated monthly use, and who is in LIVE sessions now. */
data class LkDashboard(
    val name: String, val host: String, val active: Boolean,
    val minutes: Int, val limitMinutes: Int, val gb: Double, val limitGb: Int,
    val players: Int, val referees: Int, val viewers: Int
)

/** One security / usage warning of "Amniga Koobkit" (Menu > LiveKit-kaaga > top-right icon). */
data class LkWarning(
    val id: Long, val kind: String, val title: String, val body: String,
    val claimId: String?, val claimStatus: String?, val requester: String?, val requesterEmail: String?,
    val createdAt: String, val isRead: Boolean
)

@Serializable
private data class WarningDto(
    val id: Long = 0,
    val kind: String = "",
    val title: String = "",
    val body: String = "",
    @SerialName("claim_id") val claimId: String? = null,
    @SerialName("claim_status") val claimStatus: String? = null,
    @SerialName("requester_username") val requesterUsername: String? = null,
    @SerialName("requester_email") val requesterEmail: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("is_read") val isRead: Boolean = false
)

@Serializable
private data class DashDto(
    val name: String = "",
    val url: String = "",
    val minutes: Int = 0,
    val gb: Double = 0.0,
    @SerialName("limit_minutes") val limitMinutes: Int = 5000,
    @SerialName("limit_gb") val limitGb: Int = 50,
    val players: Int = 0, val referees: Int = 0, val viewers: Int = 0
)

@Serializable
private data class StatusDto(val configured: Boolean = false, val url: String? = null)

@Serializable
private data class PoolDto(
    val id: String,
    val label: String = "",
    val url: String = "",
    val active: Boolean = true,
    val minutes: Int = 0,
    val gb: Double = 0.0,
    @SerialName("limit_minutes") val limitMinutes: Int = 5000,
    @SerialName("limit_gb") val limitGb: Int = 50,
    @SerialName("used_pct") val usedPct: Int = 0,
    val players: Int = 0, val referees: Int = 0, val viewers: Int = 0
)

@Serializable
private data class SaveResultDto(val ok: Boolean = false, val error: String? = null)

class LivekitRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun status(): LivekitStatus {
        val row = client.postgrest.rpc("my_livekit_status").decodeList<StatusDto>().firstOrNull()
        return LivekitStatus(row?.configured ?: false, row?.url)
    }

    /** My own project's dashboard; null when I saved none. */
    suspend fun dashboard(): LkDashboard? =
        client.postgrest.rpc("my_livekit_dashboard").decodeList<DashDto>().firstOrNull()?.let {
            LkDashboard(it.name, it.url.removePrefix("wss://").trimEnd('/'), true, it.minutes, it.limitMinutes,
                it.gb, it.limitGb, it.players, it.referees, it.viewers)
        }

    /** True for the owner (he manages Koobkit's pool of LiveKit projects). */
    suspend fun isOwner(): Boolean =
        try { client.postgrest.rpc("is_owner").decodeAs<Boolean>() } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    suspend fun pool(): List<PoolItem> =
        client.postgrest.rpc("admin_pool_status").decodeList<PoolDto>().map {
            PoolItem(it.id, it.label, it.url.removePrefix("wss://").trimEnd('/'), it.active,
                it.minutes, it.gb, it.limitMinutes, it.limitGb, it.usedPct, it.players, it.referees, it.viewers)
        }

    suspend fun addToPool(label: String, url: String, key: String, secret: String) = save(url, key, secret, pool = label)

    suspend fun removeFromPool(id: String) {
        client.postgrest.rpc("admin_remove_pool_livekit", buildJsonObject { put("p_id", id) })
    }

    suspend fun setPoolActive(id: String, active: Boolean) {
        client.postgrest.rpc("admin_set_pool_active", buildJsonObject { put("p_id", id); put("p_active", active) })
    }

    /** Tests the credentials against LiveKit, then saves them (encrypted). Throws an Exception with a Somali message.
     *  [pool] != null: the owner adds the project to Koobkit's pool under that label. */
    suspend fun save(url: String, key: String, secret: String, pool: String? = null, name: String = "") {
        val response = client.functions.invoke(
            function = "livekit-credentials",
            body = buildJsonObject {
                put("url", url)
                put("key", key)
                put("secret", secret)
                if (pool != null) {
                    put("mode", "pool")
                    put("label", pool)
                } else if (name.isNotBlank()) {
                    put("label", name)
                }
            }
        )
        val result = json.decodeFromString<SaveResultDto>(response.bodyAsText())
        if (!result.ok) {
            throw IllegalStateException(
                when (result.error) {
                    "url" -> "URL-ku waa inuu bilaabmaa wss:// (tusaale: wss://magaca-project.livekit.cloud)."
                    "key" -> "API Key ama Secret waa khalad (ku dhaji si sax ah)."
                    "rejected" -> "LiveKit wuu diiday furayaasha: Key ama Secret ma sax aha."
                    "unreachable" -> "LiveKit lama gaari karo: hubi URL-ka iyo internetka."
                    "auth" -> "Fadlan dib u gal akoonkaaga."
                    "duplicate" -> "LiveKit-kan hore ayuu ugu jiray pool-ka."
                    "forbidden" -> "Kaliya Owner-ka ayaa pool-ka wax ku dari kara."
                    "in_use" -> "LiveKit-kan horay ayaa loogu diiwaan geliyay akoon kale, sidaa darteed lama isticmaali karo. " +
                        "Samee LiveKit project cusub oo adiga kuu gaar ah. Mulkiilaha waa la ogaysiiyay."
                    "blocked" -> "Akoonkaaga waa laga xannibay isticmaalka LiveKit."
                    "too_many" -> "Isku-day badan. Dib u isku day 24 saac kadib."
                    else -> "Lama kaydin karin. Isku day mar kale."
                }
            )
        }
    }

    suspend fun delete() {
        client.postgrest.rpc("delete_my_livekit")
    }

    // ------------------------------------------------------------------------------ security warnings

    suspend fun warnings(): List<LkWarning> =
        client.postgrest.rpc("my_livekit_warnings").decodeList<WarningDto>().map {
            LkWarning(it.id, it.kind, it.title, it.body, it.claimId, it.claimStatus, it.requesterUsername,
                it.requesterEmail, it.createdAt, it.isRead)
        }

    /** How many warnings I have not seen yet (the red number on the icon). 0 when it cannot be read. */
    suspend fun unreadWarnings(): Int =
        try { client.postgrest.rpc("my_livekit_warnings_unread").decodeAs<Int>() } catch (e: CancellationException) { throw e } catch (_: Exception) { 0 }

    suspend fun markWarningsRead() {
        client.postgrest.rpc("my_livekit_warnings_read")
    }

    /** Asks the database to look at my usage now (70 / 80 / 90 / 95 / 100 %) and create the warnings that are due. */
    suspend fun checkUsage() {
        try { client.postgrest.rpc("my_livekit_check") } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    /** The owner answers a request on his LiveKit: itIsMe = true moves the project to the other account, false reports it. */
    suspend fun resolveClaim(claimId: String, itIsMe: Boolean) {
        client.postgrest.rpc("livekit_claim_resolve", buildJsonObject {
            put("p_claim", claimId)
            put("p_it_is_me", itIsMe)
        })
    }
}
