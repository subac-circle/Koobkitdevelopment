package com.egerony.app.core.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Generic async state. Old data is kept while refreshing so lists do not flicker. */
data class Loadable<T>(
    val loading: Boolean = false,
    val data: T? = null,
    val error: String? = null
)

fun <T> CoroutineScope.loadInto(
    state: MutableStateFlow<Loadable<T>>,
    block: suspend () -> T
): Job = launch {
    state.update { it.copy(loading = true, error = null) }
    try {
        val result = block()
        state.value = Loadable(loading = false, data = result, error = null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        state.update { it.copy(loading = false, error = e.toUserMessage()) }
    }
}
