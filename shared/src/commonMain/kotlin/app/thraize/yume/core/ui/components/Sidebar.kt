package app.thraize.yume.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.ShellCommand
import app.thraize.yume.core.ui.ShellCommands
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.ui.tip

/** The app's name and its dot. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    val c = Yume.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("yume", style = YumeType.wordmark, color = c.ink)
        Box(Modifier.padding(start = 3.dp, top = 14.dp).size(8.dp).clip(CircleShape).background(c.accent))
    }
}

/** The desktop's navigation: the whole left edge, names beside the icons, or only the icons when the window is [compact]. */
@Composable
fun YumeSidebar(selected: Tab, onSelect: (Tab) -> Unit, compact: Boolean, modifier: Modifier = Modifier, badges: Set<Tab> = emptySet()) {
    val c = Yume.colors
    Row(modifier.fillMaxHeight()) {
        Column(
            Modifier.width(if (compact) 72.dp else 212.dp).fillMaxHeight().background(c.surface.copy(alpha = 0.55f)).padding(horizontal = 12.dp).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(TOOLBAR_HEIGHT), contentAlignment = if (compact) Alignment.Center else Alignment.CenterStart) {
                if (compact) Box(Modifier.size(14.dp).clip(CircleShape).background(c.accent)) else Wordmark(Modifier.padding(start = 10.dp, bottom = 4.dp))
            }
            Tab.entries.filter { it != Tab.You }.forEach { SidebarItem(it, it.label, it == selected, compact, it in badges) { onSelect(it) } }
            Spacer(Modifier.weight(1f))
            SidebarItem(Tab.You, "You & settings", selected == Tab.You, compact, Tab.You in badges) { onSelect(Tab.You) }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.hairline))
    }
}

@Composable
private fun SidebarItem(tab: Tab, label: String, selected: Boolean, compact: Boolean, badge: Boolean, onClick: () -> Unit) {
    val c = Yume.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val ring = focused && LocalWindowControls.current?.keyboardInUse == true
    val shape = RoundedCornerShape(12.dp)
    val tint = if (selected) c.accent else if (hovered) c.ink else c.inkSoft
    Row(
        Modifier.fillMaxWidth().height(42.dp).then(if (compact) Modifier.tip(label, beside = true) else Modifier).clip(shape)
            .background(if (selected) c.accentSoft else if (hovered) c.ink.copy(alpha = 0.06f) else Color.Transparent)
            .then(if (ring) Modifier.border(2.dp, c.accent, shape) else Modifier)
            .hoverable(source)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(12.dp),
    ) {
        Box {
            Icon(tab.icon, if (compact) label else null, tint = tint, modifier = Modifier.size(21.dp))
            if (badge) Box(Modifier.align(Alignment.TopEnd).size(7.dp).clip(CircleShape).background(c.accent))
        }
        if (!compact) Text(label, style = YumeType.button, color = tint, maxLines = 1)
    }
}

/** The strip over every page: back, the search field, and refresh. Esc in the field puts the keyboard back on the page. */
@Composable
fun DesktopToolbar(
    canGoBack: Boolean, onBack: () -> Unit,
    query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(TOOLBAR_HEIGHT).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolbarButton(YumeIcons.ChevronLeft, "Back (Esc)", enabled = canGoBack, onClick = onBack)
        SearchField(
            value = query, onValueChange = onQuery, hint = "Search anime  ·  Ctrl K", focus = focus,
            onSearch = { focusManager.clearFocus(); onSearch() },
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 520.dp).fillMaxWidth().onPreviewKeyEvent {
                val esc = it.key == Key.Escape
                if (esc && it.type == KeyEventType.KeyDown) focusManager.clearFocus()
                esc
            },
        )
        ToolbarButton(YumeIcons.Refresh, "Refresh (F5)") { ShellCommands.send(ShellCommand.Refresh) }
    }
}

/** A flat icon button that lights up under the mouse. */
@Composable
fun ToolbarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val c = Yume.colors
    Box(
        modifier.size(38.dp).tip(if (enabled) label else "").clip(RoundedCornerShape(12.dp)).background(if (active) c.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (active) c.accent else c.ink.copy(alpha = if (enabled) 0.85f else 0.25f), modifier = Modifier.size(20.dp)) }
}

private val TOOLBAR_HEIGHT = 64.dp
