package app.thraize.yume.feature.player

import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import app.thraize.yume.core.ui.components.ProgressRing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.player.PlayerCommand
import app.thraize.yume.core.player.PlayerCommands
import app.thraize.yume.core.player.showRoutePicker
import app.thraize.yume.core.player.currentVolume
import app.thraize.yume.core.player.setVolume
import app.thraize.yume.core.player.routePickerAvailable
import app.thraize.yume.core.player.TapZone
import app.thraize.yume.core.player.activeCue
import app.thraize.yume.core.player.activeSkip
import app.thraize.yume.core.player.buttonLabel
import app.thraize.yume.core.player.currentBrightness
import app.thraize.yume.core.player.nextSpeed
import app.thraize.yume.core.player.seekTarget
import app.thraize.yume.core.player.setBrightness
import app.thraize.yume.core.player.tapZone
import app.thraize.yume.core.ui.KeepScreenOn
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.PlatformBackHandler
import app.thraize.yume.core.ui.components.CoverImage
import app.thraize.yume.core.ui.components.PillButton
import app.thraize.yume.core.ui.components.breathing
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.formatClock
import app.thraize.yume.data.Settings
import app.thraize.yume.domain.PlayRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject
import kotlin.math.abs

/** Speed the label reads as: `1×`, `1.25×`. */
internal fun speedLabel(s: Float): String = (if (s % 1f == 0f) s.toInt().toString() else s.toString().trimEnd('0')) + "×"

private enum class Sheet { None, Options }

private enum class OptionsPage { Main, Subtitles, Translate, SubtitleStyle, Audio, Quality, Server, Speed, Sleep }

/**
 * The full player's controls, gestures and sheets. The picture itself is drawn by [PlayerHost], which morphs it between
 * the mini bar and full screen; everything that must carry on when it is shrunk lives in [PlayerSession].
 */
@Composable
internal fun PlayerContent(vm: PlayerViewModel, session: PlayerSession, motion: PlayerMotion, onCollapse: () -> Unit) {
    val c = Yume.colors
    val controller = session.controller
    val request = vm.request
    val player by controller.state.collectAsState()
    val ui by vm.state.collectAsState()
    val sess by session.session.collectAsState()
    val settings by vm.settings.state.collectAsState()
    val download by vm.download.collectAsState()
    val downloadProgress by vm.downloadProgress.collectAsState()
    val prefs = remember(vm) { vm.prefs }

    var controlsVisible by remember { mutableStateOf(true) }
    var sheet by remember { mutableStateOf(Sheet.None) }
    var page by remember { mutableStateOf(OptionsPage.Main) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var hud by remember { mutableStateOf<String?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    var boosted by remember { mutableStateOf(false) }
    val epOpen = motion.episodes.value.coerceIn(0f, 1f)
    var sideKind by remember { mutableIntStateOf(1) } // 1 brightness, 2 volume
    var sideValue by remember { mutableFloatStateOf(0f) }
    var sideShown by remember { mutableStateOf(false) }
    var sideTick by remember { mutableIntStateOf(0) }
    var subDelayMs by remember(vm) { mutableLongStateOf(prefs.subtitleDelayMs ?: 0L) }
    var maxHeight by remember(vm) { mutableStateOf<Int?>(null) }
    val currentPlayer by rememberUpdatedState(player)
    val haptics = app.thraize.yume.core.ui.rememberHaptics()
    val feel = settings.hapticsOn

    // On a desktop there is a window and a mouse: moving it wakes the controls, a click plays or pauses, a double click fills the screen.
    val window = LocalWindowControls.current
    val desktop = LocalDesktop.current
    var wakeTick by remember { mutableIntStateOf(0) }

    fun flash(text: String) { hud = text; hudTick++ }

    PlatformBackHandler(enabled = true) {
        when {
            page != OptionsPage.Main -> page = if (page == OptionsPage.Translate) OptionsPage.Subtitles else OptionsPage.Main
            sheet != Sheet.None -> sheet = Sheet.None
            motion.episodes.value > 0f -> motion.closeEpisodes()
            else -> onCollapse()
        }
    }
    KeepScreenOn(settings.keepScreenOn && player.isPlaying)

    LaunchedEffect(sess.notice) { sess.notice?.let { flash(it); session.consumeNotice() } }
    LaunchedEffect(ui.message) { ui.message?.let { flash(it) } }
    // Controls fade away a few seconds into playback.
    LaunchedEffect(controlsVisible, player.isPlaying, sheet, scrub, wakeTick) {
        if (controlsVisible && player.isPlaying && sheet == Sheet.None && scrub == null) { delay(3_500); controlsVisible = false }
    }
    LaunchedEffect(sideTick) { if (sideTick > 0) { delay(1_000); sideShown = false } }
    LaunchedEffect(hudTick) { if (hudTick > 0) { delay(1_000); hud = null } }
    LaunchedEffect(sess.upNext) { if (sess.upNext != null) controlsVisible = false }

    fun seekBy(sign: Int) {
        if (feel) haptics.tick()
        controller.seekTo(seekTarget(player.positionMs, sign * settings.skipSeconds * 1000L, player.durationMs))
        flash((if (sign < 0) "−" else "+") + settings.skipSeconds + "s")
    }

    var level by remember { mutableFloatStateOf(currentVolume()) }
    var beforeMute by remember { mutableFloatStateOf(1f) }
    /** The control bar shows the level itself; without it on screen the gauge at the side does. */
    fun volume(to: Float) {
        if (level > 0f) beforeMute = level
        setVolume(to.coerceIn(0f, 1f))
        level = currentVolume()
        if (!controlsVisible || !desktop) { sideKind = 2; sideValue = level; sideShown = true; sideTick++ }
    }
    fun toggleMute() { if (currentVolume() > 0f) volume(0f) else volume(beforeMute) }
    fun toggleSubtitles() {
        val on = !vm.settings.value.showSubtitles
        vm.settings.update { it.copy(showSubtitles = on) }
        flash(if (on) "Subtitles on" else "Subtitles off")
    }

    // Keyboard shortcuts (desktop).
    LaunchedEffect(session, vm) {
        PlayerCommands.flow.collect { command ->
            when (command) {
                PlayerCommand.TogglePlay -> if (currentPlayer.playWhenReady) controller.pause() else controller.play()
                PlayerCommand.Back -> seekBy(-1)
                PlayerCommand.Forward -> seekBy(1)
                PlayerCommand.VolumeUp -> volume(currentVolume() + 0.05f)
                PlayerCommand.VolumeDown -> volume(currentVolume() - 0.05f)
                PlayerCommand.Mute -> toggleMute()
                PlayerCommand.Next -> session.playNext()
                PlayerCommand.Skip -> session.skipNow()
                PlayerCommand.Subtitles -> toggleSubtitles()
            }
        }
    }

    val skip = activeSkip(request.skipTimes, player.positionMs / 1000.0, settings.skipIntro, settings.skipOutro)
    val cue = if (settings.showSubtitles && ui.track != null) activeCue(ui.shownCues, player.positionMs - subDelayMs) else null
    // Underneath: the original line when a translation is on and asked for, otherwise the chosen second language.
    val cue2 = when {
        !settings.showSubtitles -> null
        ui.translated.isNotEmpty() && settings.translateKeepOriginal -> activeCue(ui.cues, player.positionMs - subDelayMs)
        ui.track2 != null -> activeCue(ui.cues2, player.positionMs - subDelayMs)
        else -> null
    }

    Box(
        if (window == null) Modifier.fillMaxSize()
        else Modifier.fillMaxSize()
            .pointerHoverIcon(if (!controlsVisible && sheet == Sheet.None && epOpen < 0.05f) window.hiddenPointer else androidx.compose.ui.input.pointer.PointerIcon.Default)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var last = Offset.Unspecified
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val at = event.changes.firstOrNull()?.position ?: continue
                        // Only a real movement counts: the picture changing under a resting mouse also sends events.
                        if (event.type == PointerEventType.Move && last != Offset.Unspecified && at != last) { controlsVisible = true; wakeTick++ }
                        last = at
                    }
                }
            },
    ) {
        // Touch layer. Tap: show or hide the controls. Double-tap: jump back or forward. Hold: play at double speed while held.
        // Drag sideways: scrub. Left side up or down: brightness, right side: volume. In the middle, drag down to fold the
        // player into the mini bar and drag up to raise the episodes; both follow the finger and settle with its speed.
        var size by remember { mutableStateOf(IntSize.Zero) }
        var dragMode by remember { mutableIntStateOf(0) } // 0 undecided, 1 scrub, 2 brightness, 3 ignore, 4 shrink
        var dragFraction by remember { mutableFloatStateOf(0f) }
        var dragBrightness by remember { mutableFloatStateOf(0.5f) }
        var dragV by remember { mutableFloatStateOf(0f) }
        var dragVolume by remember { mutableFloatStateOf(0.5f) }
        val tracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { size = it }
                // The wheel over the picture is the volume.
                .then(if (window == null) Modifier else Modifier.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val by = if (event.type == PointerEventType.Scroll) event.changes.firstOrNull()?.scrollDelta?.y ?: 0f else 0f
                            if (by != 0f) { volume(currentVolume() - 0.05f * by.coerceIn(-1f, 1f)); event.changes.forEach { it.consume() } }
                        }
                    }
                })
                .pointerInput(settings.skipSeconds, settings.gestureDoubleTap, settings.gestureHold, window) {
                    detectTapGestures(
                        onPress = {
                            val held = withTimeoutOrNull(450) { tryAwaitRelease() } == null
                            if (held && settings.gestureHold && currentPlayer.isPlaying) {
                                boosted = true
                                controller.setSpeed(2f)
                                tryAwaitRelease()
                                boosted = false
                                controller.setSpeed(prefs.speed ?: settings.defaultSpeed)
                            }
                        },
                        onTap = {
                            if (window == null) controlsVisible = !controlsVisible
                            else if (currentPlayer.playWhenReady) controller.pause() else controller.play()
                        },
                        onDoubleTap = { at ->
                            if (window != null) window.toggleFullscreen()
                            else if (settings.gestureDoubleTap) when (tapZone(at.x, size.width.toFloat())) {
                                TapZone.Back -> seekBy(-1)
                                TapZone.Forward -> seekBy(1)
                                TapZone.Center -> if (currentPlayer.playWhenReady) controller.pause() else controller.play()
                            }
                        },
                    )
                }
                .pointerInput(settings.gestureScrub, settings.gestureBrightness, settings.gestureVolume, settings.gestureVertical) {
                    detectDragGestures(
                        onDragStart = { at: Offset ->
                            dragMode = 0; dragV = 0f; tracker.resetTracking()
                            dragFraction = if (currentPlayer.durationMs > 0) currentPlayer.positionMs.toFloat() / currentPlayer.durationMs else 0f
                            dragBrightness = currentBrightness()
                            dragVolume = currentVolume()
                            if (at.x > size.width * 0.97f) dragMode = 3 // the very edge belongs to the system
                        },
                        onDragEnd = {
                            if (dragMode == 1 && currentPlayer.durationMs > 0) controller.seekTo((dragFraction * currentPlayer.durationMs).toLong())
                            if (dragMode == 4) {
                                val vy = tracker.calculateVelocity().y
                                if (dragV > 0) motion.settleExpansion(-vy / (size.height * 0.75f)) { open -> if (open) session.expand() else onCollapse() }
                                else motion.settleEpisodes(-vy / (size.height * 0.6f))
                            }
                            dragMode = 0; scrub = null
                        },
                        onDragCancel = { if (dragMode == 4) { motion.settleExpansion(0f) { }; motion.settleEpisodes(0f) }; dragMode = 0; scrub = null },
                    ) { change, delta ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (dragMode == 0) {
                            dragMode = when {
                                abs(delta.x) > abs(delta.y) -> if (settings.gestureScrub) 1 else 3
                                change.position.x < size.width * 0.3f -> if (settings.gestureBrightness) 2 else 3
                                change.position.x > size.width * 0.7f -> if (settings.gestureVolume) 5 else 3
                                else -> if (settings.gestureVertical) 4 else 3
                            }
                        }
                        when (dragMode) {
                            1 -> {
                                // A full width is one minute and a half, so the movement stays fine.
                                val span = (90_000f / currentPlayer.durationMs.coerceAtLeast(1)).coerceAtMost(1f)
                                dragFraction = (dragFraction + delta.x / size.width * span).coerceIn(0f, 1f)
                                scrub = dragFraction
                                hud = formatClock((dragFraction * currentPlayer.durationMs).toLong()); hudTick++
                            }
                            2 -> {
                                dragBrightness = (dragBrightness - delta.y / size.height * 1.4f).coerceIn(0.02f, 1f)
                                setBrightness(dragBrightness)
                                sideKind = 1; sideValue = dragBrightness; sideShown = true; sideTick++
                            }
                            5 -> {
                                dragVolume = (dragVolume - delta.y / size.height * 1.4f).coerceIn(0f, 1f)
                                setVolume(dragVolume)
                                sideKind = 2; sideValue = dragVolume; sideShown = true; sideTick++
                            }
                            4 -> {
                                dragV += delta.y
                                motion.dragging = true
                                if (dragV > 0) { motion.dragExpansion(1f - dragV / (size.height * 0.75f)); motion.dragEpisodes(0f) }
                                else { motion.dragExpansion(1f); motion.dragEpisodes(-dragV / (size.height * 0.6f)) }
                            }
                        }
                        change.consume()
                    }
                },
        )

        val clearOfBar = if (desktop) 112.dp else 150.dp // the desktop's controls are a single slim row
        // Subtitles are drawn by the app, so they look and behave the same for streams and saved files.
        if ((cue != null || cue2 != null) && epOpen < 0.05f) {
            // Where the picture ends: in portrait it is a 16:9 band in the middle of the screen, so the lines sit just inside its
            // bottom edge instead of at the bottom of the screen. Filling the screen (landscape, or Fill), they clear the controls.
            val density = androidx.compose.ui.platform.LocalDensity.current
            val target = with(density) {
                val bandHeight = size.width * 9f / 16f
                if (size.width > 0 && !player.fill && size.height > bandHeight * 1.25f) ((size.height - bandHeight) / 2f).toDp() + 14.dp
                else if (controlsVisible) clearOfBar else 40.dp
            }
            val lift by androidx.compose.animation.core.animateDpAsState(target + (settings.subtitleLift * 120).dp, label = "subtitle-lift")
            SubtitleLines(
                primary = cue?.text, secondary = cue2?.text, settings = settings, italic = cue?.italic == true,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = lift, start = 28.dp, end = 28.dp),
                // A desktop screen is watched from further away than a phone: there the lines grow with the picture.
                scale = if (window == null) 1f else with(density) { (size.width.toDp() / 900.dp).coerceIn(1f, 2.4f) },
            )
        }

        // Quiet feedback: a glass pill in the middle for seeks, brightness, notices.
        AnimatedVisibility(hud != null, Modifier.align(Alignment.Center), enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
            Text(
                hud.orEmpty(), style = YumeType.sectionTitle, color = Color.White,
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)).border(1.dp, Glass.edge, CircleShape).padding(horizontal = 20.dp, vertical = 11.dp),
            )
        }
        AnimatedVisibility(
            sideShown, Modifier.align(if (sideKind == 1) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 26.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) { SideSlider(sideValue, if (sideKind == 1) YumeIcons.Sun else YumeIcons.Volume) }
        if (boosted) {
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).border(1.dp, Glass.edge, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(YumeIcons.ChevronsRight, null, tint = c.accent, modifier = Modifier.size(16.dp))
                Text("2× speed", style = YumeType.chip, color = Color.White)
            }
        }

        if (skip != null && player.durationMs > 0) {
            GlassPill(
                label = skip.kind.buttonLabel(), icon = YumeIcons.SkipNext, accent = true,
                onClick = { if (feel) haptics.soft(); controller.seekTo(skip.endSec * 1000L); controlsVisible = true },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 24.dp, bottom = if (controlsVisible) clearOfBar else 40.dp),
            )
        }

        AnimatedVisibility(controlsVisible, Modifier.graphicsLayer { alpha = 1f - epOpen }, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                if (!desktop) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
                Box(Modifier.fillMaxWidth().height(170.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(230.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f)))))

                // top bar
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassButton(YumeIcons.ChevronDown, "Minimize", onCollapse)
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(request.title, style = YumeType.heroTitle.copy(fontSize = 18.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        request.subtitle?.let { Text(it, style = YumeType.small, color = Glass.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    DownloadButton(
                        item = download, progress = download?.let { downloadProgress[it.id] } ?: 0f,
                        onSave = { vm.saveEpisode(player.audioTracks.getOrNull(player.audioIndex)?.language) }, onPause = { vm.pauseDownload() }, onSaved = { flash("Saved on this device") },
                    )
                    if (!desktop) GlassButton(YumeIcons.Tune, "Options", { sheet = Sheet.Options })
                }

                // centre controls: a desktop has them in the bar below, and a click on the picture
                if (!desktop) Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                    GlassButton(YumeIcons.Rewind, "Back ${settings.skipSeconds} seconds", { seekBy(-1) }, size = 58)
                    Box(
                        Modifier.size(84.dp).then(if (player.buffering && player.error == null) Modifier.breathing() else Modifier)
                            .shadow(18.dp, CircleShape, ambientColor = Color.Transparent, spotColor = Color.Black).clip(CircleShape).background(Color.White)
                            .clickable(role = Role.Button, onClickLabel = if (player.playWhenReady) "Pause" else "Play") { if (feel) haptics.tick(); if (player.playWhenReady) controller.pause() else controller.play() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (player.playWhenReady) YumeIcons.Pause else YumeIcons.Play, null, tint = Color(0xFF111016), modifier = Modifier.size(38.dp)) }
                    GlassButton(YumeIcons.Forward, "Forward ${settings.skipSeconds} seconds", { seekBy(1) }, size = 58)
                }

                // bottom: seek bar with its times, then the row of secondary controls
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 14.dp)) {
                    val shown = scrub?.let { (it * player.durationMs).toLong() } ?: player.positionMs
                    if (!desktop) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatClock(shown), style = YumeType.chip, color = Color.White)
                        Spacer(Modifier.weight(1f))
                        Text("−" + formatClock((player.durationMs - shown).coerceAtLeast(0)), style = YumeType.chip, color = Glass.textSoft)
                    }
                    val fraction = scrub ?: if (player.durationMs > 0) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
                    SeekBar(
                        fraction = fraction,
                        buffered = if (player.durationMs > 0) (player.bufferedMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f,
                        onScrub = { scrub = it },
                        onCommit = { f -> scrub = null; if (feel) haptics.tick(); if (player.durationMs > 0) controller.seekTo((f * player.durationMs).toLong()) },
                        timeAt = if (window != null && player.durationMs > 0) ({ f -> formatClock((f * currentPlayer.durationMs).toLong()) }) else null,
                        chapters = if (player.durationMs > 0) request.skipTimes.map { (it.startSec * 1000f / player.durationMs).coerceIn(0f, 1f) to (it.endSec * 1000f / player.durationMs).coerceIn(0f, 1f) } else emptyList(),
                    )
                    // A desktop's one bar: what plays on the left, what it looks like on the right.
                    if (desktop) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PlayerIcon(if (player.playWhenReady) YumeIcons.Pause else YumeIcons.Play, if (player.playWhenReady) "Pause (Space)" else "Play (Space)", size = 26) { if (player.playWhenReady) controller.pause() else controller.play() }
                        PlayerIcon(YumeIcons.Rewind, "Back ${settings.skipSeconds} seconds (←)") { seekBy(-1) }
                        PlayerIcon(YumeIcons.Forward, "Forward ${settings.skipSeconds} seconds (→)") { seekBy(1) }
                        if (ui.hasNext) PlayerIcon(YumeIcons.SkipNext, if (ui.nextLoading) "Loading…" else "Next episode (N)") { session.playNext() }
                        VolumeControl(level, onChange = { volume(it) }, onMute = { toggleMute() })
                        Text(formatClock(shown), style = YumeType.chip, color = Color.White, modifier = Modifier.padding(start = 16.dp))
                        Text("  /  " + formatClock(player.durationMs), style = YumeType.chip, color = Glass.textSoft)
                        Spacer(Modifier.weight(1f))
                        if (ui.episodes.size > 1) PlayerIcon(YumeIcons.Film, "Episodes") { motion.openEpisodes() }
                        if (request.subtitles.isNotEmpty()) PlayerIcon(YumeIcons.Subtitles, if (settings.showSubtitles) "Hide subtitles (C)" else "Show subtitles (C)", active = settings.showSubtitles) { toggleSubtitles() }
                        PlayerIcon(YumeIcons.Tune, "Options") { sheet = Sheet.Options }
                        PlayerIcon(YumeIcons.Pip, "Small window") { controller.enterPictureInPicture() }
                        if (window != null) PlayerIcon(if (window.fullscreen) YumeIcons.ExitFullscreen else YumeIcons.Fullscreen, if (window.fullscreen) "Leave full screen (F)" else "Full screen (F)") { window.toggleFullscreen() }
                    }
                    else Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ui.episodes.size > 1) GlassPill("Episodes", { motion.openEpisodes() }, icon = YumeIcons.Film)
                        if (ui.hasNext) GlassPill(if (ui.nextLoading) "Loading…" else "Next", { session.playNext() }, icon = YumeIcons.SkipNext, description = "Next episode")
                        Spacer(Modifier.weight(1f))
                        if (routePickerAvailable) GlassPill(null, { showRoutePicker() }, icon = YumeIcons.Airplay, description = "AirPlay")
                        GlassPill(null, { controller.enterPictureInPicture() }, icon = YumeIcons.Pip, description = "Picture in picture")
                        if (window != null) GlassPill(
                            null, { window.toggleFullscreen() }, icon = if (window.fullscreen) YumeIcons.ExitFullscreen else YumeIcons.Fullscreen,
                            description = if (window.fullscreen) "Leave full screen" else "Full screen",
                        )
                    }
                }
            }
        }

        // With no big button in the middle to breathe, a wait for the stream shows its own ring.
        if (desktop && player.buffering && player.error == null && hud == null) {
            val spin by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
            ProgressRing(0.28f, Modifier.align(Alignment.Center).size(54.dp).graphicsLayer { rotationZ = spin }, color = Color.White, track = Color.White.copy(alpha = 0.2f), strokeWidth = 4.dp)
        }

        // "Up next": a few seconds after an episode ends. The next picture with the countdown ringed over it, and a way out.
        sess.upNext?.let { left ->
            val next = ui.episodes.filter { it.number > (request.episode ?: 0) }.minByOrNull { it.number }
            val queued = sess.queueNext
            val shape = RoundedCornerShape(24.dp)
            Row(
                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).widthIn(max = 440.dp).fillMaxWidth()
                    .clip(shape).background(Glass.sheet).border(1.dp, Glass.edge, shape).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))) {
                    CoverImage(url = if (queued != null) queued.coverUrl else next?.thumbnail, seed = if (queued != null) queued.animeId.toString() else "ep${next?.number ?: 0}", modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                        ProgressRing(progress = left / 5f, modifier = Modifier.size(46.dp), color = Color.White, track = Color.White.copy(alpha = 0.25f), strokeWidth = 3.dp) {
                            Text("$left", style = YumeType.sectionTitle, color = Color.White)
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (queued != null) "NEXT IN YOUR QUEUE" else "UP NEXT", style = YumeType.small.copy(letterSpacing = 1.2.sp), color = Glass.textSoft)
                    Text(queued?.title ?: next?.let { "Episode ${it.number}" } ?: "Next episode", style = YumeType.sectionTitle, color = Color.White, maxLines = 1)
                    if (queued == null) next?.title?.let { Text(it, style = YumeType.small, color = Glass.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(Yume.colors.accent).clickable(role = Role.Button) { session.playNext() }.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(YumeIcons.Play, null, tint = Yume.colors.onAccent, modifier = Modifier.size(16.dp))
                            Text("Play now", style = YumeType.button, color = Yume.colors.onAccent)
                        }
                        Text(
                            "Cancel", style = YumeType.button, color = Glass.textSoft,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { session.cancelCountdown(); controlsVisible = true }.padding(horizontal = 10.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }

        // A stream that will not play, once every server has been tried.
        if (player.error != null && sess.serverIndex + 1 >= sess.servers.size) {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp).clip(RoundedCornerShape(26.dp)).background(Glass.sheet).border(1.dp, Glass.edge, RoundedCornerShape(26.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Can't play this", style = YumeType.sectionTitle, color = Color.White)
                Text(player.error.orEmpty(), style = YumeType.caption, color = Glass.textSoft, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(onClick = { session.retry() }, text = "Retry", icon = YumeIcons.Refresh)
                    GlassPill("Close", { session.close() })
                }
            }
        }

        val subtitleName = if (!settings.showSubtitles || ui.track == null) "Off" else request.subtitles.firstOrNull { it.url == ui.track?.url }?.label ?: "On"
        val sizeNames = listOf(0.8f to "Small", 1f to "Normal", 1.25f to "Large", 1.5f to "Huge")
        val optionsTitle = when (page) {
            OptionsPage.Main -> "Playback"; OptionsPage.Subtitles -> "Subtitles"; OptionsPage.SubtitleStyle -> "Subtitle style"; OptionsPage.Audio -> "Audio"
            OptionsPage.Quality -> "Quality"; OptionsPage.Server -> "Server"; OptionsPage.Speed -> "Speed"; OptionsPage.Sleep -> "Sleep timer"
            OptionsPage.Translate -> "Translate"
        }
        PlayerSheet(
            visible = sheet == Sheet.Options, onDismiss = { sheet = Sheet.None; page = OptionsPage.Main }, title = optionsTitle,
            onBack = if (page == OptionsPage.Main) null else ({ page = if (page == OptionsPage.Translate) OptionsPage.Subtitles else OptionsPage.Main }),
        ) {
            when (page) {
                OptionsPage.Main -> {
                    OptionGroup {
                        NavOption(YumeIcons.Info, "Subtitles", subtitleName, { page = OptionsPage.Subtitles })
                        NavOption(YumeIcons.Tune, "Subtitle style", sizeNames.firstOrNull { it.first == settings.subtitleSize }?.second ?: "Normal", { page = OptionsPage.SubtitleStyle })
                        if (player.audioTracks.size > 1) NavOption(YumeIcons.Sparkle, "Audio", player.audioTracks.getOrNull(player.audioIndex)?.label ?: "", { page = OptionsPage.Audio })
                        if (ui.heights.size > 1) NavOption(YumeIcons.Picture, "Quality", maxHeight?.let { "${it}p" } ?: "Auto", { page = OptionsPage.Quality })
                        if (sess.servers.size > 1) NavOption(YumeIcons.Globe, "Server", if (sess.serverIndex == 0) "Default" else "Server ${sess.serverIndex}", { page = OptionsPage.Server })
                        NavOption(YumeIcons.Flame, "Speed", speedLabel(player.speed), { page = OptionsPage.Speed })
                        NavOption(YumeIcons.Moon, "Sleep timer", if (sess.sleepAt > 0) "On" else "Off", { page = OptionsPage.Sleep }, divider = false)
                    }
                    OptionGroup { SwitchOption(YumeIcons.ZoomIn, "Fill the screen", player.fill) { controller.setFill(it) } }
                }
                OptionsPage.Subtitles -> {
                    OptionGroup {
                        PickOption("Off", ui.track == null || !settings.showSubtitles, { vm.selectTrack(null); vm.settings.update { it.copy(showSubtitles = false) } }, divider = request.subtitles.isNotEmpty())
                        request.subtitles.forEachIndexed { i, t ->
                            PickOption(t.label, settings.showSubtitles && ui.track?.url == t.url, { vm.selectTrack(t); vm.settings.update { it.copy(showSubtitles = true, subtitleLanguage = t.language) } }, divider = i < request.subtitles.lastIndex)
                        }
                    }
                    if (request.subtitles.isEmpty()) Text("No subtitle files for this episode.", style = YumeType.small, color = Glass.textSoft, modifier = Modifier.padding(start = 6.dp))
                    ui.subtitleNote?.let { Text(it, style = YumeType.small, color = Yume.colors.statusHiatus, modifier = Modifier.padding(start = 6.dp)) }
                    if (request.subtitles.isNotEmpty()) OptionGroup {
                        val lang = app.thraize.yume.data.SubtitleTranslator.Languages.firstOrNull { it.code == settings.subtitleTranslateTo }?.name
                        NavOption(YumeIcons.Globe, "Translate to", when { lang == null -> "Off"; ui.translating -> "$lang…"; else -> lang }, { page = OptionsPage.Translate }, divider = false)
                    }
                    if (request.subtitles.size > 1) OptionGroup("Second language, shown underneath") {
                        PickOption("None", ui.track2 == null, { vm.selectSecondTrack(null) }, divider = true)
                        request.subtitles.filter { it.url != ui.track?.url }.let { others ->
                            others.forEachIndexed { i, t -> PickOption(t.label, ui.track2?.url == t.url, { vm.selectSecondTrack(t) }, divider = i < others.lastIndex) }
                        }
                    }
                }
                OptionsPage.Translate -> {
                    val current = settings.subtitleTranslateTo
                    when {
                        ui.translating -> Text("Translating this episode's subtitles…", style = YumeType.small, color = Glass.textSoft, modifier = Modifier.padding(start = 6.dp))
                        ui.translateNote != null -> Text(ui.translateNote.orEmpty(), style = YumeType.small, color = Yume.colors.statusHiatus, modifier = Modifier.padding(start = 6.dp))
                        else -> Text("Lines are translated by Google Translate as each episode opens. Names and jokes may come out odd.", style = YumeType.small, color = Glass.textSoft, modifier = Modifier.padding(start = 6.dp))
                    }
                    OptionGroup { SwitchOption(YumeIcons.Info, "Keep the original underneath", settings.translateKeepOriginal) { v -> vm.settings.update { it.copy(translateKeepOriginal = v) } } }
                    OptionGroup {
                        PickOption("Off", current == null, { vm.setTranslation(null) }, divider = true)
                        val langs = app.thraize.yume.data.SubtitleTranslator.Languages
                        langs.forEachIndexed { i, l -> PickOption(l.name, current == l.code, { vm.setTranslation(l.code) }, divider = i < langs.lastIndex) }
                    }
                }
                OptionsPage.SubtitleStyle -> {
                    // A live preview: this is how the lines will look.
                    Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(Color(0xFF2B3A55), Color(0xFF0E131C)))), contentAlignment = Alignment.BottomCenter) {
                        SubtitleLines("This is how subtitles will look.", if (ui.track2 != null) "Así se verán los subtítulos." else null, settings, Modifier.padding(bottom = 12.dp + (settings.subtitleLift * 40).dp))
                    }
                    OptionGroup("Text") {
                        val idx = sizeNames.indexOfFirst { it.first == settings.subtitleSize }.coerceAtLeast(1)
                        StepOption("Size", sizeNames[idx].second, { vm.settings.update { it.copy(subtitleSize = sizeNames[(idx - 1).coerceAtLeast(0)].first) } }, { vm.settings.update { it.copy(subtitleSize = sizeNames[(idx + 1).coerceAtMost(sizeNames.lastIndex)].first) } })
                        val fonts = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono")
                        fonts.forEachIndexed { i, (key, label) -> PickOption(label, settings.subtitleFont == key, { vm.settings.update { it.copy(subtitleFont = key) } }, divider = true) }
                        val colors = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan")
                        colors.forEachIndexed { i, (key, label) -> PickOption(label, settings.subtitleColor == key, { vm.settings.update { it.copy(subtitleColor = key) } }, divider = i < colors.lastIndex) }
                    }
                    OptionGroup("Background") {
                        val levels = listOf(0f to "None", 0.35f to "Light", 0.55f to "Medium", 0.8f to "Dark")
                        val li = levels.indexOfFirst { it.first >= settings.subtitleBackground - 0.01f }.let { if (it < 0) levels.lastIndex else it }
                        StepOption("Box", levels[li].second, { vm.settings.update { it.copy(subtitleBackground = levels[(li - 1).coerceAtLeast(0)].first) } }, { vm.settings.update { it.copy(subtitleBackground = levels[(li + 1).coerceAtMost(levels.lastIndex)].first) } })
                        SwitchOption(YumeIcons.Sparkle, "Glow around letters", settings.subtitleOutline) { on -> vm.settings.update { it.copy(subtitleOutline = on) } }
                    }
                    OptionGroup("Placement") {
                        StepOption("Height", if (settings.subtitleLift < 0.05f) "Low" else if (settings.subtitleLift < 0.6f) "Middle" else "High",
                            { vm.settings.update { it.copy(subtitleLift = (it.subtitleLift - 0.5f).coerceAtLeast(0f)) } }, { vm.settings.update { it.copy(subtitleLift = (it.subtitleLift + 0.5f).coerceAtMost(1f)) } })
                        StepOption(
                            "Timing", if (subDelayMs == 0L) "In sync" else (if (subDelayMs > 0) "+" else "−") + "${abs(subDelayMs) / 1000.0}s",
                            { subDelayMs -= 500; vm.rememberSubtitleDelay(subDelayMs) }, { subDelayMs += 500; vm.rememberSubtitleDelay(subDelayMs) }, divider = false,
                        )
                    }
                }
                OptionsPage.Audio -> OptionGroup {
                    player.audioTracks.forEachIndexed { i, a -> PickOption(a.label, player.audioIndex == a.index, { controller.selectAudio(a.index); vm.rememberAudio(a.language) }, divider = i < player.audioTracks.lastIndex) }
                }
                OptionsPage.Quality -> OptionGroup {
                    PickOption("Auto", maxHeight == null, { maxHeight = null; vm.qualityCap = null; controller.setMaxHeight(null) }, detail = if (window == null) "Adapts to your connection" else "The best there is")
                    ui.heights.forEachIndexed { i, h -> PickOption("${h}p", maxHeight == h, { maxHeight = h; vm.qualityCap = h; controller.setMaxHeight(h) }, divider = i < ui.heights.lastIndex) }
                }
                OptionsPage.Server -> OptionGroup {
                    sess.servers.forEachIndexed { i, s ->
                        PickOption(if (i == 0) "Default" else "${s.provider.ifBlank { "Server" }} $i", sess.serverIndex == i, { session.switchServer(i) }, divider = i < sess.servers.lastIndex)
                    }
                }
                OptionsPage.Speed -> OptionGroup {
                    Settings.SpeedChoices.forEachIndexed { i, s -> PickOption(speedLabel(s) + if (s == 1f) "  ·  Normal" else "", player.speed == s, { controller.setSpeed(s); vm.rememberSpeed(s) }, divider = i < Settings.SpeedChoices.lastIndex) }
                }
                OptionsPage.Sleep -> OptionGroup {
                    PickOption("Off", sess.sleepAt == 0L, { session.setSleepTimer(null) })
                    val minutes = listOf(15, 30, 60)
                    minutes.forEachIndexed { i, m -> PickOption("In $m minutes", false, { session.setSleepTimer(m); flash("Pausing in $m min"); page = OptionsPage.Main }, divider = i < minutes.lastIndex) }
                }
            }
        }

        EpisodePanel(motion, Modifier.fillMaxSize()) {
            val state = androidx.compose.foundation.lazy.grid.rememberLazyGridState(initialFirstVisibleItemIndex = ui.episodes.indexOfFirst { it.number == request.episode }.coerceAtLeast(0))
            EpisodeGrid(state, ui.episodes, request.episode) { number -> motion.closeEpisodes(); session.playEpisode(number) }
        }
    }
}

/** Every episode as a grid of big pictures; the one playing is ringed. Scrolls on its own, so it can hold hundreds. */
@Composable
private fun EpisodeGrid(state: androidx.compose.foundation.lazy.grid.LazyGridState, episodes: List<app.thraize.yume.data.source.EpisodeInfo>, current: Int?, onPick: (Int) -> Unit) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(if (LocalDesktop.current) 220.dp else 168.dp),
        state = state,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp),
    ) {
        items(episodes.size, key = { episodes[it].number }) { i ->
            val e = episodes[i]
            EpisodeTile(e.number, e.title, e.thumbnail, current = e.number == current, onClick = { onPick(e.number) })
        }
    }
}
