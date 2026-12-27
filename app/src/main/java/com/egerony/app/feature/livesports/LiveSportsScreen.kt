package com.egerony.app.feature.livesports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.util.formatTime
import com.egerony.app.data.model.LiveMatch
import com.egerony.app.data.model.MatchState
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class DayTab(val label: String) {
    YESTERDAY("Yesterday"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    LIVE("Live")
}

private fun localDateOf(iso: String): LocalDate? = try {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
} catch (e: Exception) {
    null
}

private fun belongsTo(m: LiveMatch, tab: DayTab, today: LocalDate): Boolean = when (tab) {
    DayTab.LIVE -> m.state == MatchState.LIVE
    DayTab.YESTERDAY -> localDateOf(m.kickoff) == today.minusDays(1)
    DayTab.TODAY -> localDateOf(m.kickoff) == today
    DayTab.TOMORROW -> localDateOf(m.kickoff) == today.plusDays(1)
}

/**
 * Live football scores (free public source via the live-scores Edge Function), laid out like a
 * scores app: Yesterday / Today / Tomorrow / Live tabs, matches grouped by league.
 * Nothing is saved. Used as the bottom "Live" tab (onBack = null) and as the full "Live Sports" screen.
 */
@Composable
fun LiveSportsScreen(
    onOpenMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenMatch: (String) -> Unit = {},
    /** Menu > Live Sports: the bell (top right) opens the goal / kick-off / full-time alerts. */
    onOpenAlerts: (() -> Unit)? = null,
    alertsUnread: Int = 0,
    viewModel: LiveSportsViewModel = viewModel(factory = LiveSportsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tabIndex by rememberSaveable { mutableStateOf(DayTab.TODAY.ordinal) }
    var leagueId by rememberSaveable { mutableStateOf<String?>(null) }

    // Refresh immediately and then every 30s, only while the screen is visible.
    PollEffect(intervalMs = 30_000L) { viewModel.refresh() }

    val data = state.data
    val today = LocalDate.now()
    val tab = DayTab.entries[tabIndex]
    val all = data?.matches.orEmpty()
    val leagues = data?.leagues.orEmpty()

    val liveCount = all.count { it.state == MatchState.LIVE }
    val tabMatches = all.filter { belongsTo(it, tab, today) }
    val leaguesInTab = leagues.filter { l -> tabMatches.any { it.leagueId == l.id } }
    val selectedLeague = leagueId?.takeIf { id -> leaguesInTab.any { it.id == id } }
    val shown = tabMatches.filter { selectedLeague == null || it.leagueId == selectedLeague }
    val groups = leagues.mapNotNull { l ->
        shown.filter { it.leagueId == l.id }
            .sortedBy { it.kickoff }
            .takeIf { it.isNotEmpty() }
            ?.let { l.name to it }
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(
            title = if (onBack != null) "Live Sports" else "Live",
            onBack = onBack,
            onMenu = onOpenMenu,
            actions = if (onOpenAlerts != null) {
                { com.egerony.app.core.ui.BellButton(unread = alertsUnread, onClick = onOpenAlerts) }
            } else null
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else {
                item {
                    DayTabs(
                        selected = tab,
                        today = today,
                        liveCount = liveCount,
                        onSelect = { tabIndex = it.ordinal }
                    )
                }
                if (leaguesInTab.size > 1) {
                    item {
                        val index = leaguesInTab.indexOfFirst { it.id == selectedLeague } + 1
                        ScrollableChips(
                            items = listOf("All") + leaguesInTab.map { it.name },
                            selected = index,
                            onSelect = { i -> leagueId = if (i == 0) null else leaguesInTab[i - 1].id }
                        )
                    }
                }
                if (groups.isEmpty()) {
                    item {
                        EmptyHint(
                            if (tab == DayTab.LIVE) "Ciyaar LIVE ah ma jirto hadda."
                            else "Ciyaar lama helin maalintan."
                        )
                    }
                }
                groups.forEach { (leagueName, matches) ->
                    item(key = "g_$leagueName") {
                        LeagueGroup(leagueName, matches, onOpenMatch)
                    }
                }
                if (data.failedLeagues.isNotEmpty()) {
                    item {
                        Text(
                            text = "Qaar ka mid ah league-yada ma soo dhicin. Isku day mar kale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
                item {
                    Text(
                        text = "Natiijooyinka waxaa laga helay ilo bilaash ah oo dadweyne. Lama kaydiyo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** Yesterday | Today | Tomorrow | Live: label, small date under it, green bar under the chosen one. */
@Composable
private fun DayTabs(selected: DayTab, today: LocalDate, liveCount: Int, onSelect: (DayTab) -> Unit) {
    val dateFmt = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        DayTab.entries.forEach { t ->
            val isSelected = t == selected
            val sub = when (t) {
                DayTab.YESTERDAY -> today.minusDays(1).format(dateFmt)
                DayTab.TODAY -> today.format(dateFmt)
                DayTab.TOMORROW -> today.plusDays(1).format(dateFmt)
                DayTab.LIVE -> if (liveCount > 0) "$liveCount ciyaar" else "Ma jirto"
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(t) }
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t == DayTab.LIVE && liveCount > 0) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(EgLiveRed))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = t.label,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (isSelected) EgGreen else EgTextPrimary,
                        maxLines = 1
                    )
                }
                Text(
                    text = sub,
                    fontSize = 11.sp,
                    color = EgTextMuted,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.6f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSelected) EgGreen else EgSurface)
                )
            }
        }
    }
}

/** One league: a header and its matches, all inside one rounded card. */
@Composable
private fun LeagueGroup(name: String, matches: List<LiveMatch>, onOpenMatch: (String) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EgSurfaceHigh)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = EgTextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(text = matches.size.toString(), style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
        }
        matches.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = EgOutline)
            MatchRow(m, onClick = { onOpenMatch(m.id) })
        }
    }
}

/** Home name + logo | score or kick-off time (with minute / FT under it) | logo + away name. */
@Composable
private fun MatchRow(m: LiveMatch, onClick: () -> Unit) {
    val showScore = m.state == MatchState.LIVE || m.state == MatchState.FINISHED
    val centerColor = if (m.state == MatchState.LIVE) EgGreen else EgTextPrimary
    val centerText = when {
        showScore -> "${m.homeScore} - ${m.awayScore}"
        m.state == MatchState.POSTPONED -> "PP"
        else -> formatTime(m.kickoff, fallback = "--:--")
    }
    val under = when (m.state) {
        MatchState.LIVE -> m.clock.ifBlank { m.statusText }
        MatchState.FINISHED -> "FT"
        MatchState.POSTPONED -> "Dib u dhacay"
        MatchState.SCHEDULED -> ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = m.homeName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Logo(m.homeLogo, m.homeName)
        Column(
            modifier = Modifier.width(76.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = centerText,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = centerColor,
                maxLines = 1
            )
            if (under.isNotEmpty()) {
                Text(
                    text = under,
                    fontSize = 11.sp,
                    color = if (m.state == MatchState.LIVE) EgGreen else EgTextMuted,
                    maxLines = 1
                )
            }
        }
        Logo(m.awayLogo, m.awayName)
        Spacer(Modifier.width(8.dp))
        Text(
            text = m.awayName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun Logo(url: String?, name: String) {
    Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = name, modifier = Modifier.size(28.dp))
        }
    }
}
