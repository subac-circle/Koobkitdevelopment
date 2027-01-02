package com.egerony.app.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.egerony.app.data.call.GroupCallInfo
import com.egerony.app.data.call.GroupPhase
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import com.egerony.app.R
import com.egerony.app.core.theme.EgLiveRed
import kotlin.random.Random
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import java.io.File
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.theme.ThemeState
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.ChatMember
import com.egerony.app.data.model.ChatMessage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SeenBlue = Color(0xFF53BDEB)

// ---- chat design (dark + neon green) ----
private val HeaderBg: Color get() = if (ThemeState.isDark) Color(0xFF071D42) else EgSurface
private val HeaderLine: Color get() = if (ThemeState.isDark) Color(0x55FFC91A) else EgOutline
private val MineBrush = Brush.verticalGradient(listOf(Color(0xFF5C4500), Color(0xFF3E2F00)))
private val MineBorder = Color(0x99FFC91A)
private val TheirBubbleBg: Color get() = if (ThemeState.isDark) Color(0xFF082460) else Color.White
private val TheirBorder: Color get() = if (ThemeState.isDark) Color(0xFF1E4A9E) else EgOutline
private val MineMeta = Color(0xFFE8D9A8)
private val InputBg: Color get() = if (ThemeState.isDark) Color(0xFF082460) else Color.White
private val InputBorder: Color get() = if (ThemeState.isDark) Color(0xFF1E4A9E) else EgOutline

/** Private chats (DM) show no avatar beside each message (the header already shows the person); groups do. */
private const val SHOW_AVATAR_IN_DM = false

private class Doodle(val kind: Int, val x: Float, val y: Float, val rot: Float)

/** Dark wallpaper with faint green doodles. Built once per size (drawWithCache), so scrolling stays cheap. */
private fun Modifier.chatWallpaper(): Modifier = this.drawWithCache {
    val cell = 56.dp.toPx()
    val sw = 1.4.dp.toPx()
    val stroke = Stroke(width = sw)
    val r0 = 6.dp.toPx()
    val corner = CornerRadius(3.dp.toPx())
    val dot = 2.dp.toPx()
    val darkMode = ThemeState.isDark
    val ink = if (darkMode) Color(0xFFFFB900).copy(alpha = 0.05f) else Color(0xFFFFB900).copy(alpha = 0.10f)
    val bg = if (darkMode) Brush.verticalGradient(listOf(Color(0xFF071D42), Color(0xFF051530)))
    else Brush.verticalGradient(listOf(Color(0xFFFAF7EF), Color(0xFFF1EBDA)))
    val rnd = Random(11)
    val cols = (size.width / cell).toInt() + 1
    val rows = (size.height / cell).toInt() + 1
    val shapes = ArrayList<Doodle>(cols * rows)
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            shapes.add(
                Doodle(
                    kind = rnd.nextInt(4),
                    x = (c + 0.2f + rnd.nextFloat() * 0.6f) * cell,
                    y = (r + 0.2f + rnd.nextFloat() * 0.6f) * cell,
                    rot = rnd.nextFloat() * 360f
                )
            )
        }
    }
    onDrawBehind {
        drawRect(bg)
        for (d in shapes) {
            val at = Offset(d.x, d.y)
            rotate(d.rot, at) {
                when (d.kind) {
                    0 -> drawCircle(ink, r0, at, style = stroke)
                    1 -> {
                        drawLine(ink, Offset(d.x - r0, d.y), Offset(d.x + r0, d.y), strokeWidth = sw)
                        drawLine(ink, Offset(d.x, d.y - r0), Offset(d.x, d.y + r0), strokeWidth = sw)
                    }
                    2 -> drawRoundRect(
                        ink,
                        topLeft = Offset(d.x - r0, d.y - r0),
                        size = Size(2 * r0, 2 * r0),
                        cornerRadius = corner,
                        style = stroke
                    )
                    else -> drawCircle(ink, dot, at)
                }
            }
        }
    }
}

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Group chat: opens the group info screen (members, add, rename, leave). */
    onOpenGroupInfo: (convId: String) -> Unit = {},
    /** Team chat (Sports > My team > Chat). */
    teamId: String? = null,
    /** Private chat (Menu > Chat). Exactly one of [teamId] / [convId] is given. */
    convId: String? = null,
    viewModel: ChatViewModel = viewModel(
        key = "chat_${teamId ?: convId}",
        factory = ChatViewModel.factory(teamId, convId)
    )
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var actionMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    var selMenu by remember { mutableStateOf(false) }
    var deleteMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var showPins by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.activity.compose.BackHandler(enabled = selected != null) { selected = null }
    var reportMsg by remember { mutableStateOf<ChatMessage?>(null) }
    LaunchedEffect(teamId, convId) { viewModel.load() }
    val context = LocalContext.current

    // ---- calls: the microphone (and camera for video) must be allowed before the call starts ----
    val callManager = remember(context) { (context.applicationContext as com.egerony.app.KoobkitApplication).container.callManager }

    // ---- group voice call: the open call of this group (asked every 5 s), the button to start it, the banner to join it ----
    val groupCalls = remember(context) { (context.applicationContext as com.egerony.app.KoobkitApplication).container.groupCallManager }
    val groupCallRepo = remember(context) { (context.applicationContext as com.egerony.app.KoobkitApplication).container.groupCallRepository }
    val groupUi by groupCalls.ui.collectAsStateWithLifecycle()
    val groupConv = ui.convId
    val openGroupCall by produceState<GroupCallInfo?>(null, groupConv, ui.isGroup) {
        while (ui.isGroup && groupConv != null) {
            value = try {
                groupCallRepo.active(groupConv)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                value
            }
            kotlinx.coroutines.delay(5_000)
        }
        value = null
    }
    var pendingGroup by remember { mutableStateOf<String?>(null) } // "" = start a new call, else the call to join
    fun doGroupCall(callId: String?) {
        val cid = ui.convId ?: return
        if (callId == null) groupCalls.start(cid, ui.title) else groupCalls.join(cid, callId, ui.title)
    }
    val askGroupMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val p = pendingGroup
        pendingGroup = null
        if (p != null) {
            if (granted) doGroupCall(p.ifEmpty { null })
            else Toast.makeText(context, "Ogolaanshaha makarafoonka ayaa loo baahan yahay", Toast.LENGTH_LONG).show()
        }
    }
    fun beginGroupCall(callId: String?) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            doGroupCall(callId)
        } else {
            pendingGroup = callId ?: ""
            askGroupMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    var pendingVideo by remember { mutableStateOf<Boolean?>(null) }
    fun startCall(video: Boolean) {
        val convId = ui.convId ?: return
        val photo = ui.members.firstOrNull { it.userId != ui.myId }?.avatarUrl
        callManager.startOutgoing(convId, video, ui.title, photo)
    }
    val askCallPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val video = pendingVideo
        pendingVideo = null
        if (video != null) {
            if (granted.isNotEmpty() && granted.values.all { it }) {
                startCall(video)
            } else {
                Toast.makeText(context, "Ogolaanshaha makarafoonka/kamaradda ayaa loo baahan yahay", Toast.LENGTH_LONG).show()
            }
        }
    }
    fun beginCall(video: Boolean) {
        val needed = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
        if (needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            startCall(video)
        } else {
            pendingVideo = video
            askCallPermissions.launch(needed)
        }
    }

    Column(modifier = modifier.fillMaxSize().chatWallpaper().imePadding()) {
        // ---- header ----
        val sel = selected
        if (sel != null) {
            val mineSel = sel.senderId == ui.myId
            val pinnedSel = ui.pins.any { it.messageId == sel.id }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HeaderBg)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = EgTextPrimary)
                }
                Text("1", color = EgTextPrimary, fontSize = 20.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = { viewModel.setReply(sel); selected = null }) {
                    Text("\u21A9", color = EgTextPrimary, fontSize = 22.sp)
                }
                IconButton(onClick = { viewModel.toggleStar(sel); selected = null }) {
                    Text(if (sel.id in ui.starred) "\u2605" else "\u2606", color = EgTextPrimary, fontSize = 22.sp)
                }
                IconButton(onClick = { deleteMsg = sel; selected = null }) {
                    Text("\uD83D\uDDD1", color = EgTextPrimary, fontSize = 20.sp)
                }
                IconButton(onClick = {
                    forwardMsg = sel
                    viewModel.loadForwardTargets()
                    selected = null
                }) {
                    Text("\u21AA", color = EgTextPrimary, fontSize = 22.sp)
                }
                Box {
                    IconButton(onClick = { selMenu = true }) {
                        Icon(painterResource(R.drawable.ic_chat_more), "Menu", tint = EgTextPrimary, modifier = Modifier.size(24.dp))
                    }
                    DropdownMenu(expanded = selMenu, onDismissRequest = { selMenu = false }) {
                        if (!sel.body.isNullOrBlank()) {
                            DropdownMenuItem(text = { Text("Copy") }, onClick = {
                                selMenu = false
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(sel.body))
                                selected = null
                            })
                        }
                        DropdownMenuItem(text = { Text(if (pinnedSel) "Unpin" else "Pin") }, onClick = {
                            selMenu = false
                            viewModel.togglePin(sel)
                            selected = null
                        })
                        if (!mineSel) {
                            DropdownMenuItem(text = { Text("Soo sheeg fariinta") }, onClick = {
                                selMenu = false
                                reportMsg = sel
                                selected = null
                            })
                            DropdownMenuItem(text = { Text("Xir qofkan") }, onClick = {
                                selMenu = false
                                viewModel.blockUser(sel.senderId)
                                selected = null
                            })
                        }
                    }
                }
            }
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HeaderBg)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = EgTextPrimary)
            }
            val headerPhoto = if (ui.isDm) ui.members.firstOrNull { it.userId != ui.myId }?.avatarUrl else null
            Avatar(ui.title, 42, headerPhoto)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ui.title.ifBlank { "Chat" },
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary,
                    maxLines = 1
                )
                val sub = if (ui.isDm) ui.subtitle else if (ui.members.isNotEmpty()) "${ui.members.size} xubnood" else ""
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
            }
            if (ui.isGroup && ui.convId != null) {
                IconButton(onClick = { beginGroupCall(null) }) {
                    Icon(painterResource(R.drawable.ic_chat_call), "Wicitaan kooxeed", tint = EgTextPrimary, modifier = Modifier.size(22.dp))
                }
            }
            if (ui.isDm && ui.convId != null) {
                IconButton(onClick = { beginCall(true) }) {
                    Icon(painterResource(R.drawable.ic_chat_videocam), "Video call", tint = EgTextPrimary, modifier = Modifier.size(24.dp))
                }
                IconButton(onClick = { beginCall(false) }) {
                    Icon(painterResource(R.drawable.ic_chat_call), "Voice call", tint = EgTextPrimary, modifier = Modifier.size(22.dp))
                }
            }
            if (ui.convId != null) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(painterResource(R.drawable.ic_chat_more), "Menu", tint = EgTextPrimary, modifier = Modifier.size(24.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        val groupId = ui.convId
                        if (ui.isGroup && groupId != null) {
                            DropdownMenuItem(
                                text = { Text("Macluumaadka kooxda") },
                                onClick = {
                                    menuOpen = false
                                    onOpenGroupInfo(groupId)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Dadka aan xiray") },
                            onClick = {
                                menuOpen = false
                                viewModel.loadBlocked()
                                showBlocked = true
                            }
                        )
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(HeaderLine))

        val topPin = ui.pins.firstOrNull()
        if (topPin != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HeaderBg)
                    .clickable { showPins = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("\uD83D\uDCCC", fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = pinText(topPin),
                    color = EgTextPrimary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (ui.pins.size > 1) Text("${ui.pins.size}", color = EgTextMuted, fontSize = 12.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(HeaderLine))
        }

        val gc = openGroupCall
        if (ui.isGroup && gc != null) {
            val inThis = groupUi.phase != GroupPhase.IDLE && groupUi.callId == gc.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (ThemeState.isDark) Color(0xFF2A2210) else Color(0xFFFBE8A6))
                    .clickable { if (inThis) groupCalls.showScreen() else beginGroupCall(gc.id) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(painterResource(R.drawable.ic_chat_call), null, tint = EgGreen, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wicitaan kooxeed socda", color = EgTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("${gc.participants} qof \u00B7 ${gc.startedByName} ayaa bilaabay", color = EgTextMuted, fontSize = 13.sp)
                }
                Text(if (inThis) "Ku laabo" else "Ku biir", color = EgGreen, fontWeight = FontWeight.Bold)
            }
        }

        // ---- body ----
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val conv = ui.convId
            when {
                conv != null -> MessageList(
                    messages = ui.messages,
                    members = ui.members,
                    myId = ui.myId,
                    isDm = ui.isDm,
                    playingId = ui.playingId,
                    playPos = ui.playPos,
                    playDur = ui.playDur,
                    onLoadOlder = { viewModel.loadOlder() },
                    onTogglePlay = { m -> viewModel.togglePlay(m) },
                    loadFile = { path -> viewModel.mediaFile(path) },
                    onLongPress = { selected = it },
                    onTap = { if (selected != null) selected = if (selected?.id == it.id) null else it },
                    selectedId = selected?.id
                )
                ui.noChat -> NoChat(ui, viewModel)
                else -> LoadingOrError(ui.loading, ui.error, onRetry = viewModel::load)
            }
        }

        // ---- input ----
        if (ui.convId != null) {
            FormMessage(ui.error, ui.info)
            val myRole = ui.members.firstOrNull { it.userId == ui.myId }?.role
            val canPost = !ui.isGroup || !ui.adminsOnlySend || myRole == "owner" || myRole == "admin"
            if (canPost) {
                val rp = ui.replyTo
                if (rp != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(HeaderBg)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pinText(com.egerony.app.data.chat.ChatPin(rp.id, rp.kind, rp.body)),
                            color = EgTextMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.setReply(null) }) { Text("\u2715") }
                    }
                }
                InputBar(ui = ui, viewModel = viewModel)
            } else {
                Text(
                    text = "Kaliya maamulayaasha (admins) ayaa fariin diri kara kooxdan.",
                    color = EgTextMuted,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(HeaderBg)
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                )
            }
        }
    }

    val dm = deleteMsg
    if (dm != null) {
        val mineDel = dm.senderId == ui.myId
        AlertDialog(
            onDismissRequest = { deleteMsg = null },
            title = { Text("Tirtir fariinta?") },
            text = {
                Column {
                    if (mineDel || ui.isCoach) {
                        TextButton(onClick = { viewModel.deleteMessage(dm); deleteMsg = null }) {
                            Text("Tirtir qof walba (for everyone)")
                        }
                    }
                    TextButton(onClick = { viewModel.hideMessage(dm); deleteMsg = null }) { Text("Tirtir aniga (for me)") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { deleteMsg = null }) { Text("Jooji") } }
        )
    }

    val fm = forwardMsg
    if (fm != null) {
        AlertDialog(
            onDismissRequest = { forwardMsg = null; viewModel.closeForward() },
            title = { Text("U dir (forward)") },
            text = {
                Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    val targets = ui.forwardTargets
                    when {
                        fm.body.isNullOrBlank() -> Text("Kaliya fariimaha qoraalka ah ayaa la forward gareyn karaa.", color = EgTextMuted)
                        targets == null -> Text("Waa la raadinayaa...", color = EgTextMuted)
                        targets.isEmpty() -> Text("Chat kale ma jiro.", color = EgTextMuted)
                        else -> targets.forEach { t ->
                            TextButton(onClick = { viewModel.forward(fm, t); forwardMsg = null }) { Text(t.title) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { forwardMsg = null; viewModel.closeForward() }) { Text("Jooji") } }
        )
    }

    if (showPins) {
        AlertDialog(
            onDismissRequest = { showPins = false },
            title = { Text("Fariimaha la pin gareeyay") },
            text = {
                Column {
                    ui.pins.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(pinText(p), color = EgTextPrimary, modifier = Modifier.weight(1f), maxLines = 2)
                            TextButton(onClick = { viewModel.unpin(p.messageId) }) { Text("Unpin") }
                        }
                    }
                    if (ui.pins.isEmpty()) Text("Waa madhan yihiin.", color = EgTextMuted)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showPins = false }) { Text("Xidh") } }
        )
    }

    // ---- long-press actions ----
    val am = actionMsg
    if (am != null) {
        val mine = am.senderId == ui.myId
        val sender = ui.members.firstOrNull { it.userId == am.senderId }
        AlertDialog(
            onDismissRequest = { actionMsg = null },
            title = { Text(if (mine) "Fariintaada" else sender?.name ?: "Fariin") },
            text = {
                Column {
                    if (!mine) {
                        TextButton(onClick = {
                            reportMsg = am
                            actionMsg = null
                        }) { Text("Soo sheeg fariinta") }
                        TextButton(onClick = {
                            viewModel.blockUser(am.senderId)
                            actionMsg = null
                        }) { Text("Xir ${sender?.name ?: "qofkan"}") }
                    }
                    TextButton(onClick = {
                        viewModel.hideMessage(am)
                        actionMsg = null
                    }) { Text("Tirtir aniga (for me)") }
                    if (mine || ui.isCoach) {
                        TextButton(onClick = {
                            viewModel.deleteMessage(am)
                            actionMsg = null
                        }) { Text("Tirtir qof walba (for everyone)", color = Color(0xFFFF3B3B)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { actionMsg = null }) { Text("Jooji") } }
        )
    }

    val rm = reportMsg
    if (rm != null) {
        AlertDialog(
            onDismissRequest = { reportMsg = null },
            title = { Text("Maxaad u soo sheegaysaa?") },
            text = {
                Column {
                    listOf(
                        "spam" to "Spam / xayeysiis",
                        "abuse" to "Caaytan ama dhibaato",
                        "inappropriate" to "Aan habboonayn",
                        "other" to "Kale"
                    ).forEach { (code, label) ->
                        TextButton(onClick = {
                            viewModel.report(rm, code)
                            reportMsg = null
                        }) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { reportMsg = null }) { Text("Jooji") } }
        )
    }

    if (showBlocked) {
        AlertDialog(
            onDismissRequest = { showBlocked = false },
            title = { Text("Dadka aan xiray") },
            text = {
                Column {
                    if (ui.blocked.isEmpty()) {
                        Text("Qof lama xirin.", color = EgTextMuted)
                    }
                    ui.blocked.forEach { b ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = b.name + if (b.username.isNotBlank()) " (@${b.username})" else "",
                                color = EgTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.unblockUser(b.userId) }) { Text("Fur") }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBlocked = false }) { Text("Xidh") } }
        )
    }
}

@Composable
private fun InputBar(ui: ChatUi, viewModel: ChatViewModel) {
    val context = LocalContext.current
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.sendImage(uri)
    }
    // Camera: the photo is written to a private cache file (FileProvider) and sent like a gallery image.
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) viewModel.sendImage(uri)
        cameraUri = null
    }
    val launchCamera: () -> Unit = {
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("chat_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            cameraUri = uri
            takePhoto.launch(uri)
        } catch (_: Exception) {
            viewModel.showError("Kamarada lama furi karo. Isku day mar kale.")
        }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
        else viewModel.showError("Ogolaanshaha kamarada ayaa loo baahan yahay si aad sawir u qaaddo.")
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) viewModel.showError("Ogolaanshaha makrafoonka ayaa loo baahan yahay si aad cod u duubto.")
    }
    val rec = ui.rec

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (rec.active) {
            RecordingBar(rec = rec, onDelete = { viewModel.finishRecording(send = false) }, modifier = Modifier.weight(1f))
        } else {
            val focus = remember { FocusRequester() }
            BasicTextField(
                value = ui.draft,
                onValueChange = viewModel::setDraft,
                textStyle = TextStyle(color = EgTextPrimary, fontSize = 16.sp),
                cursorBrush = SolidColor(EgGreen),
                maxLines = 4,
                modifier = Modifier.weight(1f).focusRequester(focus),
                decorationBox = { inner ->
                    val pill = RoundedCornerShape(26.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(pill)
                            .background(InputBg)
                            .border(1.dp, InputBorder, pill)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { focus.requestFocus() }, modifier = Modifier.size(40.dp)) {
                            Icon(painterResource(R.drawable.ic_chat_mood), "Emoji", tint = EgTextMuted, modifier = Modifier.size(24.dp))
                        }
                        Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                            if (ui.draft.isEmpty()) {
                                Text("Qor fariin...", color = EgTextMuted, fontSize = 16.sp)
                            }
                            inner()
                        }
                        IconButton(
                            enabled = !ui.sending,
                            onClick = {
                                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_chat_attach), "Sawir", tint = EgTextMuted, modifier = Modifier.size(22.dp))
                        }
                        IconButton(
                            enabled = !ui.sending,
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                                    == PackageManager.PERMISSION_GRANTED
                                ) launchCamera() else askCamera.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_chat_camera), "Kamarad", tint = EgTextMuted, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            )
        }

        val hasText = ui.draft.isNotBlank()
        when {
            rec.locked -> RoundButton(label = "\u27A4", onClick = { viewModel.finishRecording(send = true) })
            hasText && !rec.active -> {
                val canSend = !ui.sending
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .alpha(if (canSend) 1f else 0.4f)
                        .clip(CircleShape)
                        .background(EgGreen)
                        .clickable(enabled = canSend) { viewModel.send() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = EgOnGreen)
                }
            }
            else -> MicButton(
                busy = ui.sending,
                showLockHint = rec.active,
                onStart = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        viewModel.startRecording()
                    } else {
                        askMic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    granted
                },
                onSlide = viewModel::setSlideCancel,
                onLock = viewModel::lockRecording,
                onFinish = { send -> viewModel.finishRecording(send) }
            )
        }
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(EgGreen)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 22.sp, color = EgOnGreen, fontWeight = FontWeight.Bold)
    }
}

/** Hold to record, slide left to cancel, slide up to lock (like WhatsApp). */
@Composable
private fun MicButton(
    busy: Boolean,
    showLockHint: Boolean,
    onStart: () -> Boolean,
    onSlide: (Boolean) -> Unit,
    onLock: () -> Unit,
    onFinish: (Boolean) -> Unit
) {
    Box(modifier = Modifier.size(52.dp)) {
        if (showLockHint) {
            Text(
                text = "\uD83D\uDD12\n\u2191",
                fontSize = 16.sp,
                color = EgTextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .offset(y = (-84).dp)
                    .size(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(EgSurfaceHigh)
                    .padding(top = 6.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(52.dp)
                .alpha(if (busy) 0.4f else 1f)
                .clip(CircleShape)
                .background(EgGreen)
                .pointerInput(busy) {
                    if (busy) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val started = onStart()
                        if (!started) {
                            do {
                                val e = awaitPointerEvent()
                            } while (e.changes.any { it.pressed })
                            return@awaitEachGesture
                        }
                        val cancelPx = 90.dp.toPx()
                        val lockPx = 80.dp.toPx()
                        var locked = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull() ?: break
                            val dx = ch.position.x - down.position.x
                            val dy = ch.position.y - down.position.y
                            if (!locked) {
                                val c = dx < -cancelPx
                                if (c != cancelled) {
                                    cancelled = c
                                    onSlide(c)
                                }
                                if (dy < -lockPx && !cancelled) {
                                    locked = true
                                    onLock()
                                }
                            }
                            if (!ch.pressed) {
                                if (!locked) onFinish(!cancelled)
                                break
                            }
                            ch.consume()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ic_chat_mic), "Cod", tint = EgOnGreen, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun RecordingBar(rec: RecState, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(EgSurfaceHigh)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (rec.locked) {
            Text(
                text = "\uD83D\uDDD1",
                fontSize = 22.sp,
                modifier = Modifier.clickable(onClick = onDelete).padding(end = 12.dp)
            )
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF3B3B)))
        Spacer(Modifier.width(8.dp))
        Text(text = clock(rec.secs), color = EgTextPrimary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(
            text = when {
                rec.locked -> "Waa la duubayaa..."
                rec.willCancel -> "Dayso si aad u tirtirto"
                else -> "\u2190 Rub si aad u tirtirto"
            },
            color = if (rec.willCancel) Color(0xFFFF3B3B) else EgTextMuted,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun NoChat(ui: ChatUi, viewModel: ChatViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (ui.isCoach) {
            Text(
                "Kooxdan chat ma laha weli. Samee chat-ka si xubnaha kooxda oo dhan ay wada hadlaan.",
                color = EgTextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.size(16.dp))
            WideButton(text = "Samee chat-ka kooxda", onClick = viewModel::createChat, loading = ui.creating)
        } else {
            Text(
                "Tababaruhu weli chat-ka kooxda ma samayn. Marka uu sameeyo, halkan ayaad ka arki doontaa.",
                color = EgTextMuted,
                textAlign = TextAlign.Center
            )
        }
        FormMessage(ui.error, null)
    }
}

/** One list row, worked out once per message-list change (not on every scroll frame). */
@Immutable
private class MsgRow(val m: ChatMessage, val newDay: Boolean, val first: Boolean)

/** [msgs] is newest first, so the "older" neighbour is the next index. */
private fun buildRows(msgs: List<ChatMessage>): List<MsgRow> {
    val z = zone
    val days = LongArray(msgs.size) { dayKey(msgs[it].createdAt, z) }
    val out = ArrayList<MsgRow>(msgs.size)
    for (i in msgs.indices) {
        val m = msgs[i]
        val newDay = i == msgs.lastIndex || days[i + 1] != days[i]
        val first = newDay || msgs[i + 1].senderId != m.senderId
        out.add(MsgRow(m, newDay, first))
    }
    return out
}

/** Image files already resolved, so scrolling back to a photo shows it at once (no flash of the placeholder). */
private val fileMemo = java.util.concurrent.ConcurrentHashMap<String, File>()

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    members: List<ChatMember>,
    myId: String,
    isDm: Boolean,
    playingId: Long?,
    playPos: Int,
    playDur: Int,
    onLoadOlder: () -> Unit,
    onTogglePlay: (ChatMessage) -> Unit,
    loadFile: suspend (String) -> File,
    onLongPress: (ChatMessage) -> Unit,
    onTap: (ChatMessage) -> Unit = {},
    selectedId: Long? = null
) {
    val listState = rememberLazyListState()
    val lastVisible by remember {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    // start loading older messages well before the top is reached, so scrolling never stops at the end
    LaunchedEffect(lastVisible, messages.size) {
        if (messages.isNotEmpty() && lastVisible >= messages.size - 12) onLoadOlder()
    }
    // New message and I am near the bottom -> follow it.
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }

    val names = remember(members) { members.associateBy { it.userId } }
    val othersSeenUpTo: Instant? = remember(members, myId) {
        members.filter { it.userId != myId }.mapNotNull { it.lastReadAt }.maxOrNull()
    }
    val rows = remember(messages) { buildRows(messages) }

    var viewing by remember { mutableStateOf<File?>(null) }
    val v = viewing
    if (v != null) {
        Dialog(onDismissRequest = { viewing = null }) {
            AsyncImage(
                model = v,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().clickable { viewing = null }
            )
        }
    }

    if (messages.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Weli fariin ma jirto. Ku bilow salaan!", color = EgTextMuted)
        }
        return
    }

    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(rows, key = { it.m.id }, contentType = { it.m.kind }) { r ->
            val m = r.m
            val mine = m.senderId == myId
            val playing = playingId == m.id
            Column(modifier = Modifier.fillMaxWidth()) {
                if (r.newDay) DateChip(m.createdAt)
                Bubble(
                    message = m,
                    mine = mine,
                    sender = names[m.senderId],
                    photo = names[m.senderId]?.avatarUrl,
                    showSender = r.first && !mine && !isDm,
                    isDm = isDm,
                    tail = r.first,
                    seen = mine && othersSeenUpTo != null && m.createdAt != null && !m.createdAt.isAfter(othersSeenUpTo),
                    playing = playing,
                    playPos = if (playing) playPos else 0,
                    playDur = if (playing) playDur else 0,
                    onPlay = onTogglePlay,
                    loadFile = loadFile,
                    onOpenImage = { viewing = it },
                    onLongPress = onLongPress,
                    onTap = onTap,
                    selected = selectedId == m.id,
                    replied = m.replyTo?.let { rid -> messages.firstOrNull { it.id == rid } }
                )
            }
        }
    }
}

@Composable
private fun Bubble(
    message: ChatMessage,
    mine: Boolean,
    sender: ChatMember?,
    /** Profile photo of the person who wrote it (null = letter). Shown next to every message, on both sides. */
    photo: String?,
    showSender: Boolean,
    isDm: Boolean,
    /** First message of a run from the same person: gets the small "tail" corner. */
    tail: Boolean,
    seen: Boolean,
    playing: Boolean,
    playPos: Int,
    playDur: Int,
    onPlay: (ChatMessage) -> Unit,
    loadFile: suspend (String) -> File,
    onOpenImage: (File) -> Unit,
    onLongPress: (ChatMessage) -> Unit,
    onTap: (ChatMessage) -> Unit = {},
    selected: Boolean = false,
    replied: ChatMessage? = null
) {
    val big = 16.dp
    val small = 4.dp
    val shape = RoundedCornerShape(
        topStart = if (!mine && tail) small else big,
        topEnd = if (mine && tail) small else big,
        bottomStart = big,
        bottomEnd = big
    )
    val showAvatar = !mine && (!isDm || SHOW_AVATAR_IN_DM)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0x44FFC91A) else Color.Transparent),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (showAvatar) {
            Avatar(sender?.name ?: "?", 32, photo)
            Spacer(Modifier.width(6.dp))
        }
        val fill = if (mine) Modifier.background(MineBrush, shape) else Modifier.background(TheirBubbleBg, shape)
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .then(fill)
                .border(1.dp, if (mine) MineBorder else TheirBorder, shape)
                .pointerInput(message.id) { detectTapGestures(onLongPress = { onLongPress(message) }, onTap = { onTap(message) }) }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (showSender) {
                Text(
                    text = sender?.name ?: "?",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = EgGreen
                )
            }
            if (message.replyTo != null) {
                Text(
                    text = replied?.let { pinText(com.egerony.app.data.chat.ChatPin(it.id, it.kind, it.body)) } ?: "Fariin",
                    color = EgTextMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .background(Color(0x33000000), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            when (message.kind) {
                "voice" -> {
                    VoiceContent(message, playing, playPos, playDur) { onPlay(message) }
                    Meta(message, mine, seen, Modifier.align(Alignment.End))
                }
                "image" -> {
                    ImageContent(message, loadFile, onOpenImage)
                    if (!message.body.isNullOrBlank()) {
                        Text(text = message.body, color = EgTextPrimary, fontSize = 15.sp)
                    }
                    Meta(message, mine, seen, Modifier.align(Alignment.End))
                }
                "call" -> {
                    CallContent(message, mine)
                    Meta(message, mine, seen, Modifier.align(Alignment.End))
                }
                else -> {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = message.body.orEmpty(),
                            color = EgTextPrimary,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        Meta(message, mine, seen, Modifier)
                    }
                    // an invite link of a private tournament: one tap opens it and joins
                    com.egerony.app.core.nav.InviteLinkBus.codeIn(message.body)?.let { inviteCode ->
                        Spacer(Modifier.height(6.dp))
                        androidx.compose.material3.OutlinedButton(
                            onClick = { com.egerony.app.core.nav.InviteLinkBus.code.value = inviteCode }
                        ) { Text("Fur oo ku biir tartanka") }
                    }
                }
            }
        }
    }
}

/** Time + (for my messages) the single / double tick. */
@Composable
private fun Meta(message: ChatMessage, mine: Boolean, seen: Boolean, modifier: Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val time = remember(message.createdAt) { timeText(message.createdAt) }
        Text(text = time, fontSize = 11.sp, color = if (mine) MineMeta else EgTextMuted)
        if (mine) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (seen) "\u2713\u2713" else "\u2713",
                fontSize = 11.sp,
                color = if (seen) SeenBlue else MineMeta
            )
        }
    }
}

private class CallInfo(val video: Boolean, val status: String, val secs: Int)

/**
 * Call log line in the chat. Provisional format (Phase 1C will create these rows in the database):
 * kind = "call", body = "<voice|video>:<ended|missed|declined>", secs = call length.
 */
private fun parseCall(body: String?, secs: Int?): CallInfo {
    val parts = body.orEmpty().split(":")
    return CallInfo(
        video = parts.getOrNull(0) == "video",
        status = parts.getOrNull(1)?.ifBlank { null } ?: "ended",
        secs = secs ?: 0
    )
}

@Composable
private fun CallContent(message: ChatMessage, mine: Boolean) {
    val info = remember(message.body, message.secs) { parseCall(message.body, message.secs) }
    val bad = info.status == "missed" || info.status == "declined"
    val title = if (info.video) "Video call" else "Voice call"
    val sub = when {
        info.status == "missed" -> "Missed"
        info.status == "declined" -> "Declined"
        info.secs >= 60 -> "${info.secs / 60} min"
        info.secs > 0 -> "${info.secs} sec"
        else -> "Call"
    }
    val icon = when {
        bad -> R.drawable.ic_chat_call_missed
        info.video -> R.drawable.ic_chat_videocam
        else -> R.drawable.ic_chat_call
    }
    Row(modifier = Modifier.widthIn(min = 190.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (mine) Color(0x44FFC91A) else if (ThemeState.isDark) Color(0xFF1B1530) else EgSurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(icon),
                contentDescription = title,
                tint = if (bad) EgLiveRed else EgGreen,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = if (bad) EgLiveRed else if (mine) MineMeta else EgTextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun VoiceContent(message: ChatMessage, playing: Boolean, pos: Int, dur: Int, onPlay: () -> Unit) {
    val total = (message.secs ?: 0)
    Row(
        modifier = Modifier.widthIn(min = 200.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(EgGreen)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Text(if (playing) "\u23F8" else "\u25B6", color = EgOnGreen, fontSize = 16.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            val fraction = if (playing && dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { fraction },
                color = EgGreen,
                trackColor = EgOutline,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = if (playing && dur > 0) clock(pos / 1000) else clock(total),
                fontSize = 12.sp,
                color = EgTextMuted
            )
        }
    }
}

@Composable
private fun ImageContent(message: ChatMessage, loadFile: suspend (String) -> File, onOpen: (File) -> Unit) {
    val path = message.mediaPath ?: return
    val file: State<File?> = produceState<File?>(initialValue = fileMemo[path], path) {
        if (value == null) {
            value = try {
                loadFile(path).also { fileMemo[path] = it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }
    val w = message.width ?: 4
    val h = message.height ?: 3
    val ratio = (w.toFloat() / h.coerceAtLeast(1)).coerceIn(0.6f, 1.8f)
    val f = file.value
    Box(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(12.dp))
            .background(EgSurface),
        contentAlignment = Alignment.Center
    ) {
        if (f == null) {
            Text("\uD83D\uDDBC", fontSize = 28.sp)
        } else {
            AsyncImage(
                model = f,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clickable { onOpen(f) }
            )
        }
    }
}

@Composable
private fun DateChip(at: Instant?) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            text = dateText(at),
            fontSize = 12.sp,
            color = EgTextMuted,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (ThemeState.isDark) Color(0xCC151515) else Color(0xCCFFFFFF))
                .border(1.dp, TheirBorder, RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun Avatar(name: String, size: Int, url: String? = null) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(EgSurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            // the photo; the letter stays underneath while it loads or when offline and never seen before
            Text(
                text = name.trim().take(1).uppercase().ifEmpty { "?" },
                color = EgGreen,
                fontWeight = FontWeight.Bold,
                fontSize = (size * 0.42f).sp
            )
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase().ifEmpty { "?" },
                color = EgGreen,
                fontWeight = FontWeight.Bold,
                fontSize = (size * 0.42f).sp
            )
        }
    }
}

private val zone: ZoneId get() = ZoneId.systemDefault()

private fun dayKey(at: Instant?, z: ZoneId = zone): Long = at?.atZone(z)?.toLocalDate()?.toEpochDay() ?: -1L

// formatters are built once (creating one per message was slow while scrolling)
private val timeFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
private val dateFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }

private fun timeText(at: Instant?): String = at?.atZone(zone)?.format(timeFmt).orEmpty()

private fun dateText(at: Instant?): String = at?.atZone(zone)?.format(dateFmt).orEmpty()

private fun clock(totalSecs: Int): String {
    val t = totalSecs.coerceAtLeast(0)
    return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
}


/** One-line text of a message for the pin banner and the reply quote. */
private fun pinText(p: com.egerony.app.data.chat.ChatPin): String = when (p.kind) {
    "image" -> "\uD83D\uDCF7 Sawir"
    "voice" -> "\uD83C\uDFA4 Fariin cod"
    "file" -> "Fayl"
    else -> p.body.orEmpty().ifBlank { "Fariin" }
}
