package com.egerony.app.data.account

import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.media.MediaRepository
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.GameAccount
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class AccountDto(
    val game: String,
    @SerialName("in_game_name") val name: String,
    val phone: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null
)

class GameAccountRepository(
    private val clientProvider: () -> SupabaseClient,
    private val media: MediaRepository,
    private val uidProvider: () -> String?,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun myAccounts(): List<GameAccount> {
        val uid = uidProvider() ?: error("Not authenticated")
        return cache.read<List<AccountDto>>("game_accounts") {
            client.from("game_accounts")
                .select(Columns.list("game", "in_game_name", "phone", "photo_url")) {
                    filter { eq("user_id", uid) }
                }
                .decodeList<AccountDto>()
        }
            .mapNotNull { dto ->
                Game.fromId(dto.game)?.let { GameAccount(it, dto.name, dto.phone, dto.photoUrl) }
            }
    }

    /** Creates or updates the account. A null [photoJpeg] keeps the existing photo. */
    suspend fun save(game: Game, name: String, phone: String?, photoJpeg: ByteArray?) {
        val photoUrl = photoJpeg?.let { media.upload("game_${game.id}.jpg", it) }
        client.postgrest.rpc(
            "save_game_account",
            buildJsonObject {
                put("p_game", game.id)
                put("p_name", name)
                if (phone != null) put("p_phone", phone)
                if (photoUrl != null) put("p_photo_url", photoUrl)
            }
        )
    }
}
