package com.egerony.app.data.notification

import com.egerony.app.core.util.appExceptionHandler
import com.egerony.app.data.local.OfflineCache
import com.egerony.app.core.util.timeAgoSo
import com.egerony.app.data.model.AppNotification
import com.egerony.app.data.model.NotificationKind
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
private data class NotificationDto(
    val id: Long,
    val kind: String,
    val sender: String = "System",
    val title: String,
    val body: String,
    @SerialName("match_id") val matchId: String? = null,
    @SerialName("tournament_id") val tournamentId: String? = null,
    val ref: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("read_at") val readAt: String? = null,
    val archived: Boolean = false
)

private fun NotificationDto.toUi() = AppNotification(
    id = id.toString(),
    kind = NotificationKind.fromDb(kind),
    sender = sender,
    title = title,
    body = body,
    timeAgo = timeAgoSo(createdAt),
    isRead = readAt != null,
    isArchived = archived,
    matchId = matchId,
    tournamentId = tournamentId,
    ref = ref
)

/**
 * Single source of truth for Alerts, backed by the `notifications` table (RLS: own rows only).
 * start() after sign-in loads the list and keeps it live via Realtime; stop() on sign-out.
 * Read / archive / delete update the screen at once and are saved to the server; a failed save
 * reloads the true list.
 */
class NotificationsStore(
    private val clientProvider: () -> SupabaseClient,
    private val uidProvider: () -> String?,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)
    private var job: Job? = null

    private val _items = MutableStateFlow<List<AppNotification>>(emptyList())
    val items: StateFlow<List<AppNotification>> = _items.asStateFlow()

    /** False until the first load finishes (so a just-opened message is not shown as "missing"). */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Shown briefly when a change could not be saved (for example: no internet). */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() {
        _message.value = null
    }

    fun get(id: String): AppNotification? = _items.value.firstOrNull { it.id == id }

    // ---- several at once (selection mode) ----

    private fun numericIds(ids: Set<String>): List<Long> = ids.mapNotNull { it.toLongOrNull() }

    fun markReadMany(ids: Set<String>) {
        val real = numericIds(ids)
        if (real.isEmpty()) return
        _items.update { list -> list.map { if (it.id in ids) it.copy(isRead = true) else it } }
        save {
            client.from("notifications").update({ set("read_at", Instant.now().toString()) }) {
                filter {
                    filter("id", FilterOperator.IN, "(${real.joinToString(",")})")
                    filter("read_at", FilterOperator.IS, "null")
                }
            }
        }
    }

    fun setArchivedMany(ids: Set<String>, archived: Boolean) {
        val real = numericIds(ids)
        if (real.isEmpty()) return
        _items.update { list -> list.map { if (it.id in ids) it.copy(isArchived = archived) else it } }
        save {
            client.from("notifications").update({ set("archived", archived) }) {
                filter { filter("id", FilterOperator.IN, "(${real.joinToString(",")})") }
            }
        }
    }

    fun deleteMany(ids: Set<String>) {
        val real = numericIds(ids)
        if (real.isEmpty()) return
        _items.update { list -> list.filterNot { it.id in ids } }
        save {
            client.from("notifications").delete {
                filter { filter("id", FilterOperator.IN, "(${real.joinToString(",")})") }
            }
        }
    }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { listenForever() }
    }

    fun stop() {
        job?.cancel()
        job = null
        _items.value = emptyList()
        _loaded.value = false
        _error.value = null
    }

    fun refresh() {
        scope.launch { load() }
    }

    fun markRead(id: String) {
        if (get(id)?.isRead != false) return
        local(id) { it.copy(isRead = true) }
        save {
            client.from("notifications").update({ set("read_at", Instant.now().toString()) }) {
                filter { eq("id", id.toLong()) }
            }
        }
    }

    fun markAllRead() {
        if (_items.value.none { !it.isRead }) return
        _items.update { list -> list.map { it.copy(isRead = true) } }
        save {
            client.from("notifications").update({ set("read_at", Instant.now().toString()) }) {
                filter { filter("read_at", FilterOperator.IS, "null") }
            }
        }
    }

    fun setArchived(id: String, archived: Boolean) {
        local(id) { it.copy(isArchived = archived) }
        save {
            client.from("notifications").update({ set("archived", archived) }) {
                filter { eq("id", id.toLong()) }
            }
        }
    }

    fun delete(id: String) {
        _items.update { list -> list.filterNot { it.id == id } }
        save {
            client.from("notifications").delete { filter { eq("id", id.toLong()) } }
        }
    }

    private fun local(id: String, block: (AppNotification) -> AppNotification) {
        _items.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    private fun save(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                load() // put the screen back in line with the server
                _message.value = "Isbeddelka lama kaydin. Hubi internet-ka oo isku day mar kale."
            }
        }
    }

    private suspend fun load() {
        try {
            val rows = cache.read<List<NotificationDto>>("notifications") {
                client.from("notifications")
                    .select {
                        order("created_at", Order.DESCENDING)
                        limit(200)
                    }
                    .decodeList<NotificationDto>()
            }
            _items.value = rows.map { it.toUi() }
            _error.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _error.value = "Fariimaha lama soo qaadi karin. Hubi internet-ka."
        } finally {
            _loaded.value = true
        }
    }

    /** Load, then follow server changes. If the connection drops, wait and reconnect. */
    private suspend fun listenForever() {
        val uid = client.auth.currentUserOrNull()?.id ?: uidProvider()
        if (uid == null) {
            load()
            return
        }
        while (scope.isActive) {
            val channel = client.realtime.channel("alerts-$uid")
            try {
                val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "notifications"
                    filter("user_id", FilterOperator.EQ, uid)
                }
                channel.subscribe(blockUntilSubscribed = true)
                load() // after subscribing, so nothing is missed in between
                changes.collect { load() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!_loaded.value) load()
                delay(5_000)
            } finally {
                withContext(NonCancellable) {
                    try {
                        client.realtime.removeChannel(channel)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
