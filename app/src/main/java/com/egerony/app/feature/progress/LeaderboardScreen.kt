package com.egerony.app.feature.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.progress.LeaderRow
import com.egerony.app.data.progress.ProgressRepository
import com.egerony.app.data.progress.tierEmoji
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LeaderboardViewModel(private val repo: ProgressRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<LeaderRow>>(loading = true))
    val state: StateFlow<Loadable<List<LeaderRow>>> = _state.asStateFlow()

    fun load(scope: String) {
        viewModelScope.loadInto(_state) { repo.leaderboard(scope) }
    }
}

/** Menu > Leaderboard: best ratings of all time, or who gained the most rating this month (season). */
@Composable
fun LeaderboardScreen(onBack: () -> Unit, onOpenProfile: (String) -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: LeaderboardViewModel = viewModel(factory = viewModelFactory { initializer { LeaderboardViewModel(app.container.progressRepository) } })
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(tab) { vm.load(if (tab == 0) "all" else "season") }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(title = "Leaderboard", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KkChip("Rating (weligaa)", tab == 0, { tab = 0 }, Modifier.weight(1f))
                    KkChip("Season (bishan)", tab == 1, { tab = 1 }, Modifier.weight(1f))
                }
            }
            val data = state.data
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = { vm.load(if (tab == 0) "all" else "season") }) }
            } else if (data.isEmpty()) {
                item {
                    Text(
                        "Weli qof lama qiimeyn. Ciyaaraha tartamada leh 4+ ciyaartoy ayaa la tiriyaa.",
                        color = EgTextMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 24.dp)
                    )
                }
            } else {
                items(data, key = { r -> r.userId }) { r ->
                    val name = r.displayName?.takeIf { it.isNotBlank() } ?: r.username ?: "?"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(EgSurface)
                            .clickable { onOpenProfile(r.userId) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#${r.pos}", color = if (r.pos <= 3) EgGreen else EgTextMuted, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(44.dp))
                        AvatarImage(url = r.avatarUrl, name = name, size = 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${tierEmoji(r.tier)} ${r.tier} \u2022 ${r.wins}W / ${r.matches}", color = EgTextMuted, fontSize = 12.sp)
                        }
                        Text(
                            (if (tab == 1 && r.value > 0) "+" else "") + r.value,
                            color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
