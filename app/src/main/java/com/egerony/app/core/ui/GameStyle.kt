package com.egerony.app.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.egerony.app.R
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgCoral
import com.egerony.app.core.theme.GameEfootball
import com.egerony.app.core.theme.GameFcMobile
import com.egerony.app.core.theme.GameFreeFire
import com.egerony.app.core.theme.GamePubg
import com.egerony.app.core.theme.GameSport
import com.egerony.app.data.model.Game

fun Game.accent(): Color = when (this) {
    Game.EFOOTBALL -> GameEfootball
    Game.PUBG -> GamePubg
    Game.FREE_FIRE -> GameFreeFire
    Game.FC_MOBILE -> GameFcMobile
    Game.SPORT -> GameSport
}

/** The card gradient runs from purple to this colour: red for the battle-royale games, blue for the rest. */
fun Game.cardEnd(): Color = when (this) {
    Game.PUBG, Game.FREE_FIRE -> EgCoral
    else -> EgAccent
}

/** Logo shown for each game (res/drawable-nodpi). */
@DrawableRes
fun Game.iconRes(): Int = when (this) {
    Game.EFOOTBALL -> R.drawable.efootball_icon
    Game.FC_MOBILE -> R.drawable.fc_mobile_icon
    Game.PUBG -> R.drawable.pubg_icon
    Game.FREE_FIRE -> R.drawable.free_fire_icon
    Game.SPORT -> R.drawable.sports_icon
}

/** Z7: the tournament thumbnail of each game (res/drawable-nodpi/game_*.webp); Sport keeps its icon. */
@DrawableRes
fun Game.thumbRes(): Int = when (this) {
    Game.EFOOTBALL -> R.drawable.game_efootball
    Game.FC_MOBILE -> R.drawable.game_fcmobile
    Game.PUBG -> R.drawable.game_pubg
    Game.FREE_FIRE -> R.drawable.game_freefire
    Game.SPORT -> R.drawable.sports_icon
}
