package app.thraize.yume.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.ui.LocalDesktop
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.rightClick
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.core.util.ratingText
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeStatus

@Composable
fun statusColor(status: AnimeStatus): Color {
    val c = Yume.colors
    return when (status) {
        AnimeStatus.Airing -> c.statusOngoing
        AnimeStatus.Finished -> c.statusCompleted
        AnimeStatus.Upcoming -> c.statusHiatus
        AnimeStatus.Hiatus -> c.statusHiatus
        AnimeStatus.Cancelled -> c.statusCancelled
        AnimeStatus.Unknown -> c.inkSoft.copy(alpha = 0.4f)
    }
}

@Composable
fun StatusDot(status: AnimeStatus) {
    Box(
        Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(statusColor(status))
            .semantics { contentDescription = status.label },
    )
}

/** The narrowest a cover gets in a grid, and its width in a row: larger in a desktop window, which is watched from further away. */
val gridCoverMin: Dp @Composable get() = if (LocalDesktop.current) 148.dp else 104.dp
val rowCoverWidth: Dp @Composable get() = if (LocalDesktop.current) 156.dp else 128.dp

/**
 * Cover + score badge + two-line title. The one card every list uses, drawn from plain values so the Library (which
 * keeps only a snapshot) and a fresh AniList result look the same. Width comes from the caller's [modifier].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    coverUrl: String?,
    seed: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverColor: String? = null,
    /** 0-10 scale. */
    score: Double? = null,
    /** A small line under the title ("TV · 12 eps"). */
    subtitle: String? = null,
    /** A pill at the top left: "Ep 5" for a new episode, a count of unwatched ones. */
    badge: String? = null,
    /** 0..1 along the bottom of the cover, for something partly watched. */
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val c = Yume.colors
    val shape = RoundedCornerShape(16.dp)
    // Pressing a cover sinks it a little, and it springs back on release.
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // Under a mouse it lifts instead, and the keyboard's place is ringed.
    val hovered by press.collectIsHoveredAsState()
    val focused by press.collectIsFocusedAsState()
    val ring = focused && LocalWindowControls.current?.keyboardInUse == true
    val scale by animateFloatAsState(if (pressed) 0.96f else if (hovered) 1.025f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f))
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .rightClick(onLongClick)
            .combinedClickable(interactionSource = press, indication = null, role = Role.Button, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(8.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.16f))
                .clip(shape)
                .border(if (ring) 3.dp else 1.dp, if (ring || hovered) c.accent else c.hairline, shape),
        ) {
            CoverImage(
                url = coverUrl,
                seed = seed,
                tint = parseHexColor(coverColor),
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
            )
            if (badge != null) {
                Text(
                    badge,
                    style = YumeType.chip,
                    color = c.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(c.accent)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            if (score != null) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(c.surface.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(YumeIcons.Star, null, tint = c.star, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(ratingText(score), style = YumeType.chip, color = c.ink)
                }
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.35f)),
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(c.accent))
                }
            }
        }
        Text(
            title,
            style = YumeType.cardTitle,
            color = c.ink,
            // Always two lines tall: a long title scrolling into view in a row must not change the row's height.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = YumeType.small,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

/** A fresh AniList result as a card. */
@Composable
fun AnimeCard(
    anime: Anime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = defaultSubtitle(anime),
    badge: String? = null,
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
) {
    // With a mouse, a right click puts the show on a shelf from wherever it is listed.
    val mouse = LocalWindowControls.current != null
    var menu by remember { mutableStateOf(false) }
    if (menu) AnimeMenu(anime, onOpen = onClick, onDismiss = { menu = false })
    PosterCard(
        title = anime.title,
        coverUrl = anime.coverUrl,
        seed = anime.id.toString(),
        coverColor = anime.coverColor,
        score = anime.scoreOutOf10,
        subtitle = subtitle,
        badge = badge,
        progress = progress,
        onClick = onClick,
        onLongClick = onLongClick ?: if (mouse) ({ menu = true }) else null,
        modifier = modifier,
    )
}

/** "TV · 12 eps", "Movie", "TV · Airing". */
fun defaultSubtitle(anime: Anime): String? {
    val parts = buildList {
        anime.format.label.takeIf { it.isNotEmpty() }?.let { add(it) }
        val eps = anime.episodes
        if (eps != null && eps > 1) add("$eps eps")
        else if (anime.status == AnimeStatus.Airing) add("Airing")
    }
    return parts.joinToString(" · ").ifEmpty { null }
}

@Composable
fun StatChip(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, style = YumeType.chip, color = Yume.colors.ink)
    }
}

/** Small rounded label, e.g. a genre. */
@Composable
fun TagChip(text: String, tint: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = YumeType.chip,
        color = Yume.colors.ink,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(tint)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Pill button: filled (accent) or soft. Icon, text, or both. */
@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
) {
    val c = Yume.colors
    val container = if (filled) c.accent else c.accentSoft
    val content = if (filled) c.onAccent else c.accent
    Row(
        modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(if (enabled) container else c.inkSoft.copy(alpha = 0.15f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, text, tint = content, modifier = Modifier.size(20.dp))
        if (icon != null && text != null) Spacer(Modifier.width(8.dp))
        if (text != null) Text(text, style = YumeType.button, color = content, maxLines = 1)
    }
}

/** Icon in a pastel circle, a short line, an optional hint and action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tint: Color = Yume.colors.pastels[1],
    action: (@Composable () -> Unit)? = null,
) {
    val c = Yume.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(title, style = YumeType.sectionTitle, color = c.ink, textAlign = TextAlign.Center)
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, style = YumeType.caption, color = c.inkSoft, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(22.dp))
            action()
        }
    }
}

/** Compact segmented control. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Yume.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(c.inkSoft.copy(alpha = 0.10f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                style = YumeType.chip,
                color = if (on) c.accent else c.inkSoft,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) c.surface else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * A row of equal tiles, each an icon with a one-word caption; the chosen one is tinted.
 * Used for every multiple-choice setting so choices read at a glance.
 */
@Composable
fun OptionTiles(
    options: List<Pair<ImageVector, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Yume.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, (icon, label) ->
            val on = i == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(shape)
                    .background(if (on) c.accentSoft else c.canvas)
                    .border(if (on) 1.5.dp else 1.dp, if (on) c.accent else c.hairline, shape)
                    .clickable(role = Role.RadioButton, onClickLabel = label) { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, null, tint = if (on) c.accent else c.inkSoft, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(6.dp))
                Text(label, style = YumeType.small, color = if (on) c.accent else c.inkSoft, maxLines = 1)
            }
        }
    }
}

/** Small, quiet label above a group of options. */
@Composable
fun OptionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = YumeType.small.copy(letterSpacing = 1.2.sp),
        color = Yume.colors.inkSoft,
        modifier = modifier.padding(bottom = 8.dp),
    )
}
