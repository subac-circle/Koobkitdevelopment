package com.egerony.app.feature.tournaments

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.account.GameAccountRepository
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.SportTeam
import com.egerony.app.data.model.StandingRow
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentEntry
import com.egerony.app.data.profile.AppRole
import com.egerony.app.data.profile.ProfileRepository
import com.egerony.app.data.sport.SportRepository
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TournamentDetailUi(
    val loading: Boolean = true,
    val acting: Boolean = false,
    val tournament: Tournament? = null,
    val entries: List<TournamentEntry> = emptyList(),
    val bracket: List<BracketMatch> = emptyList(),
    val standings: List<StandingRow> = emptyList(),
    val myTeams: List<SportTeam> = emptyList(),
    /** For digital games: does the user have an account for this game? */
    val hasAccount: Boolean = false,
    /** Referee or Owner: may use the "Bilow tartanka" button. */
    val isStaff: Boolean = false,
    /** Staff, or the organizer of this tournament who made himself referee. */
    val canRun: Boolean = false,
    /** I created this tournament (Z2: requests, invite link, public/private). */
    val isOrganizer: Boolean = false,
    val requests: List<com.egerony.app.data.tournament.JoinRequest> = emptyList(),
    val inviteCode: String? = null,
    /** The referees (moderators) I chose + whether this tournament runs on my own LiveKit. */
    val moderators: List<com.egerony.app.data.tournament.Moderator> = emptyList(),
    val usesOwnLivekit: Boolean = false,
    /** My place in the waitlist of this tournament (1 = next), null = not waiting. */
    val waitlistPos: Int? = null,
    /** Set after a successful start: the screen opens the LIVE match once, then clears it. */
    val startedMatchId: String? = null,
    /** A LIVE match of this tournament that I can open (player: share; staff / others: watch). */
    val liveMatchId: String? = null,
    val error: String? = null,
    val info: String? = null
)

class TournamentDetailViewModel(
    private val tournamentId: String,
    private val repo: TournamentRepository,
    private val sportRepo: SportRepository,
    private val accountRepo: GameAccountRepository,
    private val profileRepo: ProfileRepository,
    private val liveRepo: LiveRepository,
    private val livekitRepo: com.egerony.app.data.livekit.LivekitRepository
) : ViewModel() {

    private val _ui = MutableStateFlow(TournamentDetailUi())
    val ui: StateFlow<TournamentDetailUi> = _ui.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.tournament == null, error = null) }
            try {
                val loaded = coroutineScope {
                    val t = async { repo.get(tournamentId) }
                    val e = async { repo.entries(tournamentId) }
                    val b = async { repo.bracket(tournamentId) }
                    Triple(t.await(), e.await(), b.await())
                }
                val game = loaded.first.game
                val standings = if (loaded.first.format != "knockout") {
                    try { repo.standings(tournamentId) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { emptyList() }
                } else emptyList()
                val teams = if (game == Game.SPORT) sportRepo.myTeams() else emptyList()
                val hasAccount = game.needsAccount &&
                    accountRepo.myAccounts().any { it.game == game }
                val myId = try {
                    sportRepo.currentUserId()
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    null
                }
                val staff = try {
                    profileRepo.getMyProfile().role.let { r -> r == AppRole.OWNER || r == AppRole.REFEREE }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    false
                }
                val liveId = if (loaded.first.status == com.egerony.app.data.model.TournamentStatus.ONGOING) {
                    try {
                        liveRepo.liveMatchIdForTournament(tournamentId)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
                val waitPos = if (loaded.first.myRequestStatus == "waitlisted") repo.waitlistPosition(tournamentId) else null
                _ui.update {
                    it.copy(
                        loading = false,
                        waitlistPos = waitPos,
                        liveMatchId = liveId,
                        isStaff = staff,
                        isOrganizer = loaded.first.organizerId != null && loaded.first.organizerId == myId,
                        canRun = staff || (loaded.first.organizerIsReferee &&
                            loaded.first.organizerId != null &&
                            loaded.first.organizerId == myId),
                        tournament = loaded.first,
                        entries = loaded.second,
                        bracket = loaded.third,
                        standings = standings,
                        myTeams = teams,
                        hasAccount = hasAccount
                    )
                }
                if (loaded.first.organizerId != null && loaded.first.organizerId == myId) loadOrganizerExtras(loaded.first)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** [teamId] is only needed for Sport tournaments. */
    fun join(teamId: String?) {
        val t = _ui.value.tournament
        val asks = t?.let { it.requiresApproval && !it.isPrivate } == true
        val full = t?.maxParticipants?.let { t.participantCount >= it } == true
        act(
            if (full) "Tartanku waa buuxaa: waxaad ku jirtaa liiska sugitaanka. Goob marka ay banaanaato waan ku ogaysiinaynaa."
            else if (asks) "Codsigaaga waa la gudbiyay. Marka lagu aqbalo ayaan ku soo ogaysiinaynaa."
            else "Waad ku biirtay tartanka."
        ) { repo.join(tournamentId, teamId) }
    }

    fun cancelRequest() = act("Codsigii waa la joojiyay.") { repo.cancelRequest(tournamentId) }

    private suspend fun loadOrganizerExtras(t: com.egerony.app.data.model.Tournament) {
        val reqs = try { repo.joinRequests(tournamentId) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { emptyList() }
        val code = if (t.isPrivate) {
            try { repo.inviteCode(tournamentId) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { null }
        } else null
        val mods = try { repo.moderators(tournamentId) } catch (ex: CancellationException) { throw ex } catch (_: Exception) { emptyList() }
        val own = try { livekitRepo.status().configured } catch (ex: CancellationException) { throw ex } catch (_: Exception) { false }
        _ui.update { it.copy(requests = reqs, inviteCode = code, moderators = mods, usesOwnLivekit = own) }
    }

    fun addReferee(query: String) {
        if (query.isBlank()) {
            _ui.update { it.copy(error = "Qor username-ka referee-ga.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                val name = repo.addModerator(tournamentId, query.trim())
                _ui.update { it.copy(acting = false, info = "$name waa referee hadda.") }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = com.egerony.app.feature.organizer.organizerError(ex)) }
            }
        }
    }

    fun removeReferee(userId: String) = act("Referee-ga waa laga saaray.") { repo.removeModerator(tournamentId, userId) }

    fun setRegistrationClosed(closed: Boolean) =
        act(if (closed) "Diiwaan gelinta waa la xiray." else "Diiwaan gelinta waa la furay.") {
            repo.setRegistrationClosed(tournamentId, closed)
        }

    fun respond(requestId: String, accept: Boolean) =
        act(if (accept) "Waa la aqbalay." else "Waa la diiday.") { repo.respondRequest(requestId, accept) }

    fun setPrivate(makePrivate: Boolean) =
        act(if (makePrivate) "Tartanku hadda waa Private: link-ga ayaa loo diraa." else "Tartanku hadda waa Public.") {
            repo.setVisibility(tournamentId, makePrivate)
        }

    fun leave() = act("Waad ka baxday tartanka.") { repo.leave(tournamentId) }

    /** Referee / Owner: start the tournament now (2 players). Opens the LIVE match when done. */
    fun startNow() {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                val matchId = repo.startNow(tournamentId)
                _ui.update { it.copy(acting = false, startedMatchId = matchId) }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Organizer-referee / staff: start the whole bracket, all round-1 matches go LIVE together. */
    fun startAll() {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                val n = repo.organizerStart(tournamentId)
                _ui.update {
                    it.copy(
                        acting = false,
                        info = if (n > 0) "Tartanka wuu bilowday: $n ciyaar ayaa LIVE ah." else NOT_ENOUGH_REFEREES
                    )
                }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Organizer-referee / staff: next matchday (every READY match) goes LIVE together. */
    fun startReady() {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                val readyBefore = _ui.value.bracket.count { m -> m.status == "ready" && !m.isBye && m.homeName != null && m.awayName != null }
                val n = repo.organizerStartReady(tournamentId)
                _ui.update {
                    it.copy(
                        acting = false,
                        info = when {
                            n > 0 -> "$n ciyaar ayaa LIVE noqotay."
                            readyBefore > 0 -> NOT_ENOUGH_REFEREES
                            else -> "Ciyaar diyaar ah ma jirto."
                        }
                    )
                }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = com.egerony.app.feature.organizer.organizerError(ex)) }
            }
        }
    }

    /** Organizer: choose the referee of one match (null = automatic). */
    fun setReferee(matchId: String, refereeId: String?) =
        act("Referee waa la magacaabay.") { repo.setMatchReferee(matchId, refereeId) }

    fun consumeStarted() = _ui.update { it.copy(startedMatchId = null) }

    private fun act(successMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                block()
                _ui.update { it.copy(acting = false, info = successMessage) }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        const val ARG = "tournamentId"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                TournamentDetailViewModel(
                    tournamentId = handle.get<String>(ARG).orEmpty(),
                    repo = app.container.tournamentRepository,
                    sportRepo = app.container.sportRepository,
                    accountRepo = app.container.gameAccountRepository,
                    profileRepo = app.container.profileRepository,
                    liveRepo = app.container.liveRepository,
                    livekitRepo = app.container.livekitRepository
                )
            }
        }
    }
}


private const val NOT_ENOUGH_REFEREES =
    "Referee-yo kuma filna: kulamada waa diyaar laakiin ma bilaabmin (isku mar waxaa loo baahan yahay referee kala duwan kulan walba). " +
        "Ku dar Referee-yo (Referee-yada tartanka) ama magacaab kulan walba, kadibna taabo \"Bilow ciyaaraha diyaar ah\"."
