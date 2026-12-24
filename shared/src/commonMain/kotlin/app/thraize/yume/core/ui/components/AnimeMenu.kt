package app.thraize.yume.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.data.QueueStore
import app.thraize.yume.data.Shelf
import app.thraize.yume.domain.Anime
import org.koin.compose.koinInject

/** The heading of a sheet of actions: quiet in a desktop menu, a title in a phone's sheet. */
val menuTitle: TextStyle @Composable get() = if (LocalWindowControls.current != null) YumeType.small else YumeType.sectionTitle
val menuTitlePadding: PaddingValues @Composable get() = if (LocalWindowControls.current != null) PaddingValues(horizontal = 10.dp, vertical = 6.dp) else PaddingValues(bottom = 8.dp)

/** One line of a sheet or menu: roomy for a finger, tighter for a mouse. */
@Composable
fun MenuRow(icon: ImageVector, label: String, selected: Boolean = false, destructive: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Yume.colors
    val mouse = LocalWindowControls.current != null
    val tint = if (!enabled) c.inkSoft.copy(alpha = 0.5f) else if (destructive) c.statusCancelled else if (selected) c.accent else c.ink
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (mouse) 10.dp else 16.dp)).background(if (selected) c.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (mouse) 10.dp else 12.dp, vertical = if (mouse) 8.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (mouse) 11.dp else 14.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (mouse) 17.dp else 22.dp))
        Text(label, style = if (mouse) YumeType.caption else YumeType.button, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The right-click menu of a cover: put the show on a shelf or in the queue without opening it. */
@Composable
fun AnimeMenu(anime: Anime, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val library: LibraryStore = koinInject()
    val queue: QueueStore = koinInject()
    val lib by library.state.collectAsState()
    val queued by queue.state.collectAsState()
    val shelf = lib.entries.firstOrNull { it.animeId == anime.id }?.shelf
    PointerMenu(onDismiss) {
        Text(anime.title, style = menuTitle, color = Yume.colors.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(menuTitlePadding))
        MenuRow(YumeIcons.Info, "Open") { onDismiss(); onOpen() }
        val inQueue = queued.items.any { it.animeId == anime.id }
        MenuRow(YumeIcons.Clock, if (inQueue) "Remove from Watch next" else "Add to Watch next") { if (inQueue) queue.remove(anime.id) else queue.add(anime); onDismiss() }
        Hairline(Modifier.padding(vertical = 4.dp))
        Shelf.entries.forEach { s ->
            MenuRow(if (shelf == s) YumeIcons.Check else YumeIcons.Bookmark, s.label, selected = shelf == s) {
                if (shelf == null) library.add(anime, s) else library.setShelf(anime.id, s)
                onDismiss()
            }
        }
        if (shelf != null) MenuRow(YumeIcons.Trash, "Remove from library", destructive = true) { library.remove(anime.id); onDismiss() }
    }
}
