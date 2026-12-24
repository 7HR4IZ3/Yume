package app.thraize.yume.feature.player

import app.thraize.yume.core.ui.tip
import app.thraize.yume.core.ui.LocalWindowControls
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.ui.components.ProgressRing
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadState
import kotlin.math.roundToInt

/** The player is always dark, whatever the theme: a cinema, not a page. */
internal object Glass {
    val fill = Color.Black.copy(alpha = 0.42f)
    val fillStrong = Color.Black.copy(alpha = 0.6f)
    val edge = Color.White.copy(alpha = 0.18f)
    val sheet = Color(0xFF16151C)
    val card = Color.White.copy(alpha = 0.06f)
    val text = Color.White
    val textSoft = Color.White.copy(alpha = 0.68f)
}

/** A round button on glass. [active] tints the icon with the accent. */
@Composable
internal fun GlassButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Int = 44, active: Boolean = false) {
    Box(
        modifier.size(size.dp).tip(description).clip(CircleShape).background(Glass.fill).border(1.dp, Glass.edge, CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (active) Yume.colors.accent else Glass.text, modifier = Modifier.size((size * 0.5f).dp)) }
}

/** A pill on glass with an optional icon and label. */
@Composable
internal fun GlassPill(label: String?, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, description: String = label.orEmpty(), accent: Boolean = false) {
    val c = Yume.colors
    Row(
        modifier.tip(if (label == null) description else "").clip(CircleShape).background(if (accent) c.accent else Glass.fill).border(1.dp, if (accent) Color.Transparent else Glass.edge, CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = if (label == null) 11.dp else 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val tint = if (accent) c.onAccent else Glass.text
        if (icon != null) Icon(icon, description, tint = tint, modifier = Modifier.size(18.dp))
        if (label != null) Text(label, style = YumeType.chip, color = tint)
    }
}

/** Save this episode: a plain button, then a ring that fills while saving, then a tick once it is on the device. */
@Composable
internal fun DownloadButton(item: DownloadItem?, progress: Float, onSave: () -> Unit, onPause: () -> Unit, onSaved: () -> Unit) {
    val c = Yume.colors
    val (icon, label, action) = when (item?.state) {
        null -> Triple(YumeIcons.Download, "Save for offline", onSave)
        DownloadState.Done -> Triple(YumeIcons.DownloadDone, "Saved on this device", onSaved)
        DownloadState.Queued, DownloadState.Downloading -> Triple(YumeIcons.Pause, "Pause saving", onPause)
        DownloadState.Paused, DownloadState.Failed -> Triple(YumeIcons.Refresh, "Resume saving", onSave)
    }
    val saving = item?.state == DownloadState.Downloading || item?.state == DownloadState.Queued
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Glass.fill).border(1.dp, Glass.edge, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = action),
        contentAlignment = Alignment.Center,
    ) {
        if (saving) ProgressRing(progress = progress.coerceAtLeast(0.04f), modifier = Modifier.size(44.dp), color = c.accent, track = Color.White.copy(alpha = 0.18f), strokeWidth = 2.5.dp)
        Icon(icon, label, tint = if (item?.state == DownloadState.Done) c.accent else Glass.text, modifier = Modifier.size(if (saving) 16.dp else 22.dp))
    }
}

/** The progress line: what is buffered under what is played, with a thumb that grows under the finger. */
@Composable
internal fun SeekBar(
    fraction: Float, buffered: Float, onScrub: (Float) -> Unit, onCommit: (Float) -> Unit, chapters: List<Pair<Float, Float>> = emptyList(),
    /** What to write over the line where the mouse points. */
    timeAt: ((Float) -> String)? = null,
) {
    val c = Yume.colors
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    // The drag handlers live across recompositions, so what the finger last said is kept here, not read from the parameter.
    var latest by remember { mutableFloatStateOf(fraction) }
    // Where the mouse is along the line, in px, while it is over it.
    var pointed by remember { mutableStateOf<Float?>(null) }
    val thick by animateFloatAsState(if (dragging) 8f else if (pointed != null) 6f else 4f, tween(120))
    val thumb by animateFloatAsState(if (dragging) 22f else if (pointed != null) 17f else 14f, tween(120))
    Box(
        Modifier.fillMaxWidth().height(40.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .then(if (timeAt == null) Modifier else Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        pointed = if (event.type == PointerEventType.Exit) null else event.changes.firstOrNull()?.position?.x?.coerceIn(0f, width)
                    }
                }
            })
            .pointerInput(Unit) { detectTapGestures { at -> onCommit((at.x / width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { at: Offset -> dragging = true; latest = (at.x / width).coerceIn(0f, 1f); onScrub(latest) },
                    onDragEnd = { dragging = false; onCommit(latest) },
                    onDragCancel = { dragging = false; onCommit(latest) },
                ) { change, _ -> change.consume(); latest = (change.position.x / width).coerceIn(0f, 1f); onScrub(latest) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(thick.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)))
        Box(Modifier.fillMaxWidth(buffered).height(thick.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.32f)))
        Box(Modifier.fillMaxWidth(fraction).height(thick.dp).clip(CircleShape).background(c.accent))
        // The intro and the outro, marked on the line as lighter stretches so you can see where they sit.
        if (chapters.isNotEmpty()) androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(thick.dp)) {
            chapters.forEach { (a, b) -> if (b > a) drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(a * size.width, 0f), size = androidx.compose.ui.geometry.Size((b - a) * size.width, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }
        }
        Box(Modifier.fillMaxWidth(fraction.coerceAtLeast(0.0001f)), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(thumb.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White))
        }
        val at = pointed
        if (at != null && timeAt != null) Text(
            timeAt((at / width).coerceIn(0f, 1f)), style = YumeType.chip, color = Color.White,
            modifier = Modifier.layout { measurable, constraints ->
                val label = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                // Takes no room of its own: it floats over the line, centred on the mouse.
                layout(0, 0) { label.place((at - label.width / 2f).roundToInt().coerceIn(0, (width.roundToInt() - label.width).coerceAtLeast(0)), -label.height - 16.dp.roundToPx()) }
            }.clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * A dark sheet over the picture: from the bottom in portrait, as a panel on the right in landscape, where a phone
 * is barely 360dp tall. Swipe it away, or tap outside.
 */
@Composable
internal fun PlayerSheet(visible: Boolean, onDismiss: () -> Unit, title: String, onBack: (() -> Unit)? = null, bottomOnly: Boolean = false, scrollable: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight && !bottomOnly
            AnimatedVisibility(
                visible,
                modifier = Modifier.align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter),
                enter = (if (landscape) slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it } else slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it }) + fadeIn(tween(240)),
                exit = (if (landscape) slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } else slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it }) + fadeOut(tween(200)),
            ) {
                var drag by remember { mutableFloatStateOf(0f) }
                val mouse = LocalWindowControls.current != null // no handle to grab, then
                val shape = if (landscape) RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                Column(
                    (if (landscape) Modifier.width(400.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.88f))
                        .offset { IntOffset(0, drag.roundToInt()) }
                        .clip(shape).background(Glass.sheet).border(1.dp, Glass.edge, shape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .then(if (landscape) Modifier.statusBarsPadding() else Modifier)
                        .navigationBarsPadding(),
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(26.dp).pointerInput(Unit) {
                            detectVerticalDragGestures(onDragEnd = { if (drag > 90.dp.toPx()) onDismiss(); drag = 0f }, onDragCancel = { drag = 0f }) { change, dy ->
                                if (!landscape) drag = (drag + dy).coerceAtLeast(0f); change.consume()
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { if (!mouse) Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) }
                    Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) GlassButton(YumeIcons.ChevronLeft, "Back", onBack, size = 36, modifier = Modifier.padding(end = 10.dp))
                        Text(title, style = YumeType.sectionTitle, color = Glass.text, modifier = Modifier.weight(1f))
                        GlassButton(YumeIcons.Close, "Close", onDismiss, size = 36)
                    }
                    Column(
                        Modifier.weight(1f, fill = false).then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 18.dp).padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
                    )
                }
            }
        }
    }
}

/** A rounded group of rows with hairlines between them. */
@Composable
internal fun OptionGroup(title: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title.uppercase(), style = YumeType.small.copy(letterSpacing = 1.2.sp), color = Glass.textSoft, modifier = Modifier.padding(start = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass.card)) { content() }
    }
}

@Composable
private fun RowDivider() { Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Color.White.copy(alpha = 0.07f))) }

/** A setting that opens its own page: its name, what it is set to now, and a chevron. */
@Composable
internal fun NavOption(icon: ImageVector, title: String, value: String, onClick: () -> Unit, divider: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = Glass.textSoft, modifier = Modifier.size(20.dp))
        Text(title, style = YumeType.caption.copy(fontSize = 15.sp), color = Glass.text, modifier = Modifier.weight(1f))
        Text(value, style = YumeType.caption, color = Glass.textSoft, maxLines = 1)
        Icon(YumeIcons.ChevronRight, null, tint = Glass.textSoft.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
    }
    if (divider) RowDivider()
}

/** One choice in a list: a check mark on the one that is on. */
@Composable
internal fun PickOption(text: String, selected: Boolean, onClick: () -> Unit, detail: String? = null, divider: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = YumeType.caption.copy(fontSize = 15.sp), color = if (selected) Yume.colors.accent else Glass.text)
            if (detail != null) Text(detail, style = YumeType.small, color = Glass.textSoft)
        }
        if (selected) Icon(YumeIcons.Check, "Selected", tint = Yume.colors.accent, modifier = Modifier.size(20.dp))
    }
    if (divider) RowDivider()
}

@Composable
internal fun SwitchOption(icon: ImageVector, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = Glass.textSoft, modifier = Modifier.size(20.dp))
        Text(title, style = YumeType.caption.copy(fontSize = 15.sp), color = Glass.text, modifier = Modifier.weight(1f))
        app.thraize.yume.core.ui.components.YumeSwitch(checked, onChange)
    }
}

/** A value nudged down or up with two round buttons. */
@Composable
internal fun StepOption(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, divider: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = YumeType.caption.copy(fontSize = 15.sp), color = Glass.text, modifier = Modifier.weight(1f))
        StepButton("−", "Less", onMinus)
        Text(value, style = YumeType.chip, color = Glass.text, modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton("+", "More", onPlus)
    }
    if (divider) RowDivider()
}

@Composable
private fun StepButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = YumeType.sectionTitle, color = Glass.text) }
}

/** The desktop's volume: a speaker that mutes, and a line to drag. */
@Composable
internal fun VolumeControl(value: Float, onChange: (Float) -> Unit, onMute: () -> Unit) {
    val change by rememberUpdatedState(onChange)
    var width by remember { mutableFloatStateOf(1f) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerIcon(if (value > 0f) YumeIcons.Volume else YumeIcons.VolumeOff, if (value > 0f) "Mute (M)" else "Unmute (M)", onClick = onMute)
        Box(
            Modifier.width(92.dp).height(32.dp).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        change((down.position.x / width).coerceIn(0f, 1f))
                        drag(down.id) { it.consume(); change((it.position.x / width).coerceIn(0f, 1f)) }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(Color.White))
            Box(Modifier.fillMaxWidth(value.coerceIn(0.0001f, 1f)), contentAlignment = Alignment.CenterEnd) { Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White)) }
        }
    }
}

/** A plain icon in the desktop's control bar: no glass around it, only a light under the mouse. */
@Composable
internal fun PlayerIcon(icon: ImageVector, description: String, modifier: Modifier = Modifier, size: Int = 22, active: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.size(42.dp).tip(description).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (active) Yume.colors.accent else Color.White, modifier = Modifier.size(size.dp)) }
}

/** Brightness or volume while a finger changes it: a slim vertical gauge on its side of the screen. */
@Composable
internal fun SideSlider(value: Float, icon: ImageVector) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.clip(shape).background(Color.Black.copy(alpha = 0.55f)).border(1.dp, Glass.edge, shape).padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(7.dp).height(140.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(value.coerceIn(0f, 1f)).background(Color.White))
        }
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** One episode in the grid: a big picture with its number, the title beneath, and a ring round the one that is playing. */
@Composable
internal fun EpisodeTile(number: Int, title: String?, thumbnail: String?, current: Boolean, onClick: () -> Unit) {
    val c = Yume.colors
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.clip(shape).clickable(role = Role.Button, onClickLabel = "Play episode $number", onClick = onClick), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).then(if (current) Modifier.border(2.dp, c.accent, shape) else Modifier)) {
            app.thraize.yume.core.ui.components.CoverImage(url = thumbnail, seed = "ep$number", modifier = Modifier.fillMaxSize())
            if (current) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) { Icon(YumeIcons.Play, "Playing", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Text(
                "$number", style = YumeType.chip, color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(title ?: "Episode $number", style = YumeType.caption, color = if (current) c.accent else Color.White, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

/**
 * The episode list that rises from the bottom of the player. Its height is [PlayerMotion.episodes], which a finger drives
 * directly (from the picture, or from the panel's own handle), so it follows the swipe and settles with its speed.
 */
@Composable
internal fun EpisodePanel(motion: PlayerMotion, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = motion.episodes.value.coerceIn(0f, 1f)
    if (p <= 0.001f) return
    BoxWithConstraints(modifier) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val h = constraints.maxHeight.toFloat()
        val landscape = maxWidth > maxHeight
        val panelH = h * (if (landscape) 0.56f else 0.62f)
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = p }.background(Color.Black.copy(alpha = 0.45f))
                .pointerInput(Unit) { detectTapGestures { motion.closeEpisodes() } },
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(density) { panelH.toDp() })
                .graphicsLayer { translationY = (1f - p) * panelH }
                .clip(shape).background(Glass.sheet).border(1.dp, Glass.edge, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            val tracker = remember { androidx.compose.ui.input.pointer.util.VelocityTracker() }
            var level by remember { mutableFloatStateOf(0f) }
            Column(
                Modifier.fillMaxWidth().pointerInput(panelH) {
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking(); level = motion.episodes.value; motion.dragging = true },
                        onDragEnd = { motion.settleEpisodes(-tracker.calculateVelocity().y / panelH) },
                        onDragCancel = { motion.settleEpisodes(0f) },
                    ) { change, dy ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        level = (level - dy / panelH).coerceIn(0f, 1f)
                        motion.dragEpisodes(level)
                        change.consume()
                    }
                },
            ) {
                Box(Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f)))
                }
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Episodes", style = YumeType.sectionTitle, color = Glass.text, modifier = Modifier.weight(1f))
                    GlassButton(YumeIcons.Close, "Close", { motion.closeEpisodes() }, size = 36)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 18.dp).navigationBarsPadding(), content = content)
        }
    }
}

private fun subtitleFamily(name: String): androidx.compose.ui.text.font.FontFamily = when (name) {
    "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
    "mono" -> androidx.compose.ui.text.font.FontFamily.Monospace
    else -> androidx.compose.ui.text.font.FontFamily.Default
}

private fun subtitleTint(name: String): Color = when (name) {
    "yellow" -> Color(0xFFFFE066)
    "cyan" -> Color(0xFF7FE9FF)
    else -> Color.White
}

/**
 * The subtitle lines as the viewer styled them: font, colour, the box behind (or a glow instead), and size. A second language,
 * when there is one, sits under the first a little smaller. [scale] shrinks it all for a small window (the popup player).
 */
@Composable
internal fun SubtitleLines(
    primary: String?,
    secondary: String?,
    settings: app.thraize.yume.data.Settings,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    italic: Boolean = false,
) {
    if (primary == null && secondary == null) return
    val size = 17f * settings.subtitleSize * scale
    val tint = subtitleTint(settings.subtitleColor)
    val glow = if (settings.subtitleOutline) androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset.Zero, 10f * scale) else null
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy((4 * scale).dp)) {
        listOfNotNull(primary?.let { it to 1f }, secondary?.let { it to 0.82f }).forEach { (text, k) ->
            Text(
                text,
                style = YumeType.body.copy(
                    fontFamily = subtitleFamily(settings.subtitleFont), fontSize = (size * k).sp, lineHeight = (size * k * 1.35f).sp,
                    fontStyle = if (italic && k == 1f) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                    shadow = glow,
                ),
                color = if (k == 1f) tint else tint.copy(alpha = 0.85f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = settings.subtitleBackground)).padding(horizontal = (12 * scale).dp, vertical = (5 * scale).dp),
            )
        }
    }
}
