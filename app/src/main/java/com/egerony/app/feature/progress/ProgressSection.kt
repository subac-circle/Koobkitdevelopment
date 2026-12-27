package com.egerony.app.feature.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.data.progress.PlayerProgress
import com.egerony.app.data.progress.ProgressRepository
import com.egerony.app.data.progress.RatingChange
import com.egerony.app.data.progress.tierEmoji
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProgressUi(
    val loaded: Boolean = false,
    val progress: PlayerProgress = PlayerProgress(),
    val history: List<RatingChange> = emptyList()
)

class ProgressViewModel(private val repo: ProgressRepository, private val userId: String?) : ViewModel() {
    private val _ui = MutableStateFlow(ProgressUi())
    val ui: StateFlow<ProgressUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                val p = repo.progress(userId)
                val h = runCatching { repo.history(userId, 6) }.getOrDefault(emptyList())
                _ui.update { ProgressUi(loaded = true, progress = p, history = h) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // no backend yet / offline: the section simply stays hidden
            }
        }
    }
}

/**
 * Gaming identity: rank tier, rating, level + XP, win streak, this season, and the last rating changes.
 * [userId] null = me. Every number comes from the server (player_progress / rating_history); nothing is invented.
 */
@Composable
fun ProgressSection(userId: String?, onOpenLeaderboard: () -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: ProgressViewModel = viewModel(
        key = "progress-" + (userId ?: "me"),
        factory = viewModelFactory { initializer { ProgressViewModel(app.container.progressRepository, userId) } }
    )
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (!ui.loaded) return
    val p = ui.progress
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, EgGoldBorder, shape)
            .background(EgSurface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tierEmoji(p.tier), fontSize = 34.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (p.ranked) p.tier else "Unranked", color = EgGreen, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    if (p.ranked) "\u2B50 Rating ${p.rating}" + (p.rankPosition?.let { "  \u2022  #$it" } ?: "") else "Weli ciyaar la qiimeeyay ma jirto",
                    color = EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                )
            }
            if (p.streak >= 2) {
                Text("\uD83D\uDD25 ${p.streak} Win Streak", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("\u26A1 Level ${p.level} \u2014 ${p.levelTitle}", color = EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("${p.xp} / ${p.xpNextLevel} XP", color = EgTextMuted, fontSize = 12.sp)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(EgBackground)) {
                Box(Modifier.fillMaxWidth(p.levelFraction).height(8.dp).clip(RoundedCornerShape(50)).background(EgGreen))
            }
        }
        if (p.ranked) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EgBackground).padding(vertical = 10.dp)) {
                Cell("${p.wins}", "Wins", Modifier.weight(1f))
                Cell("${p.losses}", "Losses", Modifier.weight(1f))
                Cell("${p.winRate}%", "Win Rate", Modifier.weight(1f))
                Cell("${p.bestStreak}", "Best streak", Modifier.weight(1f))
            }
            Text(
                "${p.seasonName}: ${if (p.seasonPoints >= 0) "+" else ""}${p.seasonPoints} rating, ${p.seasonMatches} ciyaar",
                color = EgTextMuted, fontSize = 12.sp
            )
        }
        if (ui.history.isNotEmpty()) {
            Text("Rank History", color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            ui.history.forEach { h -> HistoryLine(h) }
        }
        Text(
            "\uD83C\uDFC5 Leaderboard \u203A", color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onOpenLeaderboard).padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun Cell(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun HistoryLine(h: RatingChange) {
    val up = h.delta >= 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (if (up) "+" else "") + h.delta,
            color = if (up) EgSuccess else EgLiveRed, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
            modifier = Modifier.width(48.dp)
        )
        Column(Modifier.weight(1f)) {
            val opp = h.opponentName?.takeIf { it.isNotBlank() } ?: h.opponentUsername ?: "?"
            val score = if (h.myScore != null && h.oppScore != null) " (${h.myScore}-${h.oppScore})" else ""
            Text("${if (h.won == true) "Guul" else "Guuldarro"} vs $opp$score", color = EgTextPrimary, fontSize = 13.sp, maxLines = 1)
            h.tournamentName?.let { Text(it, color = EgTextMuted, fontSize = 11.sp, maxLines = 1) }
        }
        h.ratingAfter?.let { Text("$it", color = EgTextMuted, fontSize = 12.sp) }
    }
}
