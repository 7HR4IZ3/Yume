package app.thraize.yume.feature.player

import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.player.PlayerSurface
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How far the player is open, as two numbers the fingers drive directly and springs settle:
 * [expansion] runs from 0 (the mini bar above the dock) to 1 (full screen), [episodes] from 0 (hidden) to 1 (the episode
 * panel fully up). Everything on screen is worked out from these two, so it morphs instead of cutting between states.
 */
@Stable
class PlayerMotion(private val scope: CoroutineScope) {
    val expansion = Animatable(0f)
    val episodes = Animatable(0f)

    /** A finger is moving one of the two right now; the springs wait for it to let go. */
    var dragging by mutableStateOf(false)

    /** Where [expansion] is heading, so a state change that agrees with a fling doesn't restart it without its speed. */
    var target = 0f
        private set

    private val settle = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

    fun dragExpansion(value: Float) { scope.launch { expansion.snapTo(value.coerceIn(0f, 1f)) } }
    fun dragEpisodes(value: Float) { scope.launch { episodes.snapTo(value.coerceIn(0f, 1f)) } }

    /** Lets go of the player at [velocity] (fraction of the travel per second, positive = opening): it flies to whichever end it was heading for. */
    fun settleExpansion(velocity: Float, onSettled: (expanded: Boolean) -> Unit) {
        dragging = false
        val open = if (abs(velocity) > 1.2f) velocity > 0 else expansion.value > 0.5f
        target = if (open) 1f else 0f
        onSettled(open)
        scope.launch { expansion.animateTo(if (open) 1f else 0f, settle, initialVelocity = velocity) }
    }

    fun settleEpisodes(velocity: Float) {
        dragging = false
        val open = if (abs(velocity) > 1.2f) velocity > 0 else episodes.value > 0.35f
        scope.launch { episodes.animateTo(if (open) 1f else 0f, settle, initialVelocity = velocity) }
    }

    fun openEpisodes() { scope.launch { episodes.animateTo(1f, settle) } }
    fun closeEpisodes() { scope.launch { episodes.animateTo(0f, settle) } }
    fun animateExpansion(to: Float) { target = to; scope.launch { expansion.animateTo(to, settle) } }
}

/** The desktop's folded player: how wide it is, and the strip of words and buttons under its picture. */
private val MINI_CARD_WIDTH = 344.dp
private val MINI_CARD_WORDS = 64.dp

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun lerpRect(a: Rect, b: Rect, t: Float) = Rect(lerpF(a.left, b.left, t), lerpF(a.top, b.top, t), lerpF(a.right, b.right, t), lerpF(a.bottom, b.bottom, t))

/**
 * The one player of the app, drawn over every screen. Collapsed, it is a bar above the dock with the live picture in it;
 * open, it is the full player. In between, the picture, the backdrop and the corners are all interpolated, so pulling it
 * down shrinks the very same picture into the bar (and tapping the bar grows it back) like YouTube does.
 *
 * In a desktop window it folds into a card at the bottom right instead, the picture over its words, out of the page's way.
 *
 * [miniBottom] is the gap left under the bar for the dock; [hideMini] tucks the bar away while a sheet needs the space.
 */
@Composable
fun PlayerHost(miniBottom: Dp, hideMini: Boolean, session: PlayerSession = koinInject()) {
    val vm by session.current.collectAsState()
    val minimized by session.minimized.collectAsState()
    val scope = rememberCoroutineScope()
    val motion = remember { PlayerMotion(scope) }
    val current = vm

    // Opening an episode grows the player out of the bar; minimizing from a button folds it back.
    LaunchedEffect(minimized, current) {
        if (current == null) { motion.animateExpansion(0f); motion.episodes.snapTo(0f); return@LaunchedEffect }
        val want = if (minimized) 0f else 1f
        if (!motion.dragging && motion.target != want) motion.animateExpansion(want)
        if (minimized) motion.closeEpisodes()
    }
    if (current == null) return

    // The popup window (Android picture-in-picture) shows the activity itself, so the picture and its subtitles are drawn here.
    val inPip by app.thraize.yume.core.util.AppLifecycle.inPip.collectAsState()
    if (inPip) { PipView(current, session); return }

    val controller = session.controller
    val player by controller.state.collectAsState()
    var swipeX by remember { mutableFloatStateOf(0f) }
    val swipeAnim by animateFloatAsState(swipeX, label = "mini-swipe")
    val desktop = LocalDesktop.current
    val hidden by animateFloatAsState(if (hideMini && minimized) 1f else 0f, label = "mini-hide")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val landscape = w > h
        // Springs overshoot a hair past their ends; the shapes are worked out from the clamped values.
        val e = motion.expansion.value.coerceIn(0f, 1f)
        val p = motion.episodes.value.coerceIn(0f, 1f)
        val navBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
        val statusTop = WindowInsets.statusBars.getTop(density).toFloat()

        val geometry = with(density) {
            val barH = 72.dp.toPx()
            val side = 16.dp.toPx()
            val barBottom = h - navBottom - miniBottom.toPx()
            val inset = 8.dp.toPx()
            val cardW = MINI_CARD_WIDTH.toPx()
            val cardVideoH = (cardW - 2 * inset) * 9f / 16f
            val bar = if (desktop) Rect(w - side - cardW, barBottom - MINI_CARD_WORDS.toPx() - cardVideoH - inset, w - side, barBottom)
            else Rect(side, barBottom - barH, w - side, barBottom)
            val miniVideo = if (desktop) Rect(bar.left + inset, bar.top + inset, bar.right - inset, bar.top + inset + cardVideoH)
            else Rect(bar.left + inset, bar.top + inset, bar.left + inset + 100.dp.toPx(), bar.top + inset + 56.dp.toPx())
            // Full screen the picture is a 16:9 band in the middle in portrait, the whole screen in landscape or when filling.
            val band = w * 9f / 16f
            val portraitBand = !landscape && band * 1.25f < h
            val fullVideo = if (!portraitBand || player.fill) Rect(0f, 0f, w, h) else Rect(0f, (h - band) / 2f, w, (h + band) / 2f)
            // With the episode panel up, the picture glides to the top: a band under the status bar in portrait, a small
            // centred frame in landscape, so it keeps playing above the list.
            val episodesVideo = if (landscape) {
                val k = 0.42f
                Rect(w * (1 - k) / 2f, statusTop + 10.dp.toPx(), w * (1 + k) / 2f, statusTop + 10.dp.toPx() + h * k)
            } else Rect(0f, statusTop, w, statusTop + band)
            Triple(bar, miniVideo, lerpRect(fullVideo, episodesVideo, p))
        }
        val (bar, miniVideo, openVideo) = geometry
        val hideDy = hidden * (h - bar.top)
        val card = lerpRect(bar, Rect(0f, 0f, w, h), e)
        val video = lerpRect(miniVideo, openVideo, e)
        val miniAlpha = ((1f - e * 4f).coerceIn(0f, 1f)) * (1f - abs(swipeAnim) / w).coerceIn(0f, 1f) * (1f - hidden)
        val fullAlpha = ((e - 0.55f) / 0.45f).coerceIn(0f, 1f)
        val dx = swipeAnim * (1f - e)

        fun Modifier.at(r: Rect, extraY: Float = 0f) = this
            .offset { IntOffset((r.left + dx).roundToInt(), (r.top + extraY).roundToInt()) }
            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })

        // The backdrop: the bar's dark card growing into the black of the player.
        val cardShape = RoundedCornerShape(lerpF(22f, 0f, e).dp)
        Box(
            Modifier.at(card, hideDy * (1f - e))
                .graphicsLayer { alpha = if (e > 0.01f) 1f else miniAlpha.coerceAtLeast(0.001f) }
                .shadow(lerpF(18f, 0f, e).dp, cardShape, ambientColor = Color.Transparent, spotColor = Color.Black.copy(alpha = 0.5f))
                .clip(cardShape)
                .background(lerp(Color(0xFF16151C), Color.Black, e))
                .then(if (e < 0.01f) Modifier.border(1.dp, Color.White.copy(alpha = 0.10f), cardShape) else Modifier)
                .then(if (desktop && e < 0.05f) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                // Collapsed: tap to open, drag up to pull it open with the finger, swipe sideways to put it away.
                .pointerInput(Unit) {
                    detectTapGestures { if (motion.expansion.value < 0.05f) session.expand() }
                }
                .pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    var axis = 0 // 0 undecided, 1 vertical, 2 sideways
                    var startE = 0f
                    var travel = 0f
                    detectDragGestures(
                        onDragStart = { axis = 0; travel = 0f; startE = motion.expansion.value; tracker.resetTracking() },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            when (axis) {
                                1 -> motion.settleExpansion(-v.y / (h * 0.75f)) { open -> if (open) session.expand() else session.minimize() }
                                2 -> if (abs(swipeX) > w * 0.35f || abs(v.x) > 1800f) {
                                    swipeX = if (swipeX < 0) -w else w
                                    scope.launch { kotlinx.coroutines.delay(180); session.close(); swipeX = 0f }
                                } else swipeX = 0f
                            }
                            axis = 0
                        },
                        onDragCancel = { if (axis == 1) motion.settleExpansion(0f) { } ; swipeX = 0f; axis = 0 },
                    ) { change, delta ->
                        if (startE > 0.05f) return@detectDragGestures
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (axis == 0) axis = if (abs(delta.y) >= abs(delta.x)) 1 else 2
                        change.consume()
                        if (axis == 1) {
                            motion.dragging = true
                            travel -= delta.y
                            motion.dragExpansion(travel / (h * 0.75f))
                        } else swipeX += delta.x
                    }
                },
        )

        // The picture: one surface for the whole life of the session, only its frame changes.
        val videoShape = RoundedCornerShape(lerpF(14f, 0f, e).dp)
        Box(
            Modifier.at(video, hideDy * (1f - e))
                .graphicsLayer { alpha = if (e > 0.01f) 1f else miniAlpha }
                .clip(videoShape)
                .background(Color.Black),
        ) { PlayerSurface(controller, Modifier.fillMaxSize()) }

        // The bar's own words and buttons, fading out as soon as it starts to grow.
        if (miniAlpha > 0.01f) {
            Box(Modifier.at(bar, hideDy).graphicsLayer { alpha = miniAlpha }) {
                MiniBarContent(current, session, if (desktop) Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(MINI_CARD_WORDS).padding(start = 16.dp, end = 10.dp) else Modifier.padding(start = 120.dp, end = 8.dp).fillMaxSize())
                val fraction = if (player.durationMs > 0) (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f) else 0f
                Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp).fillMaxWidth().height(2.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                    Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Yume.colors.accent))
                }
            }
        }

        // The full player's controls, sheets and gestures. They stay in place while a finger is pulling, so the pull isn't cut.
        if (e > 0.45f || (motion.dragging && e > 0.01f)) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = fullAlpha; translationY = (1f - e) * h * 0.06f }) {
                PlayerContent(current, session, motion, onCollapse = { session.minimize() })
            }
        }
    }
}

/** What the bar says: the title, whether it plays, play and pause, and a close button. */
@Composable
private fun MiniBarContent(vm: PlayerViewModel, session: PlayerSession, modifier: Modifier) {
    val c = Yume.colors
    val player by session.controller.state.collectAsState()
    val request = vm.request
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(request.title, style = YumeType.caption.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (player.isPlaying) c.accent else Color.White.copy(alpha = 0.35f)))
                Text(
                    listOfNotNull(request.subtitle, if (player.buffering) "Buffering" else if (player.isPlaying) "Playing" else "Paused").joinToString(" · "),
                    style = YumeType.small, color = Glass.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Color.White)
                .clickable(role = Role.Button, onClickLabel = if (player.playWhenReady) "Pause" else "Play") {
                    if (player.playWhenReady) session.controller.pause() else session.controller.play()
                },
            contentAlignment = Alignment.Center,
        ) { Icon(if (player.playWhenReady) YumeIcons.Pause else YumeIcons.Play, null, tint = Color(0xFF111016), modifier = Modifier.size(20.dp)) }
        GlassButton(YumeIcons.Close, "Close the player", { session.close() }, size = 36)
    }
}

/** What the popup window shows: the picture, and the subtitle lines on it, small enough for a small window. */
@Composable
private fun PipView(vm: PlayerViewModel, session: PlayerSession) {
    val player by session.controller.state.collectAsState()
    val ui by vm.state.collectAsState()
    val settings by vm.settings.state.collectAsState()
    val delay = vm.prefs.subtitleDelayMs ?: 0L
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerSurface(session.controller, Modifier.fillMaxSize())
        val first = if (settings.showSubtitles && ui.track != null) app.thraize.yume.core.player.activeCue(ui.cues, player.positionMs - delay) else null
        val second = if (settings.showSubtitles && ui.track2 != null) app.thraize.yume.core.player.activeCue(ui.cues2, player.positionMs - delay) else null
        SubtitleLines(first?.text, second?.text, settings, Modifier.align(Alignment.BottomCenter).padding(start = 6.dp, end = 6.dp, bottom = 6.dp), scale = 0.55f, italic = first?.italic == true)
    }
}
