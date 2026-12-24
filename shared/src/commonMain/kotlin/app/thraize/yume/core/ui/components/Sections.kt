package app.thraize.yume.core.ui.components

import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.LocalLandscape
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType

/** The heading of a section: a tinted icon, its name, and (when there is more to see) an arrow that opens it. */
@Composable
fun SectionHeader(id: String, icon: ImageVector, label: String, onMore: (() -> Unit)? = null) {
    val c = Yume.colors
    val tint = c.pastels[(id.hashCode() and 0x7fffffff) % c.pastels.size]
    Row(
        Modifier.padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = YumeType.sectionTitle,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onMore != null && LocalWindowControls.current != null) {
            // With a mouse the words can be clicked: no need for a target the size of a finger.
            Text(
                "See all", style = YumeType.chip, color = c.accent,
                modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "See all $label", onClick = onMore).padding(horizontal = 12.dp, vertical = 7.dp),
            )
        } else if (onMore != null) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.accentSoft)
                    .clickable(role = Role.Button, onClickLabel = "See all $label", onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(YumeIcons.ChevronRight, "See all", tint = c.ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun PagerDots(pager: PagerState) {
    val c = Yume.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pager.pageCount) { i ->
            val selected = i == pager.currentPage
            val width = animateDpAsState(if (selected) 22.dp else 6.dp).value
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .height(6.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(if (selected) c.accent else c.inkSoft.copy(alpha = 0.25f)),
            )
        }
    }
}

@Composable
fun HeroSkeleton() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 30.dp, vertical = 14.dp)
            .height(if (LocalDesktop.current) 380.dp else if (LocalLandscape.current) 310.dp else 442.dp)
            .breathing()
            .clip(RoundedCornerShape(28.dp))
            .background(Yume.colors.pastels[1]),
    )
}

@Composable
fun RailSkeleton() {
    val c = Yume.colors
    Column(Modifier.padding(top = 22.dp)) {
        Box(Modifier.padding(horizontal = 24.dp).size(38.dp).breathing().clip(CircleShape).background(c.pastels[4]))
        Row(Modifier.padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(if (LocalDesktop.current) 12 else 3) { i ->
                Box(
                    Modifier
                        .width(rowCoverWidth)
                        .aspectRatio(2f / 3f)
                        .breathing()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.pastels[(i + 2) % c.pastels.size]),
                )
            }
        }
    }
}

/** A pill that is either picked or not: the filter and sort chips. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Yume.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(if (selected) c.accent else c.accentSoft)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = if (selected) c.onAccent else c.inkSoft, modifier = Modifier.size(16.dp))
        Text(text, style = YumeType.chip, color = if (selected) c.onAccent else c.ink, maxLines = 1)
    }
}

/** A quiet outlined pill, for a suggestion (a recent search, a genre) rather than a choice. */
@Composable
fun SuggestionChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Yume.colors
    Text(
        text,
        style = YumeType.chip,
        color = c.ink,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** The search field: a pill with a magnifier and a clear button. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "Search anime",
    focus: FocusRequester = FocusRequester(),
    onSearch: () -> Unit = {},
) {
    val c = Yume.colors
    Row(
        modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(YumeIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = YumeType.caption.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (value.isEmpty()) Text(hint, style = YumeType.caption, color = c.inkSoft, maxLines = 1)
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Clear") { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(YumeIcons.Close, "Clear", tint = c.inkSoft, modifier = Modifier.size(14.dp)) }
        }
    }
}

/** Two-column-aware padding for a page whose content scrolls under the floating dock. */
val DockClearance = PaddingValues(bottom = 140.dp)
