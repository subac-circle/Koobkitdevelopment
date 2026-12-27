package com.egerony.app.data.model

val sportPositions: List<String> =
    listOf("GK", "CB", "LB", "RB", "CDM", "CM", "CAM", "LM", "RM", "LW", "RW", "CF", "ST")

/** [x]/[y] are 0..1 fractions of the pitch (y = 0 is the own goal); null means bench / not placed yet. */
data class SportPlayer(
    val id: String,
    val name: String,
    val position: String,
    val isCaptain: Boolean,
    val x: Float? = null,
    val y: Float? = null,
    /** Linked app account, if the coach entered one. */
    val username: String? = null
)

data class SportTeam(
    val id: String,
    val name: String,
    val coachName: String,
    val coachPhone: String,
    val players: List<SportPlayer>,
    val formation: String = "4-4-2",
    val ownerId: String = ""
)

data class PlayerInput(
    val fullName: String,
    val position: String,
    val isCaptain: Boolean,
    val username: String = ""
)
