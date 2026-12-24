package app.thraize.yume.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.feature.player.PlayerSession

/** The small floating player's buttons, over the picture while the mouse is on it. A double click brings the full window back. */
@Composable
fun PopupControlsOverlay(session: PlayerSession, onRestore: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val popup by session.popup.collectAsState()
    Box(
        Modifier.fillMaxSize().hoverable(hover)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onRestore() }, onTap = { session.popupAction("toggle") }) },
    ) {
        AnimatedVisibility(hovered || !popup.playing, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    RoundButton(YumeIcons.Rewind, "Back", 40) { session.popupAction("back") }
                    RoundButton(if (popup.playing) YumeIcons.Pause else YumeIcons.Play, if (popup.playing) "Pause" else "Play", 54) { session.popupAction("toggle") }
                    if (popup.hasNext) RoundButton(YumeIcons.SkipNext, "Next episode", 40) { session.popupAction("next") }
                    else RoundButton(YumeIcons.Forward, "Forward", 40) { session.popupAction("forward") }
                }
                Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { RoundButton(YumeIcons.Fullscreen, "Back to the full window", 34, onRestore) }
            }
        }
        popup.skipLabel?.let { label ->
            Text(
                label, style = YumeType.chip, color = Color(0xFF111016),
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(CircleShape).background(Color.White)
                    .clickable(role = Role.Button) { session.popupAction("skip") }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size((size * 0.48f).dp)) }
}
