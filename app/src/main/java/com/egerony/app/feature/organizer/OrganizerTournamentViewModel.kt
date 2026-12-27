package com.egerony.app.feature.organizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The games an ordinary user can organize (Sports needs registered teams: owner only). */
val ORGANIZER_GAMES: List<Game> = listOf(Game.EFOOTBALL, Game.FC_MOBILE, Game.PUBG, Game.FREE_FIRE)

data class OrganizerUi(
    val loading: Boolean = false,
    val submitting: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
    /** Edit mode only: the tournament to fill the form with. */
    val existing: Tournament? = null,
    /** Create mode: no LiveKit saved yet, so the server will refuse (admin / referee accounts are exempt). */
    val needsLivekit: Boolean = false
)

/** Somali sentences for the answers of the organizer_* functions (the database says them in English). */
internal fun organizerError(ex: Throwable): String {
    val msg = (ex.message ?: "").lowercase()
    return when {
        "account too new" in msg -> "Akoonkaagu weli waa cusub yahay. Sug 1 saac kadibna samee tartan."
        "too many open tournaments" in msg -> "Waxaad leedahay 3 tartan oo furan. Jooji mid ama sug inuu dhammaado."
        "daily limit" in msg -> "Maanta tartan badan ayaad sameysay (ugu badnaan 5 24 saac gudahood). Berri isku day."
        "invalid size" in msg -> "Tirada ciyaartoyda waa inay noqotaa 2 ilaa 100 (iyo ugu yaraan tirada hadda ku jirta)."
        "invalid game" in msg -> "Ciyaartan lama abaabuli karo."
        "invalid name" in msg -> "Magaca tartanka waa inuu noqdaa 2 ilaa 80 xaraf."
        "invalid match format" in msg -> "Match format-ku waa khalad."
        "invalid region" in msg -> "Region-ku waa inuu noqdaa 2 ilaa 40 xaraf."
        "invalid format" in msg -> "Nooca tartanka waa khalad."
        "groups need at least 8" in msg -> "Round Robin + Knockout wuxuu u baahan yahay ugu yaraan 8 ciyaartoy."
        "referee busy" in msg -> "Referee-kan kulan kale ayuu ku jiraa wareeggan. Isku mar waxaa loo baahan yahay referee kala duwan; dooro mid kale."
        "not a referee" in msg -> "Qofkan ma aha referee-ka tartankan. Marka hore ku dar Referee-yada tartanka."
        "match not editable" in msg -> "Kulankan hadda referee-giisa lama beddeli karo."
        "match still live" in msg -> "Kulan ayaa hadda LIVE ah. Marka uu dhammaado ayaad kan xiga bilaabi kartaa."
        "tournament not ongoing" in msg -> "Tartanku weli ma socdo."
        "text too long" in msg -> "Qoraal ayaa aad u dheer."
        "tournament not open" in msg -> "Tartanka hadda lama beddeli karo (kaliya marka uu furan yahay)."
        "tournament cannot be stopped" in msg -> "Tartankan lama joojin karo."
        "tournament not found" in msg -> "Tartanka lama helin."
        "livekit required" in msg -> "Marka hore geli LiveKit-kaaga (Menu > LiveKit-kaaga), kadibna samee tartanka."
        "registration closed" in msg -> "Diiwaan gelintu waa xiran tahay."
        "user not found" in msg -> "Username-kaas lama helin. Hubi inuu sax yahay."
        "several users match" in msg -> "Dad badan ayaa magacaas wadaaga; isticmaal @username-kiisa."
        "cannot add yourself" in msg -> "Naftaada ma ku darin kartid; adigu waxaad horey u tahay abaabule."
        "too many moderators" in msg -> "Ugu badnaan 5 referee ayaa la ogol yahay."
        "forbidden" in msg -> "Kaliya abaabulaha tartanka ayaa wax ka beddeli kara."
        else -> ex.toUserMessage()
    }
}

class OrganizerTournamentViewModel(
    private val repo: TournamentRepository,
    private val editId: String?,
    private val livekitRepo: com.egerony.app.data.livekit.LivekitRepository
) : ViewModel() {

    private val _ui = MutableStateFlow(OrganizerUi(loading = editId != null))
    val ui: StateFlow<OrganizerUi> = _ui.asStateFlow()

    init {
        if (editId == null) {
            viewModelScope.launch {
                try {
                    if (!livekitRepo.status().configured) _ui.update { it.copy(needsLivekit = true) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    // the server still decides
                }
            }
        }
        if (editId != null) {
            viewModelScope.launch {
                try {
                    _ui.update { it.copy(loading = false, existing = repo.get(editId)) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    _ui.update { it.copy(loading = false, error = organizerError(ex)) }
                }
            }
        }
    }

    fun submit(
        game: Game, name: String, countText: String, details: TournamentDetailsInput, iAmReferee: Boolean,
        isPrivate: Boolean = false, format: String = "knockout", legs: Int = 1, requiresApproval: Boolean = true
    ) {
        val n = name.trim()
        val count = countText.trim().toIntOrNull()
        if (n.length !in 2..80) {
            _ui.update { it.copy(error = "Magaca tartanka waa inuu noqdaa 2 ilaa 80 xaraf.") }
            return
        }
        if (count == null || count !in 2..100) {
            _ui.update { it.copy(error = "Tirada ciyaartoyda waa inay noqotaa 2 ilaa 100.") }
            return
        }
        if (format == "groups_knockout" && count < 8) {
            _ui.update { it.copy(error = "Round Robin + Knockout wuxuu u baahan yahay ugu yaraan 8 ciyaartoy.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(submitting = true, error = null) }
            try {
                if (editId == null) repo.organizerCreate(game, n, count, details, iAmReferee, isPrivate, format, legs, requiresApproval)
                else repo.organizerUpdate(editId, n, count, details, iAmReferee)
                _ui.update { it.copy(submitting = false, done = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update {
                    it.copy(
                        submitting = false, error = organizerError(ex),
                        needsLivekit = it.needsLivekit || "livekit required" in (ex.message ?: "").lowercase()
                    )
                }
            }
        }
    }

    companion object {
        fun factory(editId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                OrganizerTournamentViewModel(app.container.tournamentRepository, editId, app.container.livekitRepository)
            }
        }
    }
}
