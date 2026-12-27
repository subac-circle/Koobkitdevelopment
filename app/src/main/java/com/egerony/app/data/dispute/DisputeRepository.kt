package com.egerony.app.data.dispute

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A match that needs the players to check in (or that can be claimed as a no-show). */
@Serializable
data class CheckinItem(
    @SerialName("match_id") val matchId: String,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String = "",
    @SerialName("is_duel") val isDuel: Boolean = false,
    @SerialName("opponent_id") val opponentId: String? = null,
    @SerialName("opponent_name") val opponentName: String? = null,
    @SerialName("opponent_photo") val opponentPhoto: String? = null,
    val status: String = "",
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    val deadline: String? = null,
    @SerialName("i_checked_in") val iCheckedIn: Boolean = false,
    @SerialName("opp_checked_in") val oppCheckedIn: Boolean = false,
    @SerialName("can_claim") val canClaim: Boolean = false,
    val disputed: Boolean = false
)

@Serializable
data class DisputePlayer(val id: String = "", val name: String = "")

@Serializable
data class DisputeCard(
    val id: String,
    @SerialName("match_id") val matchId: String,
    val reason: String = "",
    val details: String? = null,
    val status: String = "open",
    val decision: String? = null,
    val note: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("reporter_id") val reporterId: String? = null,
    @SerialName("reporter_name") val reporterName: String? = null,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String = "",
    @SerialName("is_duel") val isDuel: Boolean = false,
    @SerialName("evidence_count") val evidenceCount: Int = 0,
    val players: List<DisputePlayer> = emptyList()
)

@Serializable
data class DisputeReport(
    @SerialName("user_id") val userId: String = "",
    val name: String = "",
    val my: Int = 0,
    val opp: Int = 0
)

@Serializable
data class DisputeCheckin(@SerialName("user_id") val userId: String = "", val name: String = "", val at: String = "")

@Serializable
data class DisputeImage(val bucket: String = "", val path: String = "", @SerialName("user_id") val userId: String = "", val name: String = "")

@Serializable
data class DisputeDetail(
    val id: String,
    @SerialName("match_id") val matchId: String,
    val reason: String = "",
    val details: String? = null,
    val status: String = "open",
    val decision: String? = null,
    val note: String? = null,
    @SerialName("reporter_name") val reporterName: String? = null,
    @SerialName("tournament_name") val tournamentName: String = "",
    @SerialName("is_duel") val isDuel: Boolean = false,
    val players: List<DisputePlayer> = emptyList(),
    @SerialName("can_review") val canReview: Boolean = false,
    @SerialName("match_status") val matchStatus: String = "",
    val reports: List<DisputeReport> = emptyList(),
    val checkins: List<DisputeCheckin> = emptyList(),
    val shots: List<DisputeImage> = emptyList(),
    val evidence: List<DisputeImage> = emptyList()
)

val DISPUTE_REASONS = listOf(
    "wrong_result" to "Natiijo khalad ah",
    "cheating" to "Khiyaamo / cheating",
    "disconnect" to "Xiriirka ayaa go'ay",
    "fake_evidence" to "Caddayn been ah",
    "referee_problem" to "Dhibaato garsoore",
    "no_show" to "Opponent-ku ma iman"
)

fun disputeReasonLabel(r: String) = DISPUTE_REASONS.firstOrNull { it.first == r }?.second ?: r

fun disputeStatusLabel(status: String, decision: String?): String = when {
    status == "open" -> "Furan"
    decision == "dismiss" -> "La diiday"
    decision == "winner" -> "Guule la dejiyay"
    decision == "replay" -> "Dib u ciyaar"
    decision == "warn" -> "Digniin"
    else -> "La xaliyay"
}

class DisputeRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun myCheckins(): List<CheckinItem> =
        client.postgrest.rpc("my_checkins").decodeList<CheckinItem>()

    suspend fun checkin(matchId: String) {
        client.postgrest.rpc("match_checkin", buildJsonObject { put("p_match", matchId) })
    }

    /** "won" (a duel: the forfeit win is final) or "dispute" (a tournament: a reviewer decides). */
    suspend fun claimNoShow(matchId: String): String =
        client.postgrest.rpc("match_claim_noshow", buildJsonObject { put("p_match", matchId) }).decodeAs<String>()

    suspend fun open(matchId: String, reason: String, details: String?): String =
        client.postgrest.rpc("dispute_open", buildJsonObject {
            put("p_match", matchId)
            put("p_reason", reason)
            if (!details.isNullOrBlank()) put("p_details", details.trim())
        }).decodeAs<String>()

    suspend fun addEvidence(disputeId: String, jpeg: ByteArray) {
        val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
        val path = "$disputeId/${uid}_${System.currentTimeMillis()}.jpg"
        client.storage.from("evidence").upload(path, jpeg)
        client.postgrest.rpc("dispute_evidence_add", buildJsonObject {
            put("p_dispute", disputeId)
            put("p_path", path)
        })
    }

    suspend fun mine(): List<DisputeCard> = client.postgrest.rpc("dispute_mine").decodeAs<List<DisputeCard>>()
    suspend fun queue(): List<DisputeCard> = client.postgrest.rpc("dispute_queue").decodeAs<List<DisputeCard>>()

    suspend fun detail(id: String): DisputeDetail =
        client.postgrest.rpc("dispute_detail", buildJsonObject { put("p_id", id) }).decodeAs<DisputeDetail>()

    suspend fun resolve(id: String, decision: String, userId: String?, note: String?) {
        client.postgrest.rpc("dispute_resolve", buildJsonObject {
            put("p_id", id)
            put("p_decision", decision)
            if (userId != null) put("p_user", userId)
            if (!note.isNullOrBlank()) put("p_note", note.trim())
        })
    }

    fun imageUrl(img: DisputeImage): String = client.storage.from(img.bucket).publicUrl(img.path)
}
