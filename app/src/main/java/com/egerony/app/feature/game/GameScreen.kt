package com.egerony.app.feature.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.data.model.Game
import com.egerony.app.feature.accounts.GameAccountsViewModel
import com.egerony.app.feature.tournaments.TournamentsViewModel

@Composable
fun GameScreen(
    game: Game,
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onOpenMyTeams: () -> Unit,
    onOpenAccount: (Game) -> Unit,
    modifier: Modifier = Modifier
) {
    val tournamentsVm: TournamentsViewModel =
        viewModel(key = "game_tournaments_${game.id}", factory = TournamentsViewModel.Factory)
    val accountsVm: GameAccountsViewModel =
        viewModel(key = "game_accounts", factory = GameAccountsViewModel.Factory)
    val tournaments by tournamentsVm.state.collectAsStateWithLifecycle()
    val accounts by accountsVm.state.collectAsStateWithLifecycle()

    LaunchedEffect(game) {
        tournamentsVm.refresh(game)
        if (game.needsAccount) accountsVm.refresh()
    }

    val account = accounts.data?.firstOrNull { it.game == game }
    val data = tournaments.data

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = game.title, onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (game == Game.SPORT) {
                item {
                    EgCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenMyTeams) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("\uD83D\uDEE1\uFE0F", fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Kooxdayda",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    "Diiwaan geli koox, ciyaartoy, kabtan iyo tababare",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EgTextMuted
                                )
                            }
                            Text("\u203A", fontSize = 22.sp, color = EgTextMuted)
                        }
                    }
                }
            } else {
                item {
                    EgCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenAccount(game) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AvatarImage(account?.photoUrl, account?.name ?: game.title, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (account != null) {
                                        "${game.title} account: ${account.name}"
                                    } else {
                                        "Samee ${game.title} account"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    text = if (account != null) {
                                        "Taabo si aad wax uga beddesho"
                                    } else {
                                        "Waxaad u baahan tahay si aad ugu biirto tartamada"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EgTextMuted
                                )
                            }
                            Text("\u203A", fontSize = 22.sp, color = EgTextMuted)
                        }
                    }
                }
            }

            item { SectionTitle("Tartamada") }
            if (data == null) {
                item {
                    LoadingOrError(
                        tournaments.loading,
                        tournaments.error,
                        onRetry = { tournamentsVm.refresh(game) }
                    )
                }
            } else {
                if (tournaments.error != null) item { FormMessage(tournaments.error, null) }
                if (data.isEmpty()) {
                    item { EmptyHint("Tartan lama helin hadda.") }
                } else {
                    items(data, key = { t -> t.id }) { t ->
                        TournamentRow(t, onClick = { onOpenTournament(t.id) })
                    }
                }
            }
        }
    }
}
