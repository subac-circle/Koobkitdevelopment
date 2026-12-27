package com.egerony.app.feature.notifications

import com.egerony.app.core.ui.RefreshBox
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.data.model.AppNotification
import kotlinx.coroutines.delay

private val tabs = listOf("All", "Matches", "Tournaments", "Archived")

/** First [words] words of the message, with "..." when it is longer. */
fun previewOf(text: String, words: Int = 7): String {
    val parts = text.trim().split(Regex("\\s+"))
    return if (parts.size <= words) parts.joinToString(" ") else parts.take(words).joinToString(" ") + "\u2026"
}

@Composable
fun NotificationsScreen(
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMenu: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    /** true = only the Live Sports alerts (Menu > Live Sports > bell); false = every other alert. */
    liveSportsOnly: Boolean = false,
    viewModel: NotificationsViewModel = viewModel(factory = NotificationsViewModel.Factory)
) {
    val everything by viewModel.items.collectAsStateWithLifecycle()
    val all = remember(everything, liveSportsOnly) { everything.filter { it.isLiveSports == liveSportsOnly } }
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4_000)
            viewModel.clearMessage()
        }
    }
    var selected by rememberSaveable { mutableStateOf(0) }

    // Selection mode: press and hold one message, then tap others. Actions act on all chosen.
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }

    val list = when (selected) {
        1 -> all.filter { !it.isArchived && it.kind.isMatch }
        2 -> all.filter { !it.isArchived && !it.kind.isMatch }
        3 -> all.filter { it.isArchived && it.kind != com.egerony.app.data.model.NotificationKind.CHAT }
        else -> all.filter { !it.isArchived }
    }
    // Drop chosen messages that disappeared (deleted elsewhere or filtered out by a tab change).
    val visibleIds = list.map { it.id }.toSet()
    val chosenNow = chosen.filter { it in visibleIds }.toSet()
    val selecting = chosenNow.isNotEmpty()

    BackHandler(enabled = selecting) { chosen = emptySet() }

    Column(modifier = modifier.fillMaxSize()) {
        if (selecting) {
            SelectionBar(
                count = chosenNow.size,
                allChosen = chosenNow.size == list.size,
                archiveLabel = if (selected == 3) "Unarchive" else "Archive",
                onClose = { chosen = emptySet() },
                onSelectAll = { chosen = if (chosenNow.size == list.size) emptySet() else visibleIds },
                onArchive = {
                    viewModel.setArchivedMany(chosenNow, archived = selected != 3)
                    chosen = emptySet()
                },
                onDelete = { confirmDelete = true }
            )
        } else {
            MainTopBar(
                title = if (liveSportsOnly) "Live Sports alerts" else "Notifications",
                onBack = onBack,
                onMenu = if (onBack == null) onOpenMenu else null
            )
        }

        RefreshBox(onRefresh = { viewModel.refresh() }) {
LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (message != null) {
                item {
                    Text(text = message.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EgLiveRed)
                }
            }
            item { PillTabs(items = tabs, selected = selected, onSelect = { selected = it; chosen = emptySet() }) }
            if (!selecting && all.any { !it.isRead && !it.isArchived }) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { viewModel.markAllRead() }) {
                            Text("Calaamadee dhammaan akhriyay", color = EgGreen)
                        }
                    }
                }
            }
            if (list.isEmpty()) {
                item {
                    EmptyHint(
                        when {
                            !loaded -> "Waa la soo rarayaa..."
                            error != null && all.isEmpty() -> error.orEmpty()
                            selected == 3 -> "Archive-ka waa madhan yahay."
                            else -> "Fariin ma jirto."
                        }
                    )
                }
            } else {
                items(list, key = { n -> n.id }) { n ->
                    NotificationItem(
                        n = n,
                        selecting = selecting,
                        isChosen = n.id in chosenNow,
                        onClick = {
                            if (selecting) {
                                chosen = if (n.id in chosenNow) chosenNow - n.id else chosenNow + n.id
                            } else {
                                onOpen(n.id)
                            }
                        },
                        onLongClick = {
                            chosen = if (n.id in chosenNow) chosenNow - n.id else chosenNow + n.id
                        }
                    )
                }
            }
        }
}
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Tirtir ${chosenNow.size} fariin?") },
            text = { Text("Waa la tirtiri doonaa gabi ahaanba, lama soo celin karo.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteMany(chosenNow)
                    chosen = emptySet()
                    confirmDelete = false
                }) { Text("Tirtir", color = EgLiveRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Jooji") }
            }
        )
    }
}

/** Replaces the top bar while messages are chosen: count, select all, archive, delete. */
@Composable
private fun SelectionBar(
    count: Int,
    allChosen: Boolean,
    archiveLabel: String,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(EgSurface)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = "Jooji", tint = EgTextPrimary)
        }
        Text(
            text = "$count la doortay",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = EgTextPrimary,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onSelectAll) {
            Text(if (allChosen) "Ka saar" else "Dhammaan", color = EgGreen, fontSize = 13.sp)
        }
        TextButton(onClick = onArchive) { Text(archiveLabel, color = EgGreen, fontSize = 13.sp) }
        TextButton(onClick = onDelete) { Text("Delete", color = EgLiveRed, fontSize = 13.sp) }
    }
}

/** Tap = open the message. Press and hold = start choosing several (then tap to add or remove). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotificationItem(
    n: AppNotification,
    selecting: Boolean,
    isChosen: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when {
        isChosen -> EgGreen
        n.isRead -> EgOutline
        else -> EgGreen.copy(alpha = 0.5f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isChosen) EgGreen.copy(alpha = 0.12f) else EgSurface)
            .border(if (isChosen) 2.dp else 1.dp, borderColor, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isChosen) EgGreen else EgSurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            if (isChosen) {
                Text(text = "\u2713", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = EgOnGreen)
            } else {
                Text(text = n.kind.emoji, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = n.sender,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (n.isRead) FontWeight.Medium else FontWeight.ExtraBold,
                    color = EgTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(text = n.timeAgo, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
            }
            Text(
                text = previewOf(n.body),
                style = MaterialTheme.typography.bodyMedium,
                color = if (n.isRead) EgTextMuted else EgTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!n.isRead && !selecting) {
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(EgGreen))
        }
    }
}
