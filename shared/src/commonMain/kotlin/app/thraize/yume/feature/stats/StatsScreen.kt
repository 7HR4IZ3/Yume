package app.thraize.yume.feature.stats

import app.thraize.yume.core.ui.readableWidth
import app.thraize.yume.core.ui.LocalDesktop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.nowMillis
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.WatchStats
import kotlinx.datetime.TimeZone
import org.koin.compose.koinInject

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** Your year: totals, the longest streak, and a bar for each month. */
@Composable
fun StatsScreen(onBack: () -> Unit, progress: ProgressStore = koinInject()) {
    val c = Yume.colors
    val doc by progress.state.collectAsState()
    val stats = remember(doc) { WatchStats.compute(doc.items.values, nowMillis(), TimeZone.currentSystemDefault()) }
    Column(Modifier.fillMaxSize().readableWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!LocalDesktop.current) RoundIconButton(YumeIcons.ChevronLeft, "Back", onBack)
            Text("Your year", style = YumeType.screenTitle, color = c.ink)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val shape = RoundedCornerShape(28.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(c.pastels[0]).padding(22.dp)) {
                Text("${stats.episodesThisYear}", style = YumeType.wordmark.copy(fontSize = 64.sp, letterSpacing = (-2).sp), color = c.ink)
                Text(if (stats.episodesThisYear == 1) "episode finished this year" else "episodes finished this year", style = YumeType.small, color = c.ink.copy(alpha = 0.7f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(Modifier.weight(1f), c.pastels[2], YumeIcons.Clock, hoursText(stats.hoursThisYear), "hours this year")
                Tile(Modifier.weight(1f), c.pastels[3], YumeIcons.Library, "${stats.showsThisYear}", "shows")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(Modifier.weight(1f), c.pastels[4], YumeIcons.Flame, "${stats.streakDays}", "day streak")
                Tile(Modifier.weight(1f), c.pastels[5], YumeIcons.Star, "${stats.longestStreakDays}", "longest streak")
            }
            val max = (stats.episodesByMonth.maxOrNull() ?: 0).coerceAtLeast(1)
            Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).padding(18.dp)) {
                Text("By month", style = YumeType.sectionTitle, color = c.ink)
                stats.busiestMonth?.let { Text("Busiest: ${MONTHS[it - 1]}", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 2.dp)) }
                Row(Modifier.fillMaxWidth().height(120.dp).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    stats.episodesByMonth.forEachIndexed { i, n ->
                        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight(if (n == 0) 0.03f else (n.toFloat() / max) * 0.85f).clip(RoundedCornerShape(6.dp)).background(if (n == 0) c.hairline else c.accent))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MONTHS.forEach { Text(it.take(1), style = YumeType.small, color = c.inkSoft, modifier = Modifier.weight(1f), maxLines = 1) }
                }
            }
            Box(Modifier.height(120.dp))
        }
    }
}

private fun hoursText(h: Double) = if (h < 10) "${(h * 10).toInt() / 10.0}" else "${h.toInt()}"

@Composable
private fun Tile(modifier: Modifier, tint: androidx.compose.ui.graphics.Color, icon: ImageVector, value: String, label: String) {
    val c = Yume.colors
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(tint).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = c.ink, modifier = Modifier.size(15.dp)) }
        Text(value, style = YumeType.sectionTitle.copy(fontSize = 26.sp), color = c.ink)
        Text(label, style = YumeType.small, color = c.ink.copy(alpha = 0.7f))
    }
}
