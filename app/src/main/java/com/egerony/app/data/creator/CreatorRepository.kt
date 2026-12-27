package com.egerony.app.data.creator

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Z8: a creator's profile numbers. [tournaments] = how many public tournaments he made (the "Tartamo" count). */
data class CreatorProfile(
    val id: String,
    val name: String,
    val username: String?,
    val avatarUrl: String?,
    val followers: Int,
    val following: Int,
    val tournaments: Int,
    val iFollow: Boolean,
    val followsMe: Boolean,
    val friends: Int = 0
)

/** One row of a Following / Followers / Friends list. */
data class FollowPerson(
    val id: String, val name: String, val username: String?, val avatarUrl: String?,
    val iFollow: Boolean, val followsMe: Boolean
)

@Serializable
private data class PersonDto(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("i_follow") val iFollow: Boolean = false,
    @SerialName("follows_me") val followsMe: Boolean = false
)

@Serializable
private data class CreatorDto(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val followers: Int = 0,
    val following: Int = 0,
    val tournaments: Int = 0,
    @SerialName("i_follow") val iFollow: Boolean = false,
    @SerialName("follows_me") val followsMe: Boolean = false,
    val friends: Int = 0
)

class CreatorRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun profile(userId: String): CreatorProfile {
        val d = client.postgrest.rpc("creator_profile", buildJsonObject { put("p_user", userId) })
            .decodeList<CreatorDto>().firstOrNull() ?: error("User not found")
        return CreatorProfile(
            id = d.id,
            name = d.displayName?.takeIf { it.isNotBlank() } ?: d.username ?: "Koobkit",
            username = d.username,
            avatarUrl = d.avatarUrl,
            followers = d.followers, following = d.following, tournaments = d.tournaments,
            iFollow = d.iFollow, followsMe = d.followsMe, friends = d.friends
        )
    }

    /** kind: "followers" | "following" | "friends". */
    suspend fun list(userId: String, kind: String): List<FollowPerson> =
        client.postgrest.rpc("follow_list", buildJsonObject { put("p_user", userId); put("p_kind", kind) })
            .decodeList<PersonDto>().map {
                FollowPerson(it.id, it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.username ?: "Koobkit",
                    it.username, it.avatarUrl, it.iFollow, it.followsMe)
            }

    suspend fun follow(userId: String) {
        client.postgrest.rpc("follow_user", buildJsonObject { put("p_user", userId) })
    }

    suspend fun unfollow(userId: String) {
        client.postgrest.rpc("unfollow_user", buildJsonObject { put("p_user", userId) })
    }
}
