package com.egerony.app.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.feature.tournaments.TournamentsViewModel

/** All tournaments (the Owner also sees drafts). Tap one to manage it. */
@Composable
fun AdminTournamentsScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TournamentsViewModel =
        viewModel(key = "admin_tournaments", factory = TournamentsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh(null) }

    val data = state.data
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Maaree tartamada", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = { viewModel.refresh(null) }) }
            } else if (data.isEmpty()) {
                item { EmptyHint("Weli tartan ma jiro. Samee mid Profile > Create tournament.") }
            } else {
                items(data, key = { t -> t.id }) { t ->
                    TournamentRow(t, onClick = { onOpen(t.id) })
                }
            }
        }
    }
}
