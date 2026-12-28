package com.egerony.app.feature.posters

import com.egerony.app.core.ui.REFRESH_MS
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.LiveGameMatch
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentCard
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.stats.StatsRepository
import com.egerony.app.feature.live.EfBlue
import com.egerony.app.feature.live.EfRed
import com.egerony.app.feature.live.EfYellow
import com.egerony.app.feature.live.FcGreen
import com.egerony.app.feature.live.EfootballLiveThumbnail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** eFootball and FC Mobile tournaments get the blue/yellow posters; other games keep their old cards. */
fun usesPoster(game: Game) = game == Game.EFOOTBALL || game == Game.FC_MOBILE

fun posterTitle(game: Game) = if (game == Game.FC_MOBILE) "FC MOBILE" else "eFOOTBALL"

enum class PosterKind { NONE, LIVE, OPEN, FULL, FINISHED }

/** Which poster a tournament shows now (NONE = use the old card). */
fun posterKind(t: Tournament, live: LiveGameMatch?, card: TournamentCard?): PosterKind = when {
    !usesPoster(t.game) -> PosterKind.NONE
    live != null -> PosterKind.LIVE
    t.status == TournamentStatus.FINISHED -> if (card != null && card.hasFinal) PosterKind.FINISHED else PosterKind.NONE
    t.status == TournamentStatus.OPEN ->
        if (t.registrationClosed || (t.maxParticipants != null && t.participantCount >= t.maxParticipants)) PosterKind.FULL else PosterKind.OPEN
    else -> PosterKind.NONE
}

/** Shared state of the posters: one LIVE match per tournament and the tournaments I asked "notify me" for. */
class PostersViewModel(
    private val liveRepo: LiveRepository,
    private val stats: StatsRepository
) : ViewModel() {
    private val _live = MutableStateFlow<Map<String, LiveGameMatch>>(emptyMap())
    val live: StateFlow<Map<String, LiveGameMatch>> = _live.asStateFlow()
    private val _watching = MutableStateFlow<Set<String>>(emptySet())
    val watching: StateFlow<Set<String>> = _watching.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            try {
                val games = liveRepo.liveGames().filter { usesPoster(it.game) && it.tournamentId.isNotBlank() }
                _live.value = games.groupBy { it.tournamentId }
                    .mapValues { e -> e.value.firstOrNull { m -> m.sharing } ?: e.value.first() }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        viewModelScope.launch {
            try { _watching.value = stats.myWatches().toSet() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    suspend fun toggleWatch(tournamentId: String) {
        val on = tournamentId !in _watching.value
        stats.watchSet(tournamentId, on)
        _watching.value = if (on) _watching.value + tournamentId else _watching.value - tournamentId
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                PostersViewModel(app.container.liveRepository, app.container.statsRepository)
            }
        }
    }
}

class PosterState(
    val live: Map<String, LiveGameMatch>,
    val watching: Set<String>,
    val toggle: (Tournament) -> Unit,
    val refresh: () -> Unit = {}
)

/** Call once per screen: loads (and every 15 s refreshes) the LIVE matches and my "notify me" list. */
@Composable
fun rememberPosters(): PosterState {
    val vm: PostersViewModel = viewModel(factory = PostersViewModel.Factory)
    val live by vm.live.collectAsStateWithLifecycle()
    val watching by vm.watching.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { while (true) { vm.refresh(); delay(REFRESH_MS) } }
    return PosterState(live, watching, refresh = { vm.refresh() }, toggle = { t ->
        scope.launch {
            val was = t.id in watching
            runCatching { vm.toggleWatch(t.id) }
                .onSuccess {
                    Toast.makeText(context, if (was) "Ogeysiiska waa la joojiyay" else "Waan ku ogeysiin doonaa marka uu bilaabmo", Toast.LENGTH_SHORT).show()
                }
                .onFailure { Toast.makeText(context, it.toUserMessage(), Toast.LENGTH_SHORT).show() }
        }
    })
}

/** One poster for a tournament (call only when [posterKind] is not NONE). */
@Composable
fun TournamentPoster(
    t: Tournament,
    kind: PosterKind,
    state: PosterState,
    card: TournamentCard?,
    onOpen: () -> Unit,
    onOpenResult: () -> Unit,
    modifier: Modifier = Modifier,
    aspect: Float? = null
) {
    when (kind) {
        PosterKind.LIVE -> state.live[t.id]?.let { EfootballLiveThumbnail(it, onClick = onOpen, modifier = modifier, aspect = aspect ?: 1.45f) }
        PosterKind.OPEN -> com.egerony.app.feature.tournaments.TournamentHeroCard(t, onOpen = onOpen)
        PosterKind.FULL -> RegistrationPoster(t, full = true, watching = t.id in state.watching, onClick = onOpen, onAction = { state.toggle(t) }, modifier = modifier, aspect = aspect ?: 1.3f)
        PosterKind.FINISHED -> card?.let { FinishedPoster(t, it, onClick = onOpenResult, modifier = modifier, aspect = aspect ?: 1.0f) }
        PosterKind.NONE -> Unit
    }
}

// ------------------------------------------------------------------ drawing helpers

@Composable
private fun PosterBackground(modifier: Modifier, fc: Boolean = false, content: @Composable () -> Unit) {
    val accent = if (fc) FcGreen else EfYellow
    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0B35B8), Color(0xFF071A66), Color(0xFF040C33))))
            drawRect(
                Brush.verticalGradient(listOf(Color(0xFF1B8F2E), Color(0xFF0B5A1B))),
                topLeft = Offset(0f, size.height * 0.84f), size = Size(size.width, size.height * 0.16f)
            )
            fun streak(x0: Float, x1: Float, x2: Float, x3: Float, color: Color) {
                val path = Path().apply {
                    moveTo(size.width * x0, 0f); lineTo(size.width * x1, 0f)
                    lineTo(size.width * x2, size.height * 0.22f); lineTo(size.width * x3, size.height * 0.22f); close()
                }
                drawPath(path, color)
            }
            streak(0.0f, 0.07f, 0.17f, 0.10f, accent.copy(alpha = 0.9f))
            streak(1.0f, 0.93f, 0.83f, 0.90f, accent.copy(alpha = 0.9f))
            streak(0.08f, 0.11f, 0.22f, 0.20f, EfBlue.copy(alpha = 0.6f))
            streak(0.92f, 0.89f, 0.78f, 0.80f, EfBlue.copy(alpha = 0.6f))
        }
        content()
    }
}

@Composable
private fun Wordmark(game: Game, size: Int = 22) {
    Text(posterTitle(game), color = if (game == Game.FC_MOBILE) Color.White else EfYellow, fontSize = size.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
}

@Composable
private fun YellowBand(text: String) {
    Text(
        text = text, color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
        modifier = Modifier.background(EfYellow, RoundedCornerShape(4.dp)).padding(horizontal = 18.dp, vertical = 2.dp)
    )
}

// ------------------------------------------------------------------ registration: open (JOIN NOW) / full (NOTIFY ME)

@Composable
fun RegistrationPoster(
    t: Tournament, full: Boolean, watching: Boolean,
    onClick: () -> Unit, onAction: () -> Unit, modifier: Modifier = Modifier, aspect: Float = 1.3f
) {
    val shape = RoundedCornerShape(20.dp)
    val fc = t.game == Game.FC_MOBILE
    PosterBackground(
        fc = fc,
        modifier = modifier.fillMaxWidth().aspectRatio(aspect).clip(shape).border(1.dp, Color(0x55FFFFFF), shape).clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Wordmark(t.game)
            YellowBand("TOURNAMENT")
            Text(
                t.name, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = 24.dp, end = 24.dp)
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color.Black, RoundedCornerShape(24.dp))
                    .border(1.5.dp, EfYellow, RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 3.dp)
            ) {
                Text("\uD83D\uDC65 ", fontSize = 16.sp)
                val max = t.maxParticipants
                Text(
                    if (max != null) "${t.participantCount}/$max" else "${t.participantCount}",
                    color = EfYellow, fontSize = 22.sp, fontWeight = FontWeight.Black
                )
                Text(if (fc && full) " Full" else " Joined", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(110.dp)) {
                    drawCircle(Brush.radialGradient(listOf(EfYellow.copy(alpha = 0.55f), Color.Transparent)))
                }
                Text("\uD83C\uDFC6", fontSize = 58.sp)
            }
            if (fc) {
                FcCta(full = full, watching = watching, onClick = onAction)
            } else if (!full) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .shadow(8.dp, RoundedCornerShape(26.dp), ambientColor = EfYellow, spotColor = EfYellow)
                        .background(Brush.verticalGradient(listOf(Color(0xFFFF3B3B), Color(0xFFC40F16))), RoundedCornerShape(26.dp))
                        .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(26.dp))
                        .clickable(onClick = onAction)
                        .padding(vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("\uD83D\uDC64\u2795 ", fontSize = 17.sp)
                    Text("JOIN NOW", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .background(Color.Black, RoundedCornerShape(26.dp))
                        .border(2.dp, EfYellow, RoundedCornerShape(26.dp))
                        .clickable(onClick = onAction)
                        .padding(vertical = 6.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (watching) "\u2705 " else "\uD83D\uDD14 ", fontSize = 22.sp)
                    Column {
                        if (watching) {
                            Text("LA XUSUUSAY", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                            Text("Waan ku ogeysiinayaa", color = EfYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text("NOTIFY ME", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                            Text("WHEN START", color = EfYellow, fontSize = 17.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun FcCta(full: Boolean, watching: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .shadow(8.dp, RoundedCornerShape(28.dp), ambientColor = FcGreen, spotColor = FcGreen)
            .background(Color.Black, RoundedCornerShape(28.dp))
            .border(2.dp, FcGreen, RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp).background(FcGreen, CircleShape), contentAlignment = Alignment.Center) {
            Text(if (full) "\uD83D\uDD14" else "\u2714", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.size(8.dp))
        when {
            !full -> {
                Text("JOIN ", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("NOW", color = EfYellow, fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
            }
            watching -> {
                Text("La xusuusay ", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("\u2705", fontSize = 16.sp)
            }
            else -> {
                Text("Notify Me ", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("When Start", color = EfYellow, fontSize = 16.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
            }
        }
    }
}

// ------------------------------------------------------------------ finished: MATCH RESULT

@Composable
fun FinishedPoster(t: Tournament, card: TournamentCard, onClick: () -> Unit, modifier: Modifier = Modifier, aspect: Float = 1.0f) {
    val shape = RoundedCornerShape(20.dp)
    val homeWon = card.winnerName != null && card.winnerName == card.homeName
    val awayWon = card.winnerName != null && card.winnerName == card.awayName
    val winnerGoals = if (homeWon) card.homeScore else if (awayWon) card.awayScore else null
    val fc = t.game == Game.FC_MOBILE
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().aspectRatio(aspect).clip(shape).border(1.dp, Color(0x55FFFFFF), shape).clickable(onClick = onClick)
    ) {
        val circle = maxWidth * 0.26f
        PosterBackground(Modifier.fillMaxSize(), fc = fc) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // which tournament this result belongs to (name + date, so equal names are still told apart)
                Text(
                    t.name.uppercase() + (t.createdAt?.take(10)?.let { "  \u00B7  $it" } ?: ""),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().background(Color(0x66000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Spacer(Modifier.height(4.dp))
                // players + wordmark
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PosterPlayer(card.homePhoto, card.homeName, EfBlue, circle, Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(0.9f)) {
                        Wordmark(t.game, 15)
                        if (!fc) YellowBand("MATCH RESULT")
                    }
                    PosterPlayer(card.awayPhoto, card.awayName, EfRed, circle, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                // goals
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ScoreBox("${card.homeScore ?: 0}", EfBlue, Modifier.weight(1f))
                    Text("VS", color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(horizontal = 6.dp))
                    ScoreBox("${card.awayScore ?: 0}", EfRed, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                if (!fc) Text(
                    "\u23F1 FULL TIME", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                    modifier = Modifier.background(Color(0xFFC40F16), RoundedCornerShape(10.dp)).border(1.dp, EfYellow, RoundedCornerShape(10.dp))
                        .padding(horizontal = 18.dp, vertical = 2.dp)
                )
                Spacer(Modifier.weight(1f))
                if (fc && !card.winnerName.isNullOrBlank()) {
                    Text("\uD83C\uDFC6", fontSize = 40.sp)
                    Text(
                        card.winnerName.uppercase() + " WON", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Black,
                        fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.background(EfYellow, RoundedCornerShape(14.dp)).border(2.dp, Color.Black, RoundedCornerShape(14.dp))
                            .padding(horizontal = 18.dp, vertical = 2.dp)
                    )
                    if (winnerGoals != null) Text(
                        "\u26BD $winnerGoals GOAL" + if (winnerGoals == 1) "" else "S", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black
                    )
                    Spacer(Modifier.weight(1f))
                } else if (!card.winnerName.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("\uD83D\uDC51", fontSize = 34.sp)
                        Spacer(Modifier.size(8.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            YellowBand("WINNER")
                            Text(
                                card.winnerName.uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black,
                                fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (winnerGoals != null) Text(
                                "\u26BD $winnerGoals GOAL" + if (winnerGoals == 1) "" else "S",
                                color = EfYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }
                if (fc) Row(
                    modifier = Modifier.fillMaxWidth(0.8f)
                        .background(Brush.verticalGradient(listOf(Color(0xFFFF3B3B), Color(0xFFC40F16))), RoundedCornerShape(26.dp))
                        .border(2.dp, EfYellow, RoundedCornerShape(26.dp))
                        .padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("\u2714 ", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text("COMPLETED", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                } else Row(
                    modifier = Modifier.fillMaxWidth(0.8f)
                        .background(Color.Black, RoundedCornerShape(16.dp)).border(2.dp, EfYellow, RoundedCornerShape(16.dp))
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("\u2705 ", fontSize = 14.sp)
                    Text("\uD83C\uDFC6 ", fontSize = 18.sp)
                    Text("COMPLETED", color = EfYellow, fontSize = 22.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                    Text(" \u2705", fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ScoreBox(value: String, accent: Color, modifier: Modifier) {
    Box(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), Color(0xFF050B2A))), RoundedCornerShape(12.dp))
            .border(1.5.dp, accent, RoundedCornerShape(12.dp))
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(value, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun PosterPlayer(photo: String?, name: String?, ring: Color, size: Dp, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(size).clip(CircleShape).border(3.dp, ring, CircleShape)
                .background(Brush.verticalGradient(listOf(ring.copy(alpha = 0.55f), Color(0xFF061029))))
        ) {
            if (!photo.isNullOrBlank()) {
                AsyncImage(
                    model = photo, contentDescription = name, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    (name?.trim()?.firstOrNull() ?: '?').uppercase(), color = Color.White.copy(alpha = 0.9f), fontSize = 30.sp,
                    fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Text(
            (name ?: "-").uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp).fillMaxWidth(0.95f).background(ring.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}
