package com.egerony.app.feature.sport

import com.egerony.app.data.model.SportPlayer

/** A spot on the pitch as fractions: x 0..1 left to right, y 0..1 from own goal (top) to the far end. */
data class Pt(val x: Float, val y: Float)

val sportFormations: List<String> =
    listOf("4-4-2", "4-3-3", "4-2-3-1", "3-5-2", "3-4-3", "5-3-2", "4-1-4-1")

const val MAX_STARTERS = 11

private fun depthOf(pos: String): Int = when (pos) {
    "GK" -> 0
    "CB", "LB", "RB" -> 1
    "CDM" -> 2
    "CM", "LM", "RM" -> 3
    "CAM" -> 4
    "LW", "RW" -> 5
    else -> 6 // CF, ST
}

private fun lateralOf(pos: String): Int = when (pos) {
    "LB", "LM", "LW" -> -1
    "RB", "RM", "RW" -> 1
    else -> 0
}

/** Where a substitute first appears on the pitch (the coach then drags them where needed). */
fun defaultY(pos: String): Float = when (depthOf(pos)) {
    0 -> 0.08f
    1 -> 0.28f
    2 -> 0.45f
    3 -> 0.55f
    4 -> 0.65f
    5 -> 0.78f
    else -> 0.88f
}

/** Used when the coach has not saved a lineup yet: one goalkeeper first, then the listed order. */
fun defaultStarters(players: List<SportPlayer>): List<SportPlayer> {
    val gk = players.firstOrNull { it.position == "GK" }
    val rest = players.filter { it.id != gk?.id && it.position != "GK" }
    return (listOfNotNull(gk) + rest).take(MAX_STARTERS)
}

/** Spreads [starters] over the rows of [formation] (goalkeeper row first), back to front. */
fun autoLayout(starters: List<SportPlayer>, formation: String): Map<String, Pt> {
    val rows = listOf(1) + formation.split("-").mapNotNull { it.toIntOrNull() }
    val sorted = starters.sortedWith(compareBy({ depthOf(it.position) }, { lateralOf(it.position) }))
    val result = LinkedHashMap<String, Pt>()
    var idx = 0
    rows.forEachIndexed { r, n ->
        val y = if (r == 0) 0.08f else 0.28f + 0.60f * (r - 1) / maxOf(1, rows.size - 2)
        val rowPlayers = sorted.drop(idx).take(n).sortedBy { lateralOf(it.position) }
        idx += n
        rowPlayers.forEachIndexed { k, p -> result[p.id] = Pt((k + 1f) / (rowPlayers.size + 1f), y) }
    }
    // Safety: anybody left over (odd formation) goes on the last line.
    val leftover = sorted.drop(idx)
    leftover.forEachIndexed { k, p -> result[p.id] = Pt((k + 1f) / (leftover.size + 1f), 0.92f) }
    return result
}
