package com.egerony.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.match.MatchRepository
import com.egerony.app.data.model.LiveGameMatch
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.profile.Profile
import com.egerony.app.data.profile.ProfileRepository
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Real data for the Home cards (everything is optional: a card is hidden when its data is missing). */
data class HomeExtra(
    val profile: Profile? = null,
    val played: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    /** The newest LIVE match (null = nothing live now) and how many people watch it (null = unknown). */
    val live: LiveGameMatch? = null,
    val liveViewers: Int? = null,
    val liveCount: Int = 0
) {
    val winRate: Int get() = if (wins + losses == 0) 0 else (wins * 100) / (wins + losses)
}

/** Home: all tournaments (Top / Featured / search) + my identity, my record and the LIVE match. */
class HomeViewModel(
    private val repo: TournamentRepository,
    private val profileRepo: ProfileRepository,
    private val matchRepo: MatchRepository,
    private val liveRepo: LiveRepository
) : ViewModel() {
    suspend fun findAccount(q: String) = profileRepo.findAccount(q)

    private val _state = MutableStateFlow(Loadable<List<Tournament>>(loading = true))
    val state: StateFlow<Loadable<List<Tournament>>> = _state.asStateFlow()

    private val _extra = MutableStateFlow(HomeExtra())
    val extra: StateFlow<HomeExtra> = _extra.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.list(null) }
        viewModelScope.launch {
            val profile = quiet { profileRepo.getMyProfile() }
            _extra.value = _extra.value.copy(profile = profile ?: _extra.value.profile)
        }
        viewModelScope.launch {
            val mine = quiet { matchRepo.matchHistory() }?.filter { it.isMine }
            if (mine != null) {
                val wins = mine.count { it.iWon }
                val losses = mine.count { !it.iWon && it.winnerName != null }
                _extra.value = _extra.value.copy(played = mine.size, wins = wins, losses = losses)
            }
        }
        viewModelScope.launch {
            val live = quiet { liveRepo.liveGames() }
            if (live != null) {
                val first = live.firstOrNull { it.sharing } ?: live.firstOrNull()
                val viewers = first?.let { quiet { liveRepo.viewerCounts(listOf(it.id)) }?.get(it.id) }
                _extra.value = _extra.value.copy(live = first, liveViewers = viewers, liveCount = live.size)
            }
        }
    }

    /** Run a network call; any error (offline, signed out) just means "no data for this card". */
    private suspend fun <T> quiet(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        /** Top 4 = public tournaments still open or running, most players first (newest wins a tie). */
        fun top4(all: List<Tournament>): List<Tournament> =
            all.filter { !it.isPrivate && (it.status == TournamentStatus.OPEN || it.status == TournamentStatus.ONGOING) }
                .sortedWith(
                    compareByDescending<Tournament> { it.participantCount }
                        .thenByDescending { it.createdAt ?: "" }
                )
                .take(4)

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val c = app.container
                HomeViewModel(c.tournamentRepository, c.profileRepository, c.matchRepository, c.liveRepository)
            }
        }
    }
}
