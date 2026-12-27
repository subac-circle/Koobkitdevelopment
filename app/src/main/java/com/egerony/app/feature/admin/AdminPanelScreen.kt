package com.egerony.app.feature.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.timeAgoSo
import com.egerony.app.data.profile.ActivityUser
import com.egerony.app.data.profile.UserActivity

/** Menu > Admin panel (owner only). Everything the owner manages is here, not in "Beddel profile". */
@Composable
fun AdminPanelScreen(
    onBack: () -> Unit,
    onOpenReferee: () -> Unit,
    onCreateTournament: () -> Unit,
    onManageTournaments: () -> Unit,
    onManageUsers: () -> Unit,
    onManageTeams: () -> Unit,
    onManageOrders: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        MainTopBar(title = "Admin panel", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserActivitySection()
            Text("Maamul", color = EgTextMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            WideOutlinedButton(text = "\uD83C\uDFBD Referee panel", onClick = onOpenReferee)
            WideButton(text = "\uD83C\uDFC6 Create tournament", onClick = onCreateTournament)
            WideOutlinedButton(text = "\uD83D\uDCCB Maaree tartamada", onClick = onManageTournaments)
            WideOutlinedButton(text = "\uD83D\uDC65 Users & Role", onClick = onManageUsers)
            WideOutlinedButton(text = "\u26BD Koox Sports", onClick = onManageTeams)
            WideOutlinedButton(text = "\uD83D\uDCB5 Dalabyada lacagta", onClick = onManageOrders)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Live numbers (refreshed every 10 s): users in the app now, inactive users, seen today, total. Tap a number to see who. */
@Composable
fun UserActivitySection() {
    val repo = (LocalContext.current.applicationContext as KoobkitApplication).container.profileRepository
    var a by remember { mutableStateOf<UserActivity?>(null) }
    var failed by remember { mutableStateOf(false) }
    var listKind by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    PollEffect(intervalMs = 10_000L) { tick++ }
    LaunchedEffect(tick) {
        try { a = repo.userActivity(); failed = false } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    KkCard(glow = true) {
        Text("\uD83D\uDCCA Isticmaalayaasha", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        val x = a
        if (x == null) {
            Text(if (failed) "Lama soo heli karo." else "...", color = EgTextMuted, modifier = Modifier.padding(top = 6.dp))
        } else {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActivityBox("\uD83D\uDFE2 Active hadda", x.online, EgGreen, Modifier.weight(1f)) { listKind = "online" }
                ActivityBox("\u26AA Unactive", x.inactive, EgTextMuted, Modifier.weight(1f)) { listKind = "inactive" }
            }
            Text(
                "Maanta (24 saac): ${x.today}   \u2022   Guud ahaan: ${x.total}",
                color = EgTextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )
            Text("Active = app-ka ku jira 3 daqiiqo ee u dambeeyay.", color = EgTextMuted, fontSize = 11.sp)
        }
    }
    listKind?.let { k ->
        ActivityListDialog(kind = k, onDismiss = { listKind = null })
    }
}

@Composable
private fun ActivityBox(label: String, n: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(n.toString(), color = color, fontSize = 34.sp, fontWeight = FontWeight.Black)
        Text(label, color = EgTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ActivityListDialog(kind: String, onDismiss: () -> Unit) {
    val repo = (LocalContext.current.applicationContext as KoobkitApplication).container.profileRepository
    var items by remember(kind) { mutableStateOf<List<ActivityUser>?>(null) }
    var failed by remember(kind) { mutableStateOf(false) }
    LaunchedEffect(kind) {
        try { items = repo.userActivityList(kind) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EgSurface,
        title = { Text(if (kind == "online") "\uD83D\uDFE2 Active hadda" else "\u26AA Unactive", color = EgTextPrimary) },
        text = {
            val list = items
            when {
                failed -> Text("Lama soo heli karo.", color = EgLiveRed)
                list == null -> Text("...", color = EgTextMuted)
                list.isEmpty() -> Text("Ma jiro.", color = EgTextMuted)
                else -> LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list, key = { it.id }) { u ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AvatarImage(u.avatarUrl, u.name, 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(u.name, color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(
                                    (u.username?.let { "@$it \u2022 " } ?: "") + (u.lastSeenAt?.let { timeAgoSo(it) } ?: "weligiis lama arkin"),
                                    color = EgTextMuted, fontSize = 12.sp, maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xidh", color = EgGreen) } }
    )
}
