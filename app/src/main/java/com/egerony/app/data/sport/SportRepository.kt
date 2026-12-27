package com.egerony.app.data.sport

import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.model.PlayerInput
import com.egerony.app.data.model.SportPlayer
import com.egerony.app.data.model.SportTeam
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class PlayerDto(
    val id: String = "",
    val username: String? = null,
    @SerialName("pos_x") val posX: Float? = null,
    @SerialName("pos_y") val posY: Float? = null,
    @SerialName("full_name") val fullName: String,
    @SerialName("player_position") val position: String,
    @SerialName("is_captain") val isCaptain: Boolean = false,
    @SerialName("sort_order") val sortOrder: Int = 0
)

@Serializable
private data class TeamRef(@SerialName("team_id") val teamId: String)

private const val TEAM_COLUMNS =
    "id,owner_id,name,coach_name,coach_phone,formation," +
        "sport_players(id,full_name,player_position,is_captain,sort_order,pos_x,pos_y,username)"

@Serializable
private data class TeamDto(
    val id: String,
    @SerialName("owner_id") val ownerId: String = "",
    val name: String,
    @SerialName("coach_name") val coachName: String,
    @SerialName("coach_phone") val coachPhone: String,
    val formation: String = "4-4-2",
    @SerialName("sport_players") val players: List<PlayerDto> = emptyList()
) {
    fun toDomain() = SportTeam(
        id = id,
        name = name,
        coachName = coachName,
        coachPhone = coachPhone,
        formation = formation,
        ownerId = ownerId,
        players = players.sortedWith(compareBy({ it.sortOrder }, { it.fullName }))
            .map { SportPlayer(it.id, it.fullName, it.position, it.isCaptain, it.posX, it.posY, it.username) }
    )
}

class SportRepository(
    private val clientProvider: () -> SupabaseClient,
    private val uidProvider: () -> String?,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun myTeams(): List<SportTeam> {
        val uid = uidProvider() ?: error("Not authenticated")
        return cache.read<List<TeamDto>>("my_teams") {
            client.from("sport_teams")
                .select(Columns.raw(TEAM_COLUMNS)) {
                    filter { eq("owner_id", uid) }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<TeamDto>()
        }.map { it.toDomain() }
    }

    /** Teams where the coach linked my account (by username). Read-only for me. */
    suspend fun memberTeams(): List<SportTeam> {
        val uid = uidProvider() ?: error("Not authenticated")
        return cache.read<List<TeamDto>>("member_teams") {
            val ids = client.from("sport_players")
                .select(Columns.list("team_id")) { filter { eq("user_id", uid) } }
                .decodeList<TeamRef>()
                .map { it.teamId }
                .distinct()
            if (ids.isEmpty()) {
                emptyList()
            } else {
                client.from("sport_teams")
                    .select(Columns.raw(TEAM_COLUMNS)) {
                        filter {
                            isIn("id", ids)
                            neq("owner_id", uid)
                        }
                        order("created_at", Order.DESCENDING)
                    }
                    .decodeList<TeamDto>()
            }
        }.map { it.toDomain() }
    }

    suspend fun teamById(id: String): SportTeam? =
        myTeams().firstOrNull { it.id == id } ?: memberTeams().firstOrNull { it.id == id }

    fun currentUserId(): String? = uidProvider()

    suspend fun addMember(teamId: String, fullName: String, position: String, username: String?) {
        client.postgrest.rpc(
            "add_team_member",
            buildJsonObject {
                put("p_team", teamId)
                put("p_full_name", fullName)
                put("p_position", position)
                put("p_username", username?.takeIf { it.isNotBlank() })
            }
        )
    }

    suspend fun updatePlayer(playerId: String, fullName: String, position: String, username: String?) {
        client.postgrest.rpc(
            "set_team_player",
            buildJsonObject {
                put("p_player", playerId)
                put("p_full_name", fullName)
                put("p_position", position)
                put("p_username", username?.takeIf { it.isNotBlank() })
            }
        )
    }

    suspend fun removePlayer(playerId: String) {
        client.postgrest.rpc("remove_team_player", buildJsonObject { put("p_player", playerId) })
    }

    suspend fun setCaptain(playerId: String) {
        client.postgrest.rpc("set_team_captain", buildJsonObject { put("p_player", playerId) })
    }

    suspend fun renameTeam(teamId: String, name: String) {
        client.postgrest.rpc(
            "rename_team",
            buildJsonObject {
                put("p_team", teamId)
                put("p_name", name)
            }
        )
    }

    suspend fun registerTeam(
        name: String,
        coachName: String,
        coachPhone: String,
        players: List<PlayerInput>
    ) {
        client.postgrest.rpc(
            "register_sport_team",
            buildJsonObject {
                put("p_name", name)
                put("p_coach_name", coachName)
                put("p_coach_phone", coachPhone)
                put(
                    "p_players",
                    buildJsonArray {
                        players.forEach { p ->
                            add(
                                buildJsonObject {
                                    put("full_name", p.fullName)
                                    put("player_position", p.position)
                                    put("is_captain", p.isCaptain)
                                    put("username", p.username.takeIf { it.isNotBlank() })
                                }
                            )
                        }
                    }
                )
            }
        )
    }

    /** Coach only (enforced in the database). A player with null x/y goes to the bench. */
    suspend fun saveLineup(teamId: String, formation: String, placements: List<Triple<String, Float?, Float?>>) {
        client.postgrest.rpc(
            "save_team_lineup",
            buildJsonObject {
                put("p_team", teamId)
                put("p_formation", formation)
                put(
                    "p_players",
                    buildJsonArray {
                        placements.forEach { (id, x, y) ->
                            add(
                                buildJsonObject {
                                    put("id", id)
                                    put("x", x)
                                    put("y", y)
                                }
                            )
                        }
                    }
                )
            }
        )
    }

    suspend fun deleteTeam(teamId: String) {
        client.from("sport_teams").delete { filter { eq("id", teamId) } }
    }
}
