package com.egerony.app.feature.matches

import com.egerony.app.core.ui.REFRESH_MS
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.feature.posters.PosterKind
import com.egerony.app.feature.posters.TournamentPoster
import com.egerony.app.feature.posters.posterKind
import com.egerony.app.feature.posters.rememberPosters
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkInfoPill
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.KkStatusPill
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.RefreshBox
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentCard
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.tournament.TournamentPerson
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MatchesHubViewModel(
    private val repo: TournamentRepository,
    private val live: LiveRepository,
    val myId: String?
) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<Tournament>>(loading = true))
    val state: StateFlow<Loadable<List<Tournament>>> = _state.asStateFlow()
    private val _liveIds = MutableStateFlow<Set<String>>(emptySet())
    val liveIds: StateFlow<Set<String>> = _liveIds.asStateFlow()
    private val _cards = MutableStateFlow<Map<String, TournamentCard>>(emptyMap())
    val cards: StateFlow<Map<String, TournamentCard>> = _cards.asStateFlow()
    private val _people = MutableStateFlow<Map<String, List<TournamentPerson>>>(emptyMap())
    val people: StateFlow<Map<String, List<TournamentPerson>>> = _people.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.list(null) }
        viewModelScope.launch { try { _liveIds.value = live.liveTournamentIds() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { } }
    }

    fun loadCards(ids: List<String>) {
        val missing = ids.filter { it !in _cards.value }.take(40)
        if (missing.isEmpty()) return
        viewModelScope.launch { _cards.update { it + repo.cards(missing) } }
    }

    fun loadPeople(ids: List<String>) {
        ids.filter { it !in _people.value }.take(12).forEach { id ->
            viewModelScope.launch {
                val list = repo.people(id)
                _people.update { it + (id to list) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                MatchesHubViewModel(app.container.tournamentRepository, app.container.liveRepository, app.container.currentUserId())
            }
        }
    }
}

private val TABS = listOf("Dhamaaday", "Live", "Aan bilaaban")

/** Menu > Matches: finished (with the numbers), LIVE (tap = go in) and not started (x/y joined, schedule, who joined). */
@Composable
fun MatchesHubScreen(
    startTab: Int,
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onOpenLive: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenResult: (String) -> Unit = {},
    viewModel: MatchesHubViewModel = viewModel(factory = MatchesHubViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val liveIds by viewModel.liveIds.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val posters = rememberPosters()
    PollEffect(intervalMs = REFRESH_MS) { viewModel.refresh() }
    val people by viewModel.people.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(startTab.coerceIn(0, 2)) }

    val all = state.data.orEmpty()
    val finished = all.filter { it.status == TournamentStatus.FINISHED }
    val liveNow = all.filter { it.id in liveIds }
    val upcoming = all.filter { it.status == TournamentStatus.OPEN && it.id !in liveIds }
    val shown = when (tab) { 0 -> finished; 1 -> liveNow; else -> upcoming }
    LaunchedEffect(finished.map { it.id }) { viewModel.loadCards(finished.map { it.id }) }
    LaunchedEffect(tab, shown.map { it.id }) {
        if (tab != 1) viewModel.loadPeople(shown.map { it.id })
    }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(title = "Matches", onBack = onBack)
        RefreshBox(onRefresh = { viewModel.refresh(); posters.refresh() }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "checkins") {
                    com.egerony.app.feature.dispute.CheckinSection(onlyMatch = null, onOpenLive = onOpenLive)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TABS.forEachIndexed { i, label ->
                            val n = when (i) { 0 -> finished.size; 1 -> liveNow.size; else -> upcoming.size }
                            KkChip("$label ($n)", tab == i, { tab = i }, Modifier.weight(1f))
                        }
                    }
                }
                if (state.data == null) {
                    item { LoadingOrError(state.loading, state.error, onRetry = { viewModel.refresh() }) }
                } else if (shown.isEmpty()) {
                    item {
                        Text(
                            when (tab) {
                                0 -> "Weli tartan dhammaaday ma jiro."
                                1 -> "Hadda LIVE ma jiro."
                                else -> "Tartan aan weli bilaaban ma jiro."
                            },
                            color = EgTextMuted, fontSize = 15.sp, modifier = Modifier.padding(top = 24.dp)
                        )
                    }
                } else {
                    items(shown, key = { t -> "hub-$tab-" + t.id }) { t ->
                        when (tab) {
                            0 -> {
                                val c0 = cards[t.id]
                                if (c0 != null && c0.hasFinal) {
                                    ResultGroup(t, c0, onClick = { onOpenResult(t.id) })
                                } else {
                                    val kind = posterKind(t, null, c0)
                                    if (kind != PosterKind.NONE) TournamentPoster(t, kind, posters, c0, onOpen = { onOpenTournament(t.id) }, onOpenResult = { onOpenResult(t.id) })
                                    else FinishedCard(t, c0, people[t.id].orEmpty(), viewModel.myId, onOpenTournament, onOpenProfile)
                                }
                            }
                            1 -> {
                                val kind = posterKind(t, posters.live[t.id], null)
                                if (kind == PosterKind.LIVE) TournamentPoster(t, kind, posters, null, onOpen = { onOpenLive(t.id) }, onOpenResult = { onOpenTournament(t.id) })
                                else LiveCard(t, onOpen = { onOpenLive(t.id) })
                            }
                            else -> {
                                val kind = posterKind(t, null, null)
                                if (kind != PosterKind.NONE) TournamentPoster(t, kind, posters, null, onOpen = { onOpenTournament(t.id) }, onOpenResult = { onOpenTournament(t.id) })
                                else UpcomingCard(t, people[t.id].orEmpty(), onOpenTournament, onOpenProfile)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val scheduleFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy h:mm a", Locale.ENGLISH)

/** "Friday 22/12/2026 4:30pm" */
private fun scheduleLabel(iso: String?): String {
    if (iso.isNullOrBlank()) return "Waqtiga lama cayimin"
    return try {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(scheduleFmt)
            .replace(" AM", "am").replace(" PM", "pm")
    } catch (_: Exception) {
        formatDateTime(iso)
    }
}

private fun minutesLabel(m: Int): String = if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"

@Composable
private fun CardShell(onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
            .background(EgSurface)
            .clickable(onClick = onClick)
    ) { content() }
}

@Composable
private fun Banner(status: KkStatus, label: String) {
    Box(modifier = Modifier.fillMaxWidth().height(120.dp)) {
        Image(
            painter = painterResource(R.drawable.history_card_banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        KkStatusPill(status, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .clip(RoundedCornerShape(topEnd = 18.dp))
                .background(EgGreen)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("\uD83C\uDFC6", fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(label, color = com.egerony.app.core.theme.EgOnGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$emoji $value", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        Text(label, color = EgTextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun PeopleRow(people: List<TournamentPerson>, onOpenProfile: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        people.forEach { p ->
            Column(
                modifier = Modifier.width(72.dp).clickable { onOpenProfile(p.userId) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AvatarImage(url = p.avatarUrl, name = p.name, size = 48.dp)
                Text(
                    p.gameName ?: p.name, color = EgTextPrimary, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold
                )
                if (p.role != "player") {
                    Text(if (p.role == "referee") "Referee" else "Organizer", color = EgGreen, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun FinishedCard(
    t: Tournament,
    card: TournamentCard?,
    people: List<TournamentPerson>,
    myId: String?,
    onOpen: (String) -> Unit,
    onOpenProfile: (String) -> Unit
) {
    val isOrganizer = myId != null && t.organizerId == myId
    val hasScore = t.game == Game.EFOOTBALL || t.game == Game.FC_MOBILE || t.game == Game.SPORT
    CardShell(onClick = { onOpen(t.id) }) {
        Banner(KkStatus.COMPLETED, "Dhamaaday")
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(t.name.uppercase(), color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatDateTime(t.startsAt), color = EgTextMuted, fontSize = 13.sp)
            }
            if (card != null && card.hasFinal) {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EgBackground).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.homeName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.winnerName == card.homeName) Text("\uD83C\uDFC6 Guulaystaha", color = EgGreen, fontSize = 12.sp)
                    }
                    if (hasScore) {
                        Text(
                            "${card.homeScore ?: 0} - ${card.awayScore ?: 0}", color = EgTextPrimary, fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    } else {
                        Text("vs", color = EgTextMuted, modifier = Modifier.padding(horizontal = 10.dp))
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(card.awayName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (card.winnerName == card.awayName) Text("\uD83C\uDFC6 Guulaystaha", color = EgGreen, fontSize = 12.sp)
                    }
                }
            } else if (card != null && !card.winnerName.isNullOrBlank()) {
                Text("\uD83C\uDFC6 Guulaystaha: ${card.winnerName}", color = EgGreen, fontWeight = FontWeight.Bold)
            }
            if (card != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EgBackground).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Stat("\uD83D\uDC41", card.viewersTotal.toString(), "Daawaday", Modifier.weight(1f))
                    Stat("\uD83D\uDC65", card.joined.toString(), "Ku biiray", Modifier.weight(1f))
                    if (isOrganizer) Stat("\u23F1", minutesLabel(card.watchMinutes), "Watch time", Modifier.weight(1f))
                    if (isOrganizer) Stat("\u2795", card.followsGained.toString(), "Follows", Modifier.weight(1f))
                }
            }
            val refs = people.filter { it.role == "referee" }
            if (refs.isNotEmpty()) {
                Text("Referees", color = EgTextMuted, fontSize = 12.sp)
                PeopleRow(refs, onOpenProfile)
            }
            DarkButton("View Details", onClick = { onOpen(t.id) }, modifier = Modifier.fillMaxWidth(), height = 46.dp)
        }
    }
}

@Composable
private fun LiveCard(t: Tournament, onOpen: () -> Unit) {
    CardShell(onClick = onOpen) {
        Banner(KkStatus.LIVE, t.game.title)
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t.name.uppercase(), color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkInfoPill("${t.participantCount} Players", leading = "\uD83D\uDC65")
                t.organizerName?.let { KkInfoPill(it, leading = "\uD83D\uDC64") }
            }
            GoldButton("Gal LIVE", onClick = onOpen, modifier = Modifier.fillMaxWidth(), height = 46.dp)
        }
    }
}

@Composable
private fun UpcomingCard(
    t: Tournament,
    people: List<TournamentPerson>,
    onOpen: (String) -> Unit,
    onOpenProfile: (String) -> Unit
) {
    val joined = people.filter { it.role == "player" }
    val max = t.maxParticipants
    CardShell(onClick = { onOpen(t.id) }) {
        Banner(KkStatus.UPCOMING, t.game.title)
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t.name.uppercase(), color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("\uD83D\uDCC5 " + scheduleLabel(t.startsAt), color = EgTextMuted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkInfoPill(if (max != null) "${t.participantCount}/$max" else "${t.participantCount}", leading = "\uD83D\uDC65")
                if (t.registrationClosed) KkInfoPill("Diiwaan gelintu way xiran tahay")
            }
            if (joined.isNotEmpty()) {
                Text("Ku biiray", color = EgTextMuted, fontSize = 12.sp)
                PeopleRow(joined, onOpenProfile)
            }
            val refs = people.filter { it.role == "referee" }
            if (refs.isNotEmpty()) {
                Text("Referees", color = EgTextMuted, fontSize = 12.sp)
                PeopleRow(refs, onOpenProfile)
            }
            DarkButton("View Details", onClick = { onOpen(t.id) }, modifier = Modifier.fillMaxWidth(), height = 46.dp)
        }
    }
}


/** A finished tournament as a compact list card (same look as Live Sports): header = tournament name + date, row = player | score FT | player. */
@Composable
private fun ResultGroup(t: Tournament, c: TournamentCard, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val homeWon = c.winnerName != null && c.winnerName == c.homeName
    val awayWon = c.winnerName != null && c.winnerName == c.awayName
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, com.egerony.app.core.theme.EgOutline, shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(com.egerony.app.core.theme.EgSurfaceHigh)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                t.name, color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            val day = t.createdAt?.take(10)
            if (!day.isNullOrBlank()) Text(day, color = EgTextMuted, fontSize = 12.sp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                c.homeName.orEmpty(), color = EgTextPrimary, fontSize = 15.sp,
                fontWeight = if (homeWon) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            AvatarImage(c.homePhoto, c.homeName.orEmpty(), 28.dp)
            Column(modifier = Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${c.homeScore ?: 0} - ${c.awayScore ?: 0}", color = EgTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text("FT", color = EgTextMuted, fontSize = 11.sp, maxLines = 1)
            }
            AvatarImage(c.awayPhoto, c.awayName.orEmpty(), 28.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                c.awayName.orEmpty(), color = EgTextPrimary, fontSize = 15.sp,
                fontWeight = if (awayWon) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
        }
    }
}
