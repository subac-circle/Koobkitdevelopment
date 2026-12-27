package com.egerony.app.data.model

/**
 * Which live source a match uses (same rule as the server's live_mode_of()).
 *  - PHYSICAL_SPORT_CAMERA: camera of the real field (no screen share).
 *  - ESPORTS_SCREEN_SHARE: the player's game screen + microphone (no camera).
 */
enum class LiveSourceMode(val dbValue: String) {
    PHYSICAL_SPORT_CAMERA("physical_sport_camera"),
    ESPORTS_SCREEN_SHARE("esports_screen_share");

    companion object {
        fun fromDb(value: String?): LiveSourceMode? = entries.firstOrNull { it.dbValue == value }
    }
}

/** Server answer for one match: mode, and what THIS user may do. */
data class LiveMatchInfo(
    val mode: LiveSourceMode,
    val canBroadcast: Boolean,
    val canAssign: Boolean,
    val cameraUsername: String?
)
