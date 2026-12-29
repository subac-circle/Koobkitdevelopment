package com.egerony.app.feature.live

import com.egerony.app.core.util.toUserMessage
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LiveChip
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import androidx.core.content.ContextCompat
import com.egerony.app.data.live.Link
import com.egerony.app.data.live.MatchRoom
import com.egerony.app.data.model.LiveSourceMode

/**
 * Live match screen.
 * Player: shares the phone screen (the game) with the referee.
 * Referee / viewer: watching arrives in sub-phase 2.5c.
 */
@Composable
fun LiveMatchScreen(
    onBack: () -> Unit,
    onFinishMatch: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveMatchViewModel = viewModel(factory = LiveMatchViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val live by viewModel.liveState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val localVideo by viewModel.localVideo.collectAsStateWithLifecycle()
    val link by viewModel.link.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    // Physical sport: the owner / referee / assigned person may film with the phone camera.
    var cameraChoice by rememberSaveable { mutableStateOf<String?>(null) }   // null | "camera" | "watch"
    val offerCamera = ui.mode == LiveSourceMode.PHYSICAL_SPORT_CAMERA && ui.canBroadcast
    val wantsCamera = offerCamera && cameraChoice != "watch"
    val isWatcher = (ui.role == "referee" || ui.role == "viewer") && !wantsCamera

    LaunchedEffect(Unit) { viewModel.prepare() }
    LaunchedEffect(ui.role, isWatcher) { if (isWatcher) viewModel.watch() }

    // Live score (staff change it, everybody sees it)
    val score by viewModel.score.collectAsStateWithLifecycle()
    PollEffect(intervalMs = 5_000L, enabled = isWatcher) { viewModel.refreshScore() }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) viewModel.setMic(true) }

    // keep the screen on while filming
    val view = LocalView.current
    DisposableEffect(wantsCamera && live.sharing) {
        view.keepScreenOn = wantsCamera && live.sharing
        onDispose { view.keepScreenOn = false }
    }

    // Camera match: the microphone is ON by default (commentary) when its permission is given.
    val micForCamera = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> viewModel.startCamera(withMic = granted) }
    val startCameraWithMic: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) viewModel.startCamera(withMic = true) else micForCamera.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startCameraWithMic() }
    val beginCamera: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA)
            == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) startCameraWithMic() else cameraLauncher.launch(android.Manifest.permission.CAMERA)
    }
    val toggleMic: () -> Unit = {
        if (live.micOn) {
            viewModel.setMic(false)
        } else if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) viewModel.setMic(true) else micLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    // 2) the system "Start recording or casting?" dialog
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            viewModel.startSharing(data)
        }
    }

    val openProjection: () -> Unit = {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    // 1b) microphone permission: the game sound is sent through it (the real mic stays off). Refusing
    //     only means no game sound; the screen is still shared.
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> openProjection() }
    val askAudioThenProjection: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
            == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) openProjection() else audioPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    // 1) notification permission (Android 13+), needed to show the "sharing" notification
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> askAudioThenProjection() }

    val startShareFlow: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33) {
            notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askAudioThenProjection()
        }
    }

    // Goal messages over the game need "Display over other apps": asked once, before sharing; "Hadhow" skips it.
    var askOverlay by rememberSaveable { mutableStateOf(false) }
    var askedOverlay by rememberSaveable { mutableStateOf(false) }
    val beginShare: () -> Unit = {
        if (!GoalOverlay.canShow(context) && !askedOverlay) askOverlay = true else startShareFlow()
    }
    if (askOverlay) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askOverlay = false; askedOverlay = true; startShareFlow() },
            title = { Text("Fariimaha goal-ka") },
            text = {
                Text(
                    "Si aad goal-kaaga (\"Waxaad leedahay 1 goal\") ugu aragto ciyaarta dusheeda, ogolow " +
                        "\"Display over other apps\" Koobkit. Haddii kale waxaad arkaysaa fariin yar oo hoose ka soo baxda."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askOverlay = false; askedOverlay = true
                    context.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:" + context.packageName)
                        )
                    )
                }) { Text("Ogolow") }
            },
            dismissButton = {
                TextButton(onClick = { askOverlay = false; askedOverlay = true; startShareFlow() }) { Text("Hadhow") }
            }
        )
    }

    // MatchSquater: the player is asked to start sharing as soon as the match is LIVE and he is in it.
    var askedShare by rememberSaveable { mutableStateOf(false) }
    val isEsportsPlayer = ui.role == "player" && ui.mode != LiveSourceMode.PHYSICAL_SPORT_CAMERA
    if (isEsportsPlayer && !live.sharing && !askedShare && !ui.loading) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askedShare = true },
            title = { Text("Ciyaarta waa LIVE") },
            text = {
                Text(
                    "Bilow wadaagista shaashadda hadda? Marka Android weydiiyo, dooro \"A single app\" " +
                        "kadibna dooro ciyaarta."
                )
            },
            confirmButton = { TextButton(onClick = { askedShare = true; beginShare() }) { Text("Haa, bilow") } },
            dismissButton = { TextButton(onClick = { askedShare = true }) { Text("Hadhow") } }
        )
    }

    // ---- the match is no longer LIVE (finished / stopped by admin): stop my screen share and leave
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val container = (ctx.applicationContext as com.egerony.app.KoobkitApplication).container
    val endScope = rememberCoroutineScope()
    var capturing by remember { mutableStateOf(false) }
    var isStaffUser by remember { mutableStateOf(false) }
    // "the match is over" (a player sent his final screenshot): everybody stops sharing, organizer / referee enter the score
    var resultAsked by remember { mutableStateOf(false) }
    var sentMine by remember { mutableStateOf(false) }
    var confirmResult by remember { mutableStateOf(false) }
    var resultBusy by remember { mutableStateOf(false) }
    var showShots by remember { mutableStateOf(false) }
    LaunchedEffect(localVideo) { viewModel.keepFrames(localVideo) }
    var confirmStop by remember { mutableStateOf(false) }
    var stopReason by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        isStaffUser = runCatching { container.profileRepository.getMyProfile().role }
            .getOrNull().let { r -> r == com.egerony.app.data.profile.AppRole.OWNER || r == com.egerony.app.data.profile.AppRole.REFEREE }
    }
    LaunchedEffect(viewModel.matchId) {
        while (true) {
            kotlinx.coroutines.delay(3_000L)
            val det = runCatching { container.statsRepository.matchDetails(viewModel.matchId) }.getOrNull()
            val st = det?.status
            if (det != null) resultAsked = det.resultRequested && det.status == "live"
            if (st != null && st != "live") {
                viewModel.matchEnded()
                android.widget.Toast.makeText(ctx, if (st == "finished") "Ciyaarta waa dhammaatay" else "LIVE-ka waa la joojiyay", android.widget.Toast.LENGTH_LONG).show()
                onBack()
                break
            }
        }
    }
    LaunchedEffect(resultAsked) {
        if (!resultAsked) { sentMine = false; return@LaunchedEffect }
        if (ui.role == "player") {
            // the other player said the match is over: my last picture goes in too, then my screen share stops
            if (!sentMine) {
                sentMine = true
                runCatching { viewModel.sendFinalPicture(container.statsRepository) }
            }
            viewModel.matchEnded()
            android.widget.Toast.makeText(ctx, "Ciyaartu waa dhammaatay. Referee-ga/abaabulaha ayaa natiijada qorayaa.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    if (confirmResult) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!resultBusy) confirmResult = false },
            title = { Text("Ciyaarta ma dhammaatay?") },
            text = {
                Text(
                    "Sawirka ugu dambeeya ee shaashaddaada ayaa loo dirayaa referee-ga iyo abaabulaha, LIVE-kana waa joogsanayaa. " +
                        "Waxay qoraan natiijada iyagoo sawirka eegaya. Hubi inaad ciyaarta dhammeysay."
                )
            },
            confirmButton = {
                TextButton(enabled = !resultBusy, onClick = {
                    resultBusy = true
                    endScope.launch {
                        val ok = try { viewModel.sendFinalPicture(container.statsRepository) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                            android.widget.Toast.makeText(ctx, e.toUserMessage(), android.widget.Toast.LENGTH_LONG).show(); null
                        }
                        resultBusy = false
                        confirmResult = false
                        if (ok == true) {
                            sentMine = true
                            resultAsked = true
                            viewModel.matchEnded()
                            android.widget.Toast.makeText(ctx, "\u2705 Waa la diray. Referee-ga/abaabulaha ayaa natiijada qorayaa.", android.widget.Toast.LENGTH_LONG).show()
                        } else if (ok == false) {
                            android.widget.Toast.makeText(ctx, "Sawir lama helin. Ku laabo ciyaarta ilbiriqsi, kadibna isku day mar kale.", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(if (resultBusy) "..." else "Haa, dhammaatay") }
            },
            dismissButton = { TextButton(enabled = !resultBusy, onClick = { confirmResult = false }) { Text("Maya") } }
        )
    }
    if (showShots) EvidenceDialog(viewModel.matchId) { showShots = false }
    if (confirmStop) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Jooji LIVE-ka?") },
            text = {
                Column {
                    Text("Ciyaartu way hakanaysaa, labada ciyaartoy waa la ogeysiinayaa, abaabuluhuna wuu bilaabi karaa mar kale ama wuu joojin karaa tartanka.")
                    com.egerony.app.core.ui.EgTextField(value = stopReason, onValueChange = { if (it.length <= 200) stopReason = it }, label = "Sababta (ikhtiyaari)")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    endScope.launch {
                        runCatching { container.statsRepository.stopLive(viewModel.matchId, stopReason) }
                            .onFailure { android.widget.Toast.makeText(ctx, it.toUserMessage(), android.widget.Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Jooji", color = com.egerony.app.core.theme.EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Dib u noqo") } }
        )
    }

    if (isWatcher) {
        // referee buttons hide after 5 s; any touch on the screen brings them back
        var refTouch by remember { mutableStateOf(0) }
        var refVisible by remember { mutableStateOf(true) }
        LaunchedEffect(refTouch) { refVisible = true; kotlinx.coroutines.delay(5_000L); refVisible = false }
        // evidence during the match: the "camera" button (any time) + one automatic picture ~3 s after a goal changes the score
        var capBusy by remember { mutableStateOf(false) }
        var lastCapAt by remember { mutableStateOf(0L) }
        var autoCount by remember { mutableStateOf(0) }
        var lastTotal by remember { mutableStateOf<Int?>(null) }
        val captureNow: (Boolean) -> Unit = { auto ->
            if (!capBusy) {
                capBusy = true
                endScope.launch {
                    val n = try {
                        kotlinx.coroutines.withTimeoutOrNull(7_000L) { viewModel.captureEvidence(container.statsRepository, "manual") } ?: 0
                    } finally { capBusy = false }
                    lastCapAt = System.currentTimeMillis()
                    if (!auto) android.widget.Toast.makeText(
                        ctx, if (n > 0) "\uD83D\uDCF8 $n sawir oo caddayn ah ayaa la keydiyay" else "Sawir lama helin (ciyaartoyda shaashadda ma wadaagayaan?)",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        val totalNow = score?.let { it.home + it.away }
        LaunchedEffect(totalNow) {
            val prev = lastTotal
            lastTotal = totalNow
            if (ui.role == "referee" && prev != null && totalNow != null && totalNow > prev) {
                kotlinx.coroutines.delay(3_000L)
                if (autoCount < 6 && System.currentTimeMillis() - lastCapAt > 20_000L) { autoCount++; captureNow(true) }
            }
        }
        val statsRepo = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.egerony.app.KoobkitApplication).container.statsRepository
        var gameId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(viewModel.matchId) { gameId = runCatching { statsRepo.matchDetails(viewModel.matchId)?.game }.getOrNull() }
        val unitName = if (gameId == "pubg" || gameId == "freefire") "Kill" else "Goal"
        Box(
            modifier = modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.any { it.pressed }) refTouch++
                    }
                }
            }
        ) {
        WatchContent(
            room = viewModel.room(),
            videos = videos,
            connecting = ui.busy,
            error = ui.error,
            link = link,
            notice = notice,
            reconnecting = ui.reconnecting,
            onRetry = viewModel::reconnect,
            onClearNotice = viewModel::clearNotice,
            isReferee = ui.role == "referee",
            micOn = live.micOn,
            onMicToggle = toggleMic,
            listening = live.listening,
            onListenToggle = { viewModel.setListening(!live.listening) },
            onBack = onBack,
            onFinish = if (ui.role == "referee") ({
                endScope.launch {
                    capturing = true
                    // one picture of each player's screen = evidence next to the score the referee enters
                    val n = kotlinx.coroutines.withTimeoutOrNull(7_000L) { viewModel.captureEvidence(container.statsRepository) } ?: 0
                    capturing = false
                    if (n > 0) android.widget.Toast.makeText(ctx, "\uD83D\uDCF8 $n sawir oo caddayn ah ayaa la keydiyay", android.widget.Toast.LENGTH_SHORT).show()
                    onFinishMatch()
                }
            }) else null,
            physical = ui.mode == LiveSourceMode.PHYSICAL_SPORT_CAMERA,
            refereeSpeaking = live.refereeSpeaking,
            soundMissing = live.soundMissing,
            modifier = Modifier.fillMaxSize()
        )
        if (capturing) Text(
            "\uD83D\uDCF8 Caddaymaha waa la qaadayaa...", color = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.align(Alignment.Center)
                .background(androidx.compose.ui.graphics.Color(0xCC000000), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
        if (isStaffUser) TextButton(
            onClick = { confirmStop = true },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 52.dp, end = 4.dp)
        ) { Text("\u23F9 Jooji LIVE", color = com.egerony.app.core.theme.EgLiveRed) }
        ReactionStrip(
            matchId = viewModel.matchId,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
        )
        if (resultAsked && ui.role == "referee") Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp)
                .background(androidx.compose.ui.graphics.Color(0xE6000000), androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "\uD83D\uDCF8 Ciyaartoy ayaa sheegay inay ciyaartu dhammaatay",
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium
            )
            TextButton(onClick = { showShots = true }) { Text("\uD83D\uDCF8 Arag sawirka natiijada", color = EgGreen) }
            TextButton(onClick = { onFinishMatch() }) { Text("\u2705 Qor natiijada", color = EgGreen) }
            TextButton(onClick = {
                endScope.launch {
                    runCatching { container.statsRepository.resumeMatch(viewModel.matchId) }
                        .onSuccess { resultAsked = false }
                        .onFailure { android.widget.Toast.makeText(ctx, it.toUserMessage(), android.widget.Toast.LENGTH_LONG).show() }
                }
            }) { Text("Ciyaartu ma dhammaan: sii wad", color = EgTextMuted) }
        }
        score?.let { sc ->
            if (ui.role == "referee") {
                // referee: A on top, B at the bottom: only "+" and "-" buttons, hidden after 5 s
                if (refVisible) TextButton(
                    onClick = { captureNow(false) }, enabled = !capBusy,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp)
                ) { Text(if (capBusy) "\uD83D\uDCF8 ..." else "\uD83D\uDCF8 Qaad", color = androidx.compose.ui.graphics.Color.White) }
                if (refVisible) RefereeGoalStrip(
                    unit = unitName,
                    name = sc.homeName ?: "A", goals = sc.home,
                    onPlus = { viewModel.addGoal("home", 1) }, onMinus = { viewModel.addGoal("home", -1) },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 60.dp, start = 12.dp, end = 12.dp)
                )
                if (refVisible) RefereeGoalStrip(
                    unit = unitName,
                    name = sc.awayName ?: "B", goals = sc.away,
                    onPlus = { viewModel.addGoal("away", 1) }, onMinus = { viewModel.addGoal("away", -1) },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp, start = 12.dp, end = 12.dp)
                )
            } else {
                LiveScoreOverlay(
                    score = sc,
                    isStaff = false,
                    onGoal = viewModel::addGoal,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 88.dp)
                )
            }
        }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "LIVE", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                ui.loading -> CircularProgressIndicator(color = EgGreen)
                ui.role == null -> {
                    FormMessage(ui.error, null)
                    WideButton(text = "Isku day mar kale", onClick = viewModel::prepare)
                }
                wantsCamera -> {
                    if (ui.canAssign) {
                        AssignCameraCard(
                            current = ui.cameraUsername, busy = ui.assignBusy,
                            message = ui.assignMessage, onAssign = viewModel::assignCamera
                        )
                    }
                    if (cameraChoice == null) {
                        EgCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Ciyaar jireed - kaamarad",
                                style = MaterialTheme.typography.titleMedium,
                                color = EgTextPrimary
                            )
                            Text(
                                text = "Ciyaartan waxaa lagu tusaa kaamaradda garoonka. Ma adigaa duubaya?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EgTextMuted
                            )
                        }
                        WideButton(text = "Haa, bilow kaamarada", onClick = { cameraChoice = "camera" })
                        if (ui.role != "player") {
                            WideOutlinedButton(text = "Maya, kaliya daawo", onClick = { cameraChoice = "watch" })
                        }
                    } else {
                        if (link == Link.RECONNECTING || link == Link.LOST) {
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (link == Link.RECONNECTING) "Xiriirka way go'ay" else "Kaamaraddu way joogsatay",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgLiveRed
                                )
                                Text(
                                    text = if (link == Link.RECONNECTING) {
                                        "Dib baa loo xirayaa. Ha xidhin app-ka, hubi internet-ka."
                                    } else {
                                        "Xiriirku wuu go'ay. Hubi internet-ka, kadibna riix \"Bilow kaamarada\" si aad dib ugu soo noqoto."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted
                                )
                            }
                        }
                        EgCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (live.sharing) "Kaamaraddu waa socotaa" else "Diyaar u ah kaamarada",
                                style = MaterialTheme.typography.titleMedium,
                                color = EgTextPrimary
                            )
                            if (live.sharing) LiveChip()
                            Text(
                                text = if (live.sharing) {
                                    "Daawadayaashu waxay arkaan garoonka. Hay app-ka furan oo shaashadda ha xidhin; " +
                                        "haddii aad app-ka ka baxdo kaamaraddu way joogsataa."
                                } else {
                                    "Taabo badhanka hoose, ogolow kaamarada iyo makarafoonka, kadibna jiheey taleefanka garoonka. Makarafoonku wuu furan yahay ilaa aad damiso."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = EgTextMuted
                            )
                        }
                        val previewTrack = localVideo
                        val previewRoom = viewModel.room()
                        if (live.sharing && previewTrack != null && previewRoom != null) {
                            CameraPreview(
                                room = previewRoom,
                                track = previewTrack,
                                viewers = live.viewers,
                                onFlip = viewModel::flipCamera
                            )
                        }
                        FormMessage(ui.error, null)
                        if (live.sharing) {
                            WideOutlinedButton(
                                text = if (live.micOn) "Dami makarafoonka (mute)" else "Shid makarafoonka",
                                onClick = toggleMic
                            )
                            WideOutlinedButton(
                                text = "Jooji kaamarada",
                                onClick = viewModel::stopCamera,
                                contentColor = EgLiveRed
                            )
                        } else {
                            WideButton(text = "Bilow kaamarada", onClick = beginCamera, loading = ui.busy)
                            TextButton(onClick = { cameraChoice = null }) { Text("Dib u noqo") }
                        }
                    }
                }
                // Physical sport, plain player/coach: no screen share, no camera.
                ui.mode == LiveSourceMode.PHYSICAL_SPORT_CAMERA && ui.role == "player" -> {
                    EgCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Ciyaar jireed - kaamarad",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary
                        )
                        Text(
                            text = "Ciyaartan waxaa lagu tusaa kaamaradda garoonka. Kaliya admin-ka, garsoorka ama qofka " +
                                "loo xilsaaray ayaa duubi kara. Shaashad la wadaagid looma baahna.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                }
                ui.role == "player" -> {
                    RoomCodeCard(room = ui.room, busy = ui.roomBusy, onSend = viewModel::sendRoomCode)
                    if (live.refereeSpeaking) {
                        EgCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "\uD83C\uDF99 Referee/Admin wuu hadlayaa. Dhegayso codkiisa.",
                                style = MaterialTheme.typography.titleSmall,
                                color = EgGreen
                            )
                        }
                    }
                    if (link == Link.RECONNECTING || link == Link.LOST) {
                        EgCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (link == Link.RECONNECTING) "Xiriirka way go'ay" else "Wadaagista way joogsatay",
                                style = MaterialTheme.typography.titleMedium,
                                color = EgLiveRed
                            )
                            Text(
                                text = if (link == Link.RECONNECTING) {
                                    "Dib baa loo xirayaa. Ha xidhin app-ka, hubi internet-ka."
                                } else {
                                    "Xiriirku wuu go'ay. Hubi internet-ka, kadibna riix \"Bilow wadaagista shaashadda\" si aad dib ugu soo noqoto."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = EgTextMuted
                            )
                        }
                    }
                    if (resultAsked) EgCard(modifier = Modifier.fillMaxWidth()) {
                        Text("\u2705 Natiijada waa la diray", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                        Text(
                            "Referee-ga/abaabulaha ayaa natiijada qorayaa isagoo sawirka eegaya. Haddii ciyaartu dhammaan, wuu sii wadi karaa.",
                            style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
                        )
                    } else if (live.sharing) WideButton(
                        text = "\uD83D\uDCF8 Ciyaarta waa dhammaatay: u dir natiijada",
                        onClick = { confirmResult = true }
                    )
                    EgCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (live.sharing) "Waad wadaagaysaa shaashadda" else "Diyaar u ah wadaagista",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary
                        )
                        if (live.sharing) LiveChip()
                        Text(
                            text = if (live.sharing) {
                                "Referee-gu wuu arkayaa ciyaartaada. Hadda tag ciyaarta (eFootball, PUBG iwm.). " +
                                    "Marka aad dhammayso, ku soo laabo halkan oo jooji."
                            } else {
                                "Taabo badhanka hoose. Marka Android weydiiyo, dooro \"A single app\" (hal app) kadibna dooro " +
                                    "ciyaarta (eFootball iwm.). Haddii aanu muuqan, dooro \"Start now\". " +
                                    "Kadib tag ciyaarta. Referee-gu iyo daawadayaashu waxay arki doonaan shaashaddaada."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                    FormMessage(ui.error, null)
                    if (live.sharing) {
                        WideOutlinedButton(
                            text = "Jooji wadaagista",
                            onClick = viewModel::stopSharing,
                            contentColor = EgLiveRed
                        )
                    } else {
                        WideButton(
                            text = "Bilow wadaagista shaashadda",
                            onClick = beginShare,
                            loading = ui.busy
                        )
                    }
                }
            }
        }
    }
}

/**
 * The eFootball room code step. The player who writes the code first is the host; the other player
 * sees it here (and gets a notification). Screen sharing below works with or without it.
 */
@Composable
private fun RoomCodeCard(room: MatchRoom?, busy: Boolean, onSend: (String) -> Unit) {
    // "host" = I will write the code, "wait" = the other player will.
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }

    EgCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Room code (eFootball)",
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary
        )
        Spacer(Modifier.height(6.dp))
        when {
            room != null && !room.iAmHost -> {
                Text(
                    text = "${room.hostName} ayaa kuu diray room code-ka:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EgTextMuted
                )
                SelectionContainer {
                    Text(
                        text = room.roomCode,
                        style = MaterialTheme.typography.headlineSmall,
                        color = EgGreen
                    )
                }
                Text(
                    text = "Taabo oo hay code-ka si aad u koobiyeyso. Gal eFootball, ku biir room-ka, " +
                        "kadib bilow wadaagista shaashadda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
            room != null -> {
                Text(
                    text = "Code-kaaga (waa la diray, qofka kale waa la ogeysiiyay):",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EgTextMuted
                )
                SelectionContainer {
                    Text(
                        text = room.roomCode,
                        style = MaterialTheme.typography.headlineSmall,
                        color = EgGreen
                    )
                }
                if (editing) {
                    Spacer(Modifier.height(8.dp))
                    EgTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = "Code cusub",
                        imeAction = ImeAction.Done
                    )
                    Spacer(Modifier.height(8.dp))
                    WideButton(
                        text = "Dir code-ka cusub",
                        onClick = {
                            onSend(code)
                            editing = false
                        },
                        loading = busy,
                        enabled = code.isNotBlank()
                    )
                } else {
                    TextButton(onClick = {
                        code = room.roomCode
                        editing = true
                    }) { Text("Beddel code-ka") }
                }
            }
            choice == null -> {
                Text(
                    text = "Ma adiga ayaa bilaabaya ciyaarta? Haddii haa, qor room code-ka eFootball " +
                        "si qofka kale ugu biiro.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EgTextMuted
                )
                Spacer(Modifier.height(10.dp))
                WideButton(text = "Haa, anigaa bilaabaya", onClick = { choice = "host" })
                Spacer(Modifier.height(8.dp))
                WideOutlinedButton(
                    text = "Maya, sug code-ka qofka kale",
                    onClick = { choice = "wait" }
                )
            }
            choice == "host" -> {
                EgTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = "Room code-ka eFootball",
                    imeAction = ImeAction.Done
                )
                Spacer(Modifier.height(8.dp))
                WideButton(
                    text = "Dir code-ka",
                    onClick = { onSend(code) },
                    loading = busy,
                    enabled = code.isNotBlank()
                )
                TextButton(onClick = { choice = null }) { Text("Dib u noqo") }
            }
            else -> {
                Text(
                    text = "Waxaad sugaysaa in qofka kale kuu diro room code-ka. Marka uu diro waad heli " +
                        "doontaa ogeysiis, halkanna wuu soo muuqan doonaa.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EgTextMuted
                )
                TextButton(onClick = { choice = "host" }) { Text("Anigaa bilaabaya") }
            }
        }
    }
}

/** Owner / the match's referee names who films the match (by username). */
@Composable
private fun AssignCameraCard(current: String?, busy: Boolean, message: String?, onAssign: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Qofka kaamarada",
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary
        )
        Text(
            text = if (current != null) "Hadda: @$current" else "Qof lama qoondayn (adigu ama garsoorku ayaa duubi kara).",
            style = MaterialTheme.typography.bodyMedium,
            color = EgTextMuted
        )
        Spacer(Modifier.height(8.dp))
        EgTextField(
            value = name,
            onValueChange = { name = it },
            label = "Username (tusaale: ali_123)",
            imeAction = ImeAction.Done
        )
        Spacer(Modifier.height(8.dp))
        WideButton(
            text = if (name.isBlank()) "Ka saar qofka" else "Qoondee",
            onClick = { onAssign(name) },
            loading = busy
        )
        if (message != null) {
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = EgGreen)
        }
    }
}
