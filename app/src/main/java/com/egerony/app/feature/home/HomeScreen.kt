package com.egerony.app.feature.home

import com.egerony.app.core.ui.REFRESH_MS
import com.egerony.app.core.ui.PollEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.R
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGoldSoft
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.iconRes
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.ui.FeatureCard
import com.egerony.app.core.ui.GameCard
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkCircleButton
import com.egerony.app.core.ui.KkInfoPill
import com.egerony.app.core.ui.KkLogoRow
import com.egerony.app.core.ui.KkSectionHeader
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.KkStatusPill
import com.egerony.app.core.ui.RefreshBox
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.core.ui.joinedLabel
import com.egerony.app.core.ui.matchesQuery
import com.egerony.app.core.ui.thumbRes
import com.egerony.app.data.model.Game
import com.egerony.app.feature.posters.PosterKind
import com.egerony.app.feature.posters.TournamentPoster
import com.egerony.app.feature.posters.posterKind
import com.egerony.app.feature.posters.rememberPosters
import com.egerony.app.feature.posters.usesPoster
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus

/**
 * Home (black + gold). Only REAL data is shown: a card whose data is missing is hidden or shows an honest
 * message. Not built yet (phase E): level, rating, win streak, rank, daily challenges, trending players, Quick Match.
 */
@Composable
fun HomeScreen(
    onOpenGame: (Game) -> Unit,
    onOpenLiveSports: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onOpenTournaments: () -> Unit,
    onOpenAlerts: () -> Unit = {},
    alertsUnread: Int = 0,
    onOpenLive: (String) -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenCreator: (String) -> Unit = {},
    onOpenQuickMatch: () -> Unit = {},
    onCreateTournament: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val extra by viewModel.extra.collectAsStateWithLifecycle()
    val posters = rememberPosters()
    PollEffect(intervalMs = REFRESH_MS) { viewModel.refresh() }
    val all = state.data.orEmpty()
    val top = HomeViewModel.top4(all)
    // A tournament whose organizer paid for "Soo bandhig" goes first; otherwise the popular one as before.
    val paid = all.filter { it.isFeaturedNow() && !it.isPrivate && (it.status == TournamentStatus.OPEN || it.status == TournamentStatus.ONGOING) }
        .maxByOrNull { it.featuredUntil.orEmpty() }
    val featured = paid ?: top.firstOrNull()
    val others = top.filter { it.id != featured?.id }.take(3)
    var searchOpen by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EgBackground)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(EgGreen.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.9f, 0f),
                        radius = size.width * 0.9f
                    )
                )
            }
    ) {
        RefreshBox(onRefresh = { viewModel.refresh(); posters.refresh() }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KkLogoRow(tagline = "Compete \u2022 Win \u2022 Rank", modifier = Modifier.weight(1f))
                        KkCircleButton(Icons.Filled.Search, "Raadi", onClick = { searchOpen = true })
                        Spacer(Modifier.width(6.dp))
                        KkCircleButton(Icons.Filled.Menu, "Menu", onClick = onOpenMenu)
                        Spacer(Modifier.width(6.dp))
                        KkCircleButton(Icons.Filled.Notifications, "Alerts", onClick = onOpenAlerts, badge = alertsUnread > 0)
                    }
                }

                item { HeroBanner(onJoin = onOpenTournaments) }
                item { GameTiles(onOpenGame) }
                item { QuickMatchCard(onOpenQuickMatch) }
                extra.live?.let { live ->
                    item {
                        if (usesPoster(live.game)) {
                            com.egerony.app.feature.live.LiveMatchThumbnail(
                                match = live, onClick = { onOpenLive(live.id) }, viewers = extra.liveViewers
                            )
                        } else {
                            LiveNowCard(
                                title = (live.homeName ?: "?") + " vs " + (live.awayName ?: "?"),
                                score = "${live.homeScore} - ${live.awayScore}",
                                viewers = extra.liveViewers,
                                more = extra.liveCount - 1,
                                onWatch = { onOpenLive(live.id) }
                            )
                        }
                    }
                }


                featured?.let { t ->
                    item {
                        val kind = posterKind(t, posters.live[t.id], null)
                        if (kind != PosterKind.NONE) {
                            TournamentPoster(t, kind, posters, null, onOpen = { onOpenTournament(t.id) }, onOpenResult = { onOpenTournament(t.id) })
                        } else {
                            FeaturedCard(t, label = if (t.isFeaturedNow()) "\u2B50 Soo bandhig" else "\uD83C\uDFC6 Tartanka Caansan", onClick = { onOpenTournament(t.id) })
                        }
                    }
                }

                if (others.isNotEmpty()) {
                    item {
                        KkSectionHeader("\uD83D\uDD25 Top Tournaments", action = "See All", onAction = onOpenTournaments)
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(others, key = { t -> "top-" + t.id }) { t ->
                                val kind = posterKind(t, posters.live[t.id], null)
                                if (kind != PosterKind.NONE) {
                                    TournamentPoster(t, kind, posters, null, onOpen = { onOpenTournament(t.id) }, onOpenResult = { onOpenTournament(t.id) },
                                        modifier = Modifier.width(260.dp), aspect = 1.2f)
                                } else {
                                    TopTournamentCard(t, onClick = { onOpenTournament(t.id) }, modifier = Modifier.width(220.dp))
                                }
                            }
                        }
                    }
                }

                // shown ONLY when there is nothing to show: data loaded and no open / running tournament (finished ones do not count)
                if (state.data != null && featured == null) {
                    item { NoTournamentsHero(onCreateTournament) }
                }
                extra.profile?.let { p ->
                    item {
                        KkCard(onClick = onOpenProfile) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .padding(3.dp)
                                ) { AvatarImage(p.avatarUrl, p.displayName, 56.dp) }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.displayName, color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (p.username.isNotBlank()) Text("@" + p.username, color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Continue competing", color = EgTextMuted, fontSize = 13.sp)
                                }
                                if (extra.played > 0) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("\uD83C\uDFC6 ${extra.wins}", color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Wins", color = EgTextMuted, fontSize = 13.sp)
                                    }
                                }
                                Text("  \u203A", color = EgTextMuted, fontSize = 26.sp)
                            }
                        }
                    }
                }

                item { YourCompetitionCard(extra, hasProfile = extra.profile != null, onOpenTournaments = onOpenTournaments, onOpenProfile = onOpenProfile) }

            }
        }
        if (searchOpen) {
            HomeSearchPage(
                all = all,
                onClose = { searchOpen = false },
                onOpenTournament = onOpenTournament,
                find = { viewModel.findAccount(it) },
                onOpenCreator = onOpenCreator
            )
        }
    }
}

/** LIVE NOW hero: the arena picture on the right, names + score + viewers + "Daawo LIVE" on the left. */
@Composable
private fun LiveNowCard(title: String, score: String, viewers: Int?, more: Int, onWatch: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, EgGoldBorder, shape)
            .background(EgSurface)
    ) {
        Image(
            painter = painterResource(R.drawable.home_live_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.matchParentSize()
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(listOf(EgBackground.copy(alpha = 0.97f), EgBackground.copy(alpha = 0.75f), Color.Transparent))
            )
        )
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KkStatusPill(KkStatus.LIVE, label = "LIVE NOW")
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.62f))
            Text(score, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                text = (if (viewers != null) "\uD83D\uDC41 $viewers viewers" else "\uD83D\uDC41 LIVE") + (if (more > 0) "  \u2022  +$more kale" else ""),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 14.sp
            )
            Spacer(Modifier.height(4.dp))
            GoldButton("Daawo LIVE", onClick = onWatch, height = 46.dp, leading = { Text("\u25B6", fontSize = 16.sp) })
        }
    }
}

/** Quick Match: opens the matchmaking screen (phase E2). */
@Composable
private fun QuickMatchCard(onClick: () -> Unit) {
    KkCard(glow = true, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("\u26A1", fontSize = 40.sp, color = EgGreen)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Quick Match", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic)
                Text("Play now, find an opponent", color = EgTextMuted, fontSize = 13.sp)
            }
            Text(
                "Match",
                color = EgOnGreen,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(EgGreen)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }
    }
}

/** Big banner at the top: stadium + trophy art (res/drawable-nodpi/home_hero_art.webp), the words are real text so they follow the language. */
@Composable
private fun HeroBanner(onJoin: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val navy = Color(0xFF0B1F6B)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2.45f)
            .clip(shape)
            .background(navy)
            .border(1.5.dp, EgGreen, shape)
            .clickable(onClick = onJoin)
    ) {
        Image(
            painter = painterResource(R.drawable.home_hero_art),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.62f)
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to navy, 0.40f to navy, 0.64f to Color.Transparent)
            )
        )
        Column(modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp)) {
            Text("Gaming", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, maxLines = 1)
            Text("Tournaments", color = EgGreen, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, maxLines = 1)
            Text("Play. Compete. Win!", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic)
            Spacer(Modifier.height(8.dp))
            Text(
                "Join Now  \u203A",
                color = EgOnGreen, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic,
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(EgGreen).padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }
    }
}

/** One coloured tile per game the app really supports (taps open that game's page). */
@Composable
private fun GameTiles(onOpenGame: (Game) -> Unit) {
    val tiles = listOf(
        Triple(Game.EFOOTBALL, Color(0xFF2456E0), Color(0xFF0B1F6B)),
        Triple(Game.FC_MOBILE, Color(0xFF1FA33E), Color(0xFF0A4A1B)),
        Triple(Game.PUBG, Color(0xFF8A2BE2), Color(0xFF3A0C70)),
        Triple(Game.FREE_FIRE, Color(0xFFD62828), Color(0xFF6A0D0D)),
        Triple(Game.SPORT, Color(0xFFF08A00), Color(0xFF8A4A00))
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (game, top, bottom) ->
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(0.86f)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(top, bottom)))
                    .border(1.dp, top, shape)
                    .clickable { onOpenGame(game) }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(game.iconRes()),
                    contentDescription = game.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    game.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** "No Tournaments Yet": only when the database has no tournament at all. */
@Composable
private fun NoTournamentsHero(onCreate: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(EgGreen.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.30f),
                        radius = size.width * 0.75f
                    )
                )
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.history_empty_trophy),
            contentDescription = null,
            modifier = Modifier.size(210.dp)
        )
        Text("No Tournaments Yet", color = EgTextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            "Be the first to create or join a tournament and start your journey in KoobKit!",
            color = EgTextMuted, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Spacer(Modifier.height(14.dp))
        GoldButton("+ Create Tournament", onClick = onCreate, modifier = Modifier.fillMaxWidth(0.8f))
    }
}

/** The most popular open / running tournament, with the stadium picture. */
@Composable
private fun FeaturedCard(t: Tournament, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, EgGoldBorder, shape)
            .background(EgSurface)
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(R.drawable.home_featured_stadium),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.matchParentSize()
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(listOf(EgBackground.copy(alpha = 0.97f), EgBackground.copy(alpha = 0.7f), EgBackground.copy(alpha = 0.25f)))
            )
        )
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(t.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                KkStatusPill(if (t.status == TournamentStatus.ONGOING) KkStatus.ONGOING else KkStatus.OPEN)
                if (!t.prizeText.isNullOrBlank()) KkInfoPill(t.prizeText, leading = "\uD83C\uDFC6")
                KkInfoPill(joinedLabel(t) + " Players", leading = "\uD83D\uDC65")
            }
            GoldButton(
                text = if (t.joinedByMe) "View" else if (t.status == TournamentStatus.OPEN) "Join Tournament" else "View",
                onClick = onClick,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth(0.7f)
            )
        }
    }
}

/** My real record from the finished matches (wins / losses / win rate / played). */
@Composable
private fun YourCompetitionCard(extra: HomeExtra, hasProfile: Boolean, onOpenTournaments: () -> Unit, onOpenProfile: () -> Unit) {
    if (extra.played == 0) {
        if (!hasProfile) return
        KkCard(onClick = onOpenTournaments) {
            Text("Your Competition", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text("Weli ciyaar ma dhammaysan. Ku biir tartan oo bilow record-kaaga.", color = EgTextMuted, fontSize = 14.sp)
        }
        return
    }
    KkCard(onClick = onOpenProfile) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your Competition", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("View Details  \u203A", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatCell("\uD83C\uDFC6", extra.wins.toString(), "Wins")
            StatCell("\u2694\uFE0F", extra.losses.toString(), "Losses")
            StatCell("\uD83C\uDFAF", extra.winRate.toString() + "%", "Win Rate")
            StatCell("\uD83C\uDFAE", extra.played.toString(), "Matches")
        }
    }
}

@Composable
private fun StatCell(icon: String, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 20.sp)
        Text(value, color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 12.sp)
    }
}

/** A compact tournament card: the game picture, the name and how full it is. */
@Composable
private fun TopTournamentCard(t: Tournament, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .aspectRatio(338f / 220f)
            .clip(shape)
            .border(1.dp, EgGoldBorder, shape)
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(t.game.thumbRes()),
            contentDescription = t.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = joinedLabel(t) + " players" + (t.organizerName?.let { "  \u2022  $it" } ?: ""),
                color = EgGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


/** TikTok-like search: arrow + text field + "Search"; the results show below while you type (no suggestions). */
@Composable
private fun HomeSearchPage(
    all: List<Tournament>,
    onClose: () -> Unit,
    onOpenTournament: (String) -> Unit,
    find: suspend (String) -> List<com.egerony.app.data.profile.AccountHit>,
    onOpenCreator: (String) -> Unit
) {
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onClose)
    val found = if (q.isBlank()) emptyList() else all.filter { it.matchesQuery(q) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EgBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Dib", tint = EgTextPrimary)
            }
            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                singleLine = true,
                placeholder = { Text("Raadi tartan, username ama ID (890...)", color = EgTextMuted, maxLines = 1) },
                trailingIcon = {
                    if (q.isNotEmpty()) {
                        IconButton(onClick = { q = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Tirtir", tint = EgTextMuted)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EgAccent,
                    unfocusedBorderColor = EgOutline,
                    focusedContainerColor = EgSurface,
                    unfocusedContainerColor = EgSurface,
                    focusedTextColor = EgTextPrimary,
                    unfocusedTextColor = EgTextPrimary,
                    cursorColor = EgAccent
                ),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
            TextButton(onClick = { keyboard?.hide() }) {
                Text("Search", color = EgAccent, fontWeight = FontWeight.Bold)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (q.trim().length >= 3) {
                item(key = "accounts") {
                    com.egerony.app.core.ui.AccountLookup(
                        query = q,
                        find = find,
                        onPick = { hit -> onOpenCreator(hit.userId) },
                        notFound = "Ma jiro akoon kaas.",
                        showMiss = found.isEmpty() || q.trim().startsWith("@") || com.egerony.app.core.ui.looksLikeKoobId(q)
                    )
                }
            }
            if (q.isNotBlank()) {
                if (found.isEmpty()) {
                    if (q.trim().length < 3) item { Text("Waxba lama helin.", color = EgTextMuted, fontSize = 16.sp) }
                } else {
                    items(found, key = { t -> "s-" + t.id }) { t ->
                        TournamentRow(t, onClick = { onOpenTournament(t.id) })
                    }
                }
            }
        }
    }
}
