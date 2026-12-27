package com.egerony.app.feature.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.nav.Routes
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.data.model.NotificationKind

/** The full message. Opening it marks it as read. */
@Composable
fun NotificationDetailScreen(
    id: String,
    onBack: () -> Unit,
    onOpenTarget: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotificationsViewModel = viewModel(factory = NotificationsViewModel.Factory)
) {
    val all by viewModel.items.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val n = all.firstOrNull { it.id == id }

    LaunchedEffect(id) { viewModel.markRead(id) }

    val action by viewModel.action.collectAsStateWithLifecycle()
    var confirmBlock by remember { mutableStateOf(false) }
    LaunchedEffect(id) { viewModel.clearAction() }
    LaunchedEffect(action.startedMatchId) {
        action.startedMatchId?.let { matchId ->
            viewModel.clearAction()
            onOpenTarget(Routes.liveMatch(matchId))
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Fariin", onBack = onBack)
        if (n == null) {
            EmptyHint(if (loaded) "Fariintan lama helin (waa la tirtiray)." else "Waa la soo rarayaa...")
            return@Column
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = n.kind.emoji, fontSize = 22.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = n.sender,
                        style = MaterialTheme.typography.titleMedium,
                        color = EgTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(text = n.timeAgo, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                }
                Spacer(Modifier.height(12.dp))
                Text(text = n.title, style = MaterialTheme.typography.titleLarge, color = EgTextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(text = n.body, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
            }
            // Actions for the main admin / referee
            if (n.kind == NotificationKind.JOIN_ADMIN && n.ref != null) {
                WideButton(
                    text = if (confirmBlock) "Hubi: xannib (Block)" else "Xannib (Block)",
                    onClick = {
                        if (confirmBlock) {
                            confirmBlock = false
                            viewModel.block(n.ref)
                        } else {
                            confirmBlock = true
                        }
                    },
                    loading = action.busy
                )
            }
            if (n.kind == NotificationKind.JOIN_REQUEST && n.ref != null) {
                if (n.ref.startsWith("done:")) {
                    Text("Codsigan horay ayaa looga jawaabay.", style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
                } else {
                    WideButton(text = "Aqbal", onClick = { viewModel.respond(n.ref, true) }, loading = action.busy)
                    WideOutlinedButton(
                        text = "Diid",
                        onClick = { viewModel.respond(n.ref, false) },
                        contentColor = EgLiveRed
                    )
                }
            }
            if (n.kind == NotificationKind.TOURNAMENT_FULL && n.tournamentId != null) {
                WideButton(
                    text = "Bilow hadda",
                    onClick = { viewModel.startNow(n.tournamentId) },
                    loading = action.busy
                )
                WideOutlinedButton(
                    text = "Jadwal samee",
                    onClick = { onOpenTarget(Routes.adminTournament(n.tournamentId)) }
                )
            }
            FormMessage(action.error, action.info)
            targetOf(n)?.let { target ->
                WideButton(text = target.label, onClick = { onOpenTarget(target.route) })
            }
            WideOutlinedButton(
                text = if (n.isArchived) "Unarchive" else "Archive",
                onClick = {
                    viewModel.setArchived(n.id, !n.isArchived)
                    onBack()
                }
            )
            WideOutlinedButton(
                text = "Delete",
                onClick = {
                    viewModel.delete(n.id)
                    onBack()
                },
                contentColor = EgLiveRed
            )
        }
    }
}
