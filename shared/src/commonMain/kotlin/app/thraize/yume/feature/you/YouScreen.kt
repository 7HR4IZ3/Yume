package app.thraize.yume.feature.you

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.nav.SettingsPage
import app.thraize.yume.core.ui.HideDockWhile
import app.thraize.yume.core.ui.components.YumeDialog
import app.thraize.yume.core.ui.components.YumeSwitch
import app.thraize.yume.core.ui.components.Hairline
import app.thraize.yume.core.ui.components.IconSegmented
import app.thraize.yume.core.ui.components.NavRow
import app.thraize.yume.core.ui.components.SettingDivider
import app.thraize.yume.core.ui.components.SettingRow
import app.thraize.yume.core.ui.components.SettingsCard
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.core.util.nowMillis
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.WatchStats
import androidx.compose.foundation.clickable
import kotlinx.datetime.TimeZone
import app.thraize.yume.data.ThemeMode
import org.koin.compose.koinInject

/**
 * The You tab: what you have watched, the two things you change most (appearance and 18+), and a short list of pages.
 * Everything else lives one tap away in [SettingsScreen], so this page never turns into a wall of switches.
 */
@Composable
fun YouScreen(
    modifier: Modifier = Modifier,
    settings: SettingsStore = koinInject(),
    progress: ProgressStore = koinInject(),
    library: LibraryStore = koinInject(),
    onOpenSettings: (SettingsPage) -> Unit = {},
    onOpenStats: () -> Unit = {},
    /** The settings page open beside this one, on a desktop. */
    openPage: SettingsPage? = null,
) {
    val c = Yume.colors
    val data by settings.state.collectAsState()
    val prog by progress.state.collectAsState()
    val lib by library.state.collectAsState()
    var confirming by remember { mutableStateOf(false) }
    HideDockWhile(confirming)

    val stats = remember(prog) { WatchStats.compute(prog.items.values, nowMillis(), TimeZone.currentSystemDefault()) }

    fun open(page: SettingsPage) = if (page == openPage) Modifier.background(c.accentSoft, RoundedCornerShape(18.dp)) else Modifier
    Column(modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Text("You", style = YumeType.screenTitle, color = c.ink, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))

        WatchedCard(streak = stats.streakDays, episodes = stats.episodesWatched, hoursThisWeek = stats.hoursThisWeek, onClick = onOpenStats)

        Spacer(Modifier.height(20.dp))
        SettingsCard {
            SettingRow(icon = YumeIcons.Auto, tint = c.pastels[1], title = "Appearance") {
                IconSegmented(
                    options = listOf(YumeIcons.Auto to "System", YumeIcons.Sun to "Light", YumeIcons.Moon to "Dark"),
                    selected = data.theme.ordinal,
                    onSelect = { i -> settings.update { it.copy(theme = ThemeMode.entries[i]) } },
                )
            }
            SettingDivider()
            SettingRow(
                title = "Mature content",
                lead = { Box(Modifier.size(36.dp).clip(CircleShape).background(c.pastels[5]), contentAlignment = Alignment.Center) { Text("18+", style = YumeType.chip.copy(fontSize = 11.sp), color = c.ink) } },
            ) {
                YumeSwitch(checked = data.showAdult, onCheckedChange = { on -> if (on) confirming = true else settings.update { it.copy(showAdult = false) } })
            }
        }

        Spacer(Modifier.height(16.dp))
        SettingsCard {
            NavRow("Playback", YumeIcons.Play, c.pastels[0], { onOpenSettings(SettingsPage.Playback) }, modifier = open(SettingsPage.Playback))
            Hairline(Modifier.padding(start = 58.dp))
            NavRow("Downloads", YumeIcons.Download, c.pastels[3], { onOpenSettings(SettingsPage.Downloads) }, modifier = open(SettingsPage.Downloads))
            Hairline(Modifier.padding(start = 58.dp))
            NavRow("About", YumeIcons.Info, c.pastels[2], { onOpenSettings(SettingsPage.About) }, modifier = open(SettingsPage.About))
        }

        Spacer(Modifier.height(26.dp))
        Text("Catalog by AniList", style = YumeType.small, color = c.inkSoft.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 140.dp))
    }

    if (confirming) {
        YumeDialog(
            title = "18+", body = "Mature titles will appear in lists and search. Confirm you are 18 or older.", confirm = "I am 18+",
            onConfirm = { settings.update { it.copy(showAdult = true) }; confirming = false }, onDismiss = { confirming = false },
        )
    }
}

/** You on a desktop: the page on the left as ever, and the settings it leads to open beside it. */
@Composable
fun YouDesktop(onOpenStats: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.Playback) }
    Row(Modifier.fillMaxSize()) {
        YouScreen(Modifier.width(384.dp), onOpenSettings = { page = it }, onOpenStats = onOpenStats, openPage = page)
        Box(Modifier.weight(1f)) {
            key(page) { SettingsScreen(page, onBack = null) }
        }
    }
}

/** The streak as the headline, with the episodes watched and the week's hours beside it. The whole card opens the recap. */
@Composable
private fun WatchedCard(streak: Int, episodes: Int, hoursThisWeek: Double, onClick: () -> Unit) {
    val c = Yume.colors
    val shape = RoundedCornerShape(28.dp)
    // Deep in both themes, so the white numbers always read: the accent pulled toward night.
    val night = Color(0xFF0E0B1F)
    val top = lerp(c.accent, night, if (c.isDark) 0.55f else 0.2f)
    val bottom = lerp(c.accent, night, if (c.isDark) 0.82f else 0.55f)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(top, bottom))).border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Your year", onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Icon(YumeIcons.Flame, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                Text("Streak", style = YumeType.chip, color = Color.White.copy(alpha = 0.8f))
            }
            Text(streak.toString(), style = YumeType.wordmark.copy(fontSize = 60.sp, letterSpacing = (-1.5).sp), color = Color.White, modifier = Modifier.padding(top = 6.dp))
            Text(if (streak == 1) "day in a row" else "days in a row", style = YumeType.small, color = Color.White.copy(alpha = 0.75f))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.width(132.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat(if (hoursThisWeek < 10) ((hoursThisWeek * 10).toInt() / 10.0).toString() else hoursThisWeek.toInt().toString(), "hours this week", YumeIcons.Clock)
            MiniStat(episodes.toString(), "episodes seen", YumeIcons.Check)
        }
        Icon(YumeIcons.ChevronRight, "Your year", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(start = 6.dp).size(18.dp))
    }
}

@Composable
private fun MiniStat(value: String, label: String, icon: ImageVector) {
    val c = Yume.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Column {
            Text(value, style = YumeType.sectionTitle, color = Color.White, maxLines = 1)
            Text(label, style = YumeType.small.copy(fontSize = 10.5.sp, lineHeight = 13.sp), color = Color.White.copy(alpha = 0.72f), maxLines = 1)
        }
    }
}
