package com.egerony.app.data.plans

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** My plan now + what I used this month (RPC my_plan). null limit = unlimited. */
@Serializable
data class MyPlan(
    val plan: String = "free",
    val name: String = "Free",
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_tournaments_month") val maxTournamentsMonth: Int? = null,
    @SerialName("max_players") val maxPlayers: Int? = null,
    @SerialName("max_viewers") val maxViewers: Int? = null,
    @SerialName("used_tournaments") val usedTournaments: Int = 0,
    @SerialName("has_own_livekit") val hasOwnLivekit: Boolean = false,
    @SerialName("is_owner") val isOwner: Boolean = false
) {
    /** Owner and people with their own LiveKit project have no limits (the server enforces the same rule). */
    val unlimited: Boolean get() = isOwner || hasOwnLivekit
}

@Serializable
data class PlanRow(
    val id: String,
    val name: String,
    @SerialName("price_cents") val priceCents: Int,
    @SerialName("max_tournaments_month") val maxTournamentsMonth: Int? = null,
    @SerialName("max_players") val maxPlayers: Int? = null,
    @SerialName("max_viewers") val maxViewers: Int? = null,
    val sort: Int = 0
)

@Serializable
data class PaymentInfo(
    val instructions: String = "",
    @SerialName("featured_day_cents") val featuredDayCents: Int = 100
)

/** One of MY payment orders (table payment_orders, row level security = mine). */
@Serializable
data class PaymentOrder(
    val id: String,
    val kind: String,
    val plan: String? = null,
    val months: Int? = null,
    @SerialName("tournament_id") val tournamentId: String? = null,
    val days: Int? = null,
    @SerialName("amount_cents") val amountCents: Int = 0,
    val method: String = "",
    val reference: String = "",
    val status: String = "pending",
    val note: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

/** An order as the OWNER sees it (RPC owner_orders): with the person's name and the tournament name. */
@Serializable
data class OwnerOrder(
    val id: String,
    val kind: String,
    val plan: String? = null,
    val months: Int? = null,
    @SerialName("tournament_name") val tournamentName: String? = null,
    val days: Int? = null,
    @SerialName("amount_cents") val amountCents: Int = 0,
    val method: String = "",
    val reference: String = "",
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String? = null,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null
)

/** "$5", "$12", "$0.50". */
fun usd(cents: Int): String = if (cents % 100 == 0) "$" + (cents / 100) else "$" + String.format(java.util.Locale.US, "%.2f", cents / 100.0)

/** Payments are MANUAL: the person sends the money (EVC Plus / Zaad / Sahal), writes the reference, the owner approves. */
class PlansRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun myPlan(): MyPlan = client.postgrest.rpc("my_plan").decodeAs<MyPlan>()

    suspend fun plans(): List<PlanRow> =
        client.from("plans").select { order("sort", Order.ASCENDING) }.decodeList<PlanRow>()

    suspend fun paymentInfo(): PaymentInfo = client.postgrest.rpc("payment_info").decodeAs<PaymentInfo>()

    suspend fun myOrders(): List<PaymentOrder> {
        val uid = client.auth.currentUserOrNull()?.id ?: return emptyList()
        return client.from("payment_orders").select {
            filter { eq("user_id", uid) }
            order("created_at", Order.DESCENDING)
            limit(30)
        }.decodeList<PaymentOrder>()
    }

    suspend fun requestPlan(plan: String, months: Int, method: String, reference: String) {
        client.postgrest.rpc(
            "request_plan_order",
            buildJsonObject {
                put("p_plan", plan)
                put("p_months", months)
                put("p_method", method)
                put("p_reference", reference.trim())
            }
        )
    }

    suspend fun requestFeatured(tournamentId: String, days: Int, method: String, reference: String) {
        client.postgrest.rpc(
            "request_featured_order",
            buildJsonObject {
                put("p_tournament", tournamentId)
                put("p_days", days)
                put("p_method", method)
                put("p_reference", reference.trim())
            }
        )
    }

    // ---------------- OWNER ----------------
    suspend fun ownerOrders(status: String?): List<OwnerOrder> =
        client.postgrest.rpc("owner_orders", buildJsonObject { put("p_status", status) }).decodeList<OwnerOrder>()

    suspend fun decide(orderId: String, approve: Boolean, note: String?) {
        client.postgrest.rpc(
            "owner_decide_order",
            buildJsonObject {
                put("p_order", orderId)
                put("p_approve", approve)
                put("p_note", note?.takeIf { it.isNotBlank() })
            }
        )
    }

    suspend fun setPaymentInfo(instructions: String, featuredDayCents: Int) {
        client.postgrest.rpc(
            "owner_set_payment_info",
            buildJsonObject {
                put("p_instructions", instructions)
                put("p_featured_day_cents", featuredDayCents)
            }
        )
    }
}
