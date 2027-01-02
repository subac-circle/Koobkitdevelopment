package com.egerony.app.feature.chat

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.theme.ThemeState
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.call.CallLogEntry
import com.egerony.app.data.call.CallRepository
import com.egerony.app.data.model.ChatListItem
import com.egerony.app.data.profile.Profile
import com.egerony.app.feature.call.rememberCallLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class ChatTab(val label: String) { CHATS("Chats"), STATUS("Status"), CALLS("Calls"), SETTINGS("Settings") }

private val BarBg: Color get() = if (ThemeState.isDark) Color(0xFF071D42) else EgSurface
private val PillGreen: Color get() = if (ThemeState.isDark) Color(0xFF123272) else Color(0xFFFBE8A6)

/**
 * Menu > Chat: the chat section with its own bottom navigation (Chats, Status, Calls, Settings).
 * The rest of the app (Home, Tournaments, Live ...) keeps its own tabs; Back leaves this section.
 */
@Composable
fun ChatHomeScreen(
    onBack: () -> Unit,
    onOpenChat: (ChatListItem) -> Unit,
    onOpenConversation: (String) -> Unit,
    onNewChat: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenContact: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenStatusCompose: () -> Unit,
    onOpenStatus: (String) -> Unit,
    onOpenRequests: () -> Unit = {},
    modifier: Modifier = Modifier,
    chatsViewModel: ChatListViewModel = viewModel(factory = ChatListViewModel.Factory)
) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = ChatTab.entries[tabIndex.coerceIn(0, ChatTab.entries.size - 1)]
    val chats by chatsViewModel.state.collectAsStateWithLifecycle()
    val unreadChats = chats.data.orEmpty().count { it.unread > 0 }

    // Back from another tab goes to Chats first; from Chats it leaves the section.
    BackHandler(enabled = tab != ChatTab.CHATS) { tabIndex = ChatTab.CHATS.ordinal }

    Column(modifier = modifier.fillMaxSize()) {
        // the app already has a bottom bar (Chat is one of its tabs), so Chats / Status / Calls / Settings sit on top
        ChatTopTabs(selected = tab, chatsBadge = unreadChats, onSelect = { tabIndex = it.ordinal })
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                ChatTab.CHATS -> ChatsTab(
                    viewModel = chatsViewModel,
                    onBack = onBack,
                    onOpenChat = onOpenChat,
                    onNewChat = onNewChat,
                    onNewGroup = onNewGroup,
                    onOpenSettings = { tabIndex = ChatTab.SETTINGS.ordinal },
                    onOpenRequests = onOpenRequests,
                    onOpenConversation = onOpenConversation
                )
                ChatTab.STATUS -> StatusTab(
                    onBack = { tabIndex = ChatTab.CHATS.ordinal },
                    onCompose = onOpenStatusCompose,
                    onOpen = onOpenStatus
                )
                ChatTab.CALLS -> CallsTab(
                    onBack = { tabIndex = ChatTab.CHATS.ordinal },
                    onOpenConversation = onOpenConversation
                )
                ChatTab.SETTINGS -> ChatSettingsTab(
                    onBack = { tabIndex = ChatTab.CHATS.ordinal },
                    onOpenAccount = onOpenAccount,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenContact = onOpenContact,
                    onOpenAbout = onOpenAbout
                )
            }
        }
    }
}

/** Chats | Status | Calls | Settings as a slim tab strip at the top of the Chat tab. */
@Composable
private fun ChatTopTabs(selected: ChatTab, chatsBadge: Int, onSelect: (ChatTab) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().background(BarBg)) {
        ChatTab.entries.forEach { t ->
            val on = selected == t
            Column(
                modifier = Modifier.weight(1f).clickable { onSelect(t) }.padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = t.label,
                        fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) EgGreen else EgTextPrimary,
                        maxLines = 1
                    )
                    if (t == ChatTab.CHATS && chatsBadge > 0) {
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                .clip(CircleShape)
                                .background(EgGreen)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (chatsBadge > 99) "99+" else chatsBadge.toString(),
                                color = EgOnGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(if (on) EgGreen else androidx.compose.ui.graphics.Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun ChatBottomBar(selected: ChatTab, chatsBadge: Int, onSelect: (ChatTab) -> Unit) {
    NavigationBar(containerColor = BarBg) {
        ChatTab.entries.forEach { t ->
            NavigationBarItem(
                selected = selected == t,
                onClick = { onSelect(t) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (t == ChatTab.CHATS && chatsBadge > 0) {
                                Badge(containerColor = EgGreen, contentColor = EgOnGreen) {
                                    Text(if (chatsBadge > 99) "99+" else chatsBadge.toString())
                                }
                            }
                        }
                    ) {
                        when (t) {
                            ChatTab.CHATS -> Icon(painterResource(R.drawable.ic_nav_chats), t.label)
                            ChatTab.STATUS -> Icon(painterResource(R.drawable.ic_nav_status), t.label)
                            ChatTab.CALLS -> Icon(painterResource(R.drawable.ic_chat_call), t.label)
                            ChatTab.SETTINGS -> Icon(Icons.Filled.Settings, t.label)
                        }
                    }
                },
                label = { Text(t.label, fontSize = 12.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = if (ThemeState.isDark) Color.White else EgTextPrimary,
                    selectedTextColor = EgGreen,
                    indicatorColor = PillGreen,
                    unselectedIconColor = EgTextPrimary,
                    unselectedTextColor = EgTextPrimary
                )
            )
        }
    }
}

@Composable
internal fun TabHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = EgTextPrimary)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = EgTextPrimary
        )
    }
}

// ================================================================== Calls

class CallsViewModel(private val repo: CallRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<CallLogEntry>>(loading = true))
    val state: StateFlow<Loadable<List<CallLogEntry>>> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.callLog() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                CallsViewModel(app.container.callRepository)
            }
        }
    }
}

/** My finished calls (from the server), newest first. The phone / camera icon calls that person again. */
@Composable
private fun CallsTab(
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    viewModel: CallsViewModel = viewModel(factory = CallsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refresh()
            delay(15_000)
        }
    }
    val startCall = rememberCallLauncher()
    val data = state.data
    Column(modifier = Modifier.fillMaxSize()) {
        TabHeader("Calls", onBack)
        Text(
            text = "Recent",
            color = EgTextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
        )
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (data.isEmpty()) {
                item {
                    Box(Modifier.padding(16.dp)) {
                        EmptyHint("Weli wicitaan ma jiro. Fur chat-ka qof oo taabo \uD83D\uDCDE ama \uD83C\uDFA5 si aad ugu wacdo.")
                    }
                }
            } else {
                items(data, key = { it.id }, contentType = { "call" }) { c ->
                    CallRow(
                        c = c,
                        onOpen = { onOpenConversation(c.conversationId) },
                        onCall = { video -> startCall(c.conversationId, video, c.peerName, c.peerAvatar) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallRow(c: CallLogEntry, onOpen: () -> Unit, onCall: (Boolean) -> Unit) {
    // an incoming call that was not answered is shown red ("missed")
    val failed = c.status == "missed" || c.status == "declined" || c.status == "cancelled"
    val missedByMe = failed && !c.outgoing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(url = c.peerAvatar, name = c.peerName, size = 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = c.peerName,
                color = if (missedByMe) EgLiveRed else EgTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (c.outgoing) "\u2197" else "\u2199",
                    color = if (missedByMe) EgLiveRed else EgGreen,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Text(text = callWhen(c), color = EgTextMuted, fontSize = 14.sp, maxLines = 1)
            }
        }
        IconButton(onClick = { onCall(c.video) }) {
            Icon(
                painterResource(if (c.video) R.drawable.ic_chat_videocam else R.drawable.ic_chat_call),
                contentDescription = if (c.video) "Video call" else "Voice call",
                tint = EgTextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

private val callDayFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
private val callClockFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }

/** "Today, 1:52 PM" + the length (or "Missed" / "Declined" / "No answer"). */
private fun callWhen(c: CallLogEntry): String {
    val at: Instant? = c.createdAt
    val whenText = if (at == null) {
        ""
    } else {
        val zone = ZoneId.systemDefault()
        val d = at.atZone(zone)
        val today = LocalDate.now(zone)
        val day = when (d.toLocalDate()) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> d.format(callDayFmt)
        }
        "$day, ${d.format(callClockFmt)}"
    }
    val result = when {
        c.status == "ended" && c.secs >= 60 -> "${c.secs / 60} min"
        c.status == "ended" && c.secs > 0 -> "${c.secs} sec"
        c.status == "declined" -> if (c.outgoing) "Declined" else "Missed"
        c.status == "missed" || c.status == "cancelled" -> if (c.outgoing) "No answer" else "Missed"
        else -> ""
    }
    return if (result.isEmpty()) whenText else "$whenText \u00B7 $result"
}

// ================================================================== Settings

@Composable
internal fun produceMyProfile() = run {
    val context = LocalContext.current
    produceState<Profile?>(initialValue = null) {
        value = try {
            (context.applicationContext as KoobkitApplication).container.profileRepository.getMyProfile()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
private fun ChatSettingsTab(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenContact: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val me by produceMyProfile()
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { TabHeader("Settings", onBack) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AvatarImage(url = me?.avatarUrl, name = me?.displayName.orEmpty(), size = 132.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = me?.displayName.orEmpty().ifBlank { "Koobkit" },
                    color = EgTextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!me?.username.isNullOrBlank()) {
                    Text("@${me?.username}", color = EgTextMuted, fontSize = 16.sp)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
        item { SettingsRow(Icons.Filled.Person, "Account", "Profile, name, picture", onOpenAccount) }
        item { SettingsRow(Icons.Filled.Notifications, "Notifications", "Choose which alerts you get", onOpenNotificationSettings) }
        item {
            SettingsRow(
                Icons.Filled.Notifications,
                "Fariimaha dhakhso ah (app xiran)",
                "Ogolow Koobkit inuu background-ka ka shaqeeyo si fariimaha iyo wicitaanku u soo gaaraan"
            ) {
                try {
                    val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
                    if (pm.isIgnoringBatteryOptimizations(context.packageName)) {
                        android.widget.Toast.makeText(
                            context,
                            "Waa la oggolaaday. Haddii wali daahaya: Settings > Apps > Koobkit > Battery > Unrestricted, iyo Autostart ON.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                .setData(android.net.Uri.parse("package:" + context.packageName))
                        )
                    }
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            item {
                // Android 14+: the incoming-call screen over the lock screen needs this switch (calls still ring as a heads-up without it)
                val nm = context.getSystemService(android.app.NotificationManager::class.java)
                if (nm != null && !nm.canUseFullScreenIntent()) {
                    SettingsRow(
                        Icons.Filled.Notifications,
                        "Wicitaanka shaashadda oo dhan",
                        "Ogolow in wicitaanku shaashadda oo dhan ka muuqdo marka taleefanku xiran yahay"
                    ) {
                        try {
                            context.startActivity(
                                Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                                    .setData(android.net.Uri.parse("package:" + context.packageName))
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
        item { SettingsRow(Icons.Filled.Info, "Help and feedback", "Contact us", onOpenContact) }
        item { SettingsRow(Icons.Filled.Info, "About Koobkit", "Version and what is new", onOpenAbout) }
        item {
            SettingsRow(Icons.Filled.Share, "Invite a friend", "Share Koobkit") {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Ku soo biir Koobkit! Chat, wicitaan iyo ciyaaro live.")
                context.startActivity(Intent.createChooser(send, "Invite a friend"))
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = EgTextPrimary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = EgTextMuted, fontSize = 14.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = EgTextMuted)
    }
}
