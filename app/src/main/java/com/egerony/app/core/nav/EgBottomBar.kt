package com.egerony.app.core.nav

import com.egerony.app.core.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGoldSoft
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted

private data class BottomItem(
    val route: String,
    val label: String,
    val vector: ImageVector? = null,
    val drawableRes: Int? = null
)

private val bottomItems = listOf(
    BottomItem(Routes.HOME, "Home", vector = Icons.Filled.Home),
    BottomItem(Routes.TOURNAMENTS, "Tournaments", drawableRes = R.drawable.ic_trophy),
    BottomItem(Routes.LIVE, "Live", drawableRes = R.drawable.ic_live),
    BottomItem(Routes.CHATS, "Chat", drawableRes = R.drawable.ic_nav_chats),
    BottomItem(Routes.PROFILE, "Profile", vector = Icons.Filled.Person)
)

/**
 * Black + gold floating bar (design reference). The selected tab: gold icon + gold label inside a soft gold pill
 * with a thin gold border and a short gold line on top. Others: soft white. Light haptic tick on every tap.
 */
@Composable
fun EgBottomBar(currentRoute: String?, onSelect: (String) -> Unit) {
    val barShape = RoundedCornerShape(30.dp)
    val pillShape = RoundedCornerShape(24.dp)
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(barShape)
                .background(EgSurface)
                .border(1.dp, EgGoldBorder, barShape)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            bottomItems.forEach { item ->
                val selected = currentRoute == item.route
                val tint = if (selected) EgGreen else EgTextPrimary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .then(
                            if (selected) Modifier
                                .background(EgGoldSoft)
                                .border(1.dp, EgGoldBorder, pillShape)
                            else Modifier
                        )
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(item.route)
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (item.vector != null) {
                        Icon(imageVector = item.vector, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                    } else if (item.drawableRes != null) {
                        Icon(painter = painterResource(item.drawableRes), contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                    }
                    Text(
                        text = item.label.t(),
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
