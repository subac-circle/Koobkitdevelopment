package com.egerony.app.data.follow

import com.egerony.app.core.util.appExceptionHandler
import com.egerony.app.data.local.OfflineCache
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A team or league the user follows. [type] is "team" or "league"; [refId] is the source's id. */
data class Follow(val type: String, val refId: String, val name: String, val logo: String?)

@Serializable
private data class FollowRow(
    @SerialName("follow_type") val followType: String,
    @SerialName("ref_id") val refId: String,
    val name: String,
    val logo: String? = null
)

@Serializable
private data class FollowInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("follow_type") val followType: String,
    @SerialName("ref_id") val refId: String,
    val name: String,
    val logo: String? = null
)

/**
 * Teams / leagues the user follows (table `football_follows`, RLS: own rows only).
 * Football alerts (start, goals, full time) are sent only for what is followed here.
 * Changes show at once and are saved; a failed save puts the screen back in line with the server.
 */
class FollowsStore(
    private val clientProvider: () -> SupabaseClient,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    private val _items = MutableStateFlow<List<Follow>>(emptyList())
    val items: StateFlow<List<Follow>> = _items.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun isFollowing(type: String, refId: String): Boolean =
        _items.value.any { it.type == type && it.refId == refId }

    fun stop() {
        _items.value = emptyList()
        _error.value = null
    }

    fun refresh() {
        scope.launch { load() }
    }

    fun toggle(type: String, refId: String, name: String, logo: String?) {
        if (isFollowing(type, refId)) remove(type, refId) else add(Follow(type, refId, name.take(80), logo?.take(300)))
    }

    fun remove(type: String, refId: String) {
        _items.update { list -> list.filterNot { it.type == type && it.refId == refId } }
        _error.value = null
        save {
            client.from("football_follows").delete {
                filter {
                    eq("follow_type", type)
                    eq("ref_id", refId)
                }
            }
        }
    }

    private fun add(f: Follow) {
        _items.update { listOf(f) + it }
        _error.value = null
        save {
            val uid = client.auth.currentUserOrNull()?.id ?: throw IllegalStateException("Not signed in")
            client.from("football_follows").insert(FollowInsert(uid, f.type, f.refId, f.name, f.logo))
        }
    }

    private fun save(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val limit = e.message?.contains("follow limit", ignoreCase = true) == true
                load()
                _error.value = if (limit) "Waxaad gaartay xadka 60 koox/league."
                else "Lama kaydin karin. Hubi internet-ka."
            }
        }
    }

    private suspend fun load() {
        try {
            val rows = cache.read<List<FollowRow>>("football_follows") {
                client.from("football_follows")
                    .select { order("created_at", Order.DESCENDING) }
                    .decodeList<FollowRow>()
            }
            _items.value = rows.map { Follow(it.followType, it.refId, it.name, it.logo) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // keep what is shown; the next refresh will try again
        }
    }
}
