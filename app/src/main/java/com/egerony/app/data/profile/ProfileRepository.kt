package com.egerony.app.data.profile

import com.egerony.app.data.local.OfflineCache
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class AppRole {
    USER, REFEREE, OWNER;

    companion object {
        fun from(value: String?): AppRole = when (value?.lowercase()) {
            "owner" -> OWNER
            "referee" -> REFEREE
            else -> USER
        }
    }
}

data class Profile(
    val id: String,
    val email: String?,
    val displayName: String,
    val phone: String?,
    val avatarUrl: String?,
    val role: AppRole,
    val username: String = "",
    /** KoobKit ID: 10 digits starting with 890 (owner = 8901111111). Empty only before the server answered. */
    val koobId: String = ""
)

/** One result of [findAccount]: exact = the account you typed (ID or username), otherwise a suggestion. */
data class AccountHit(
    val exact: Boolean,
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val koobId: String
)

@Serializable
data class MyLocale(val country: String? = null, val language: String? = null)

@Serializable
data class UserActivity(val online: Int = 0, val today: Int = 0, val inactive: Int = 0, val total: Int = 0)

@Serializable
data class ActivityUser(
    val id: String, val name: String = "", val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null
)

@Serializable
private data class AccountHitDto(
    val kind: String = "",
    @SerialName("user_id") val userId: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("koob_id") val koobId: String = ""
)

/** Looks a person up by KoobKit ID or @username. 0..1 exact hit, else up to 5 nearest suggestions. */
suspend fun SupabaseClient.findAccount(query: String): List<AccountHit> =
    postgrest.rpc("find_account", buildJsonObject { put("p_query", query.trim()) })
        .decodeList<AccountHitDto>()
        .map {
            AccountHit(
                exact = it.kind == "exact",
                userId = it.userId,
                username = it.username,
                displayName = it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.username,
                avatarUrl = it.avatarUrl,
                koobId = it.koobId
            )
        }

@Serializable
private data class ProfileDto(
    val id: String,
    val email: String? = null,
    @SerialName("display_name") val displayName: String = "",
    val phone: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val role: String = "user",
    val username: String = "",
    @SerialName("koob_id") val koobId: String = ""
) {
    fun toDomain() = Profile(id, email, displayName, phone, avatarUrl, AppRole.from(role), username, koobId)
}

class ProfileRepository(
    private val clientProvider: () -> SupabaseClient,
    private val uidProvider: () -> String?,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()


    suspend fun findAccount(query: String): List<AccountHit> = client.findAccount(query)

    /** Saves my country (ISO-2) and app language (so / en / ar) on the profile. */
    suspend fun setMyLocale(country: String?, language: String?) {
        client.postgrest.rpc("set_my_locale", buildJsonObject {
            put("p_country", country)
            put("p_language", language)
        })
    }

    suspend fun myLocale(): MyLocale = client.postgrest.rpc("my_locale").decodeAs<MyLocale>()

    /** "I am in the app now" (the server ignores it if sent less than 40 s after the last one). */
    suspend fun heartbeat() { client.postgrest.rpc("app_heartbeat") }

    /** Owner only: how many users are in the app now / inactive / seen today / total. */
    suspend fun userActivity(): UserActivity = client.postgrest.rpc("admin_user_activity").decodeAs<UserActivity>()

    /** Owner only: kind = "online" or "inactive". */
    suspend fun userActivityList(kind: String): List<ActivityUser> =
        client.postgrest.rpc("admin_user_activity_list", buildJsonObject { put("p_kind", kind) }).decodeAs<List<ActivityUser>>()

    /** Deletes MY account and data on the server (RPC delete_my_account). The caller signs out afterwards. */
    suspend fun deleteMyAccount() {
        client.postgrest.rpc("delete_my_account", buildJsonObject { put("p_confirm", "DELETE") })
    }

    suspend fun getMyProfile(): Profile {
        val uid = uidProvider() ?: error("Not authenticated")
        return cache.read<ProfileDto>("profile") {
            client.from("profiles")
                .select(Columns.list("id", "email", "display_name", "phone", "avatar_url", "role", "username", "koob_id")) {
                    filter { eq("id", uid) }
                }
                .decodeSingle<ProfileDto>()
        }.toDomain()
    }

    /** Only display_name and phone are writable (column-level grants in SQL). */
    suspend fun updateMyProfile(displayName: String, phone: String?) {
        val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
        client.from("profiles").update({
            set("display_name", displayName)
            set("phone", phone)
        }) {
            filter { eq("id", uid) }
        }
    }

    /** Server enforces format, uniqueness and the 7-day cooldown (set_username RPC). */
    suspend fun setUsername(username: String) {
        client.postgrest.rpc("set_username", buildJsonObject { put("p_username", username) })
    }

    suspend fun updateAvatar(url: String) {
        val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
        client.from("profiles").update({ set("avatar_url", url) }) {
            filter { eq("id", uid) }
        }
    }
}
