package com.egerony.app.core.nav

import com.egerony.app.core.i18n.t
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage

/** What the Menu header shows about me. Everything is real (profile + my finished matches). */
data class DrawerUser(
    val name: String = "",
    val username: String = "",
    val koobId: String = "",
    val avatarUrl: String? = null,
    val played: Int = 0,
    val wins: Int = 0,
    val winRate: Int = 0,
    val isOwner: Boolean = false
)

/** The Menu: opened with the three-line button, slides in from the left. Black + gold. */
@Composable
fun AppDrawer(
    user: DrawerUser,
    onEditProfile: () -> Unit,
    onSoon: (String) -> Unit,
    onSignOut: () -> Unit = {}
) {
    ModalDrawerSheet(drawerContainerColor = EgBackground) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.clickable(onClick = onEditProfile)) {
                    AvatarImage(user.avatarUrl, user.name.ifBlank { "K" }, 84.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(EgBackground)
                            .border(1.dp, EgGoldBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("\uD83D\uDCF7", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        user.name.ifBlank { "KoobKit" },
                        color = EgTextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    if (user.username.isNotBlank()) Text("@${user.username}", color = EgTextMuted, fontSize = 15.sp, maxLines = 1)
                    if (user.koobId.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "ID  ${user.koobId}",
                            color = EgGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, EgGreen, RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
                    .background(EgSurface)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DrawerStat("\uD83C\uDFAE", user.played.toString(), "Ciyaaray", Modifier.weight(1f))
                DrawerStat("\uD83C\uDFC6", user.wins.toString(), "Guulo", Modifier.weight(1f))
                DrawerStat("\uD83D\uDCC8", "${user.winRate}%", "Win Rate", Modifier.weight(1f))
            }

            if (user.isOwner) {
                DrawerGroup("\uD83D\uDEE1\uFE0F", "Admin") {
                    DrawerRow("\uD83D\uDEE1\uFE0F", "Admin panel", last = true) { onSoon("adminpanel") }
                }
            }
            DrawerGroup("\uD83C\uDFAE", "Abaabule") {
                DrawerRow("\uD83C\uDFC6", "Samee tartan") { onSoon("organize") }
                DrawerRow("\uD83D\uDCC5", "Tartamadayda") { onSoon("mytournaments") }
                DrawerRow("\uD83D\uDD17", "Link (casuumaad)") { onSoon("invite") }
                DrawerRow("\u2B50", "Koobkit Plus") { onSoon("plus") }
                DrawerRow("\u26A1", "Quick Match") { onSoon("quickmatch") }
                DrawerRow("\uD83C\uDFC5", "Leaderboard") { onSoon("leaderboard") }
                DrawerRow("\uD83D\uDCE1", "LiveKit-kaaga", last = true) { onSoon("livekit") }
            }
            DrawerGroup("\uD83D\uDFE8", "Kale") {
                DrawerRow("\uD83D\uDCE1", "Live Sports") { onSoon("livesports") }
                DrawerRow("\uD83D\uDDD3\uFE0F", "Matches") { onSoon("matches") }
                DrawerRow("\u26A0\uFE0F", "Cabashooyin") { onSoon("disputes") }
                DrawerRow("\u2699\uFE0F", "Settings") { onSoon("settings") }
                DrawerRow("\u2139\uFE0F", "About") { onSoon("about") }
                DrawerRow("\uD83D\uDC1E", "Report an Issue") { onSoon("report") }
                DrawerRow("\uD83D\uDCDE", "Contact", last = true) { onSoon("contact") }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, EgOutline, RoundedCornerShape(22.dp))
                    .background(EgSurface)
            ) {
                DrawerRow("\uD83D\uDEAA", "Ka bax (Sign out)", last = true, onClick = onSignOut)
            }

            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = EgGreen, fontWeight = FontWeight.Bold)) { append("KoobKit \u2013 Compete, Win, Rank") }
                },
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
                    .padding(vertical = 16.dp)
            )
        }
    }
}

@Composable
private fun DrawerStat(emoji: String, value: String, label: String, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$emoji  $value", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label.t(), color = EgTextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun DrawerGroup(emoji: String, title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
            .background(EgSurface)
    ) {
        Row(modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 22.sp)
            Spacer(Modifier.width(12.dp))
            Text(title.t(), color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun DrawerRow(emoji: String, label: String, last: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji, fontSize = 22.sp, modifier = Modifier.width(34.dp))
        Spacer(Modifier.width(10.dp))
        Text(label.t(), color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text("\u203A", color = EgTextPrimary, fontSize = 22.sp)
    }
    if (!last) HorizontalDivider(color = EgOutline, modifier = Modifier.padding(horizontal = 16.dp))
}
