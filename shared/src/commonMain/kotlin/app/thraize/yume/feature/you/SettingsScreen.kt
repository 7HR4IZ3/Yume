package app.thraize.yume.feature.you

import app.thraize.yume.core.ui.PageScrollbar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.LocalDesktop
import app.thraize.yume.core.ui.KeyboardShortcuts
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.nav.SettingsPage
import app.thraize.yume.core.ui.HideDockWhile
import app.thraize.yume.core.ui.components.ActionRow
import app.thraize.yume.core.ui.components.YumeDialog
import app.thraize.yume.core.ui.components.ChoiceRow
import app.thraize.yume.core.ui.components.Hairline
import app.thraize.yume.core.ui.components.RoundIconButton
import app.thraize.yume.core.ui.components.SettingBlock
import app.thraize.yume.core.ui.components.SettingsCard
import app.thraize.yume.core.ui.components.SettingsTitle
import app.thraize.yume.core.ui.components.ToggleRow
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import app.thraize.yume.core.util.formatBytes
import app.thraize.yume.core.platform.PlatformFiles
import app.thraize.yume.data.AiringAlerts
import app.thraize.yume.data.BackupException
import app.thraize.yume.data.BackupManager
import kotlinx.coroutines.launch
import app.thraize.yume.data.Settings
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.downloads.DownloadManager
import org.koin.compose.koinInject

@Composable
fun SettingsScreen(
    page: SettingsPage,
    /** Null where the page sits beside the You page instead of over it. */
    onBack: (() -> Unit)?,
    settings: SettingsStore = koinInject(),
    downloads: DownloadManager = koinInject(),
    backup: BackupManager = koinInject(),
    files: PlatformFiles = koinInject(),
    alerts: AiringAlerts = koinInject(),
    guard: app.thraize.yume.data.downloads.StorageGuard = koinInject(),
) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val c = Yume.colors
    val s by settings.state.collectAsState()
    val doc by downloads.state.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    HideDockWhile(confirmDelete)
    val desktop = LocalDesktop.current
    val mouse = LocalWindowControls.current != null

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxHeight().then(if (desktop) Modifier.widthIn(max = 720.dp) else Modifier).fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (desktop) 18.dp else 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (onBack != null && !desktop) RoundIconButton(YumeIcons.ChevronLeft, "Back", onBack)
                Text(when (page) { SettingsPage.Playback -> "Playback"; SettingsPage.Downloads -> "Downloads"; SettingsPage.About -> "About" }, style = YumeType.screenTitle, color = c.ink)
            }
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 24.dp)) {
                when (page) {
                    SettingsPage.Playback -> {
                        SettingsTitle("Watching")
                        SettingsCard {
                            ToggleRow("Resume where I stopped", s.resume) { v -> settings.update { it.copy(resume = v) } }
                            Hairline()
                            ToggleRow("Play the next episode automatically", s.autoplayNext) { v -> settings.update { it.copy(autoplayNext = v) } }
                            Hairline()
                            ToggleRow("Offer Skip intro", s.skipIntro) { v -> settings.update { it.copy(skipIntro = v) } }
                            Hairline()
                            ToggleRow("Offer Skip outro", s.skipOutro) { v -> settings.update { it.copy(skipOutro = v) } }
                            Hairline()
                            ToggleRow("Prefer dubbed when there is one", s.preferDub) { v -> settings.update { it.copy(preferDub = v) } }
                            Hairline()
                            ToggleRow("Keep the screen on", s.keepScreenOn) { v -> settings.update { it.copy(keepScreenOn = v) } }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Controls")
                        SettingsCard(padded = true) {
                            SettingBlock(if (mouse) "Skip buttons and arrow keys" else "Skip buttons and double-tap", value = "${s.skipSeconds} s") {
                                ChoiceRow(Settings.SkipChoices.map { null to "${it}s" }, Settings.SkipChoices.indexOf(s.skipSeconds).coerceAtLeast(0), { i -> settings.update { it.copy(skipSeconds = Settings.SkipChoices[i]) } })
                            }
                            SettingBlock("Starting speed", value = "${s.defaultSpeed}×") {
                                ChoiceRow(Settings.SpeedChoices.map { null to "$it×" }, Settings.SpeedChoices.indexOf(s.defaultSpeed).coerceAtLeast(0), { i -> settings.update { it.copy(defaultSpeed = Settings.SpeedChoices[i]) } })
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        // Fingers get gestures to switch on and off; a keyboard gets its keys listed.
                        if (mouse) ShortcutsCard() else SettingsTitle("Gestures")
                        if (!mouse) SettingsCard {
                            ToggleRow("Double-tap to jump", s.gestureDoubleTap) { v -> settings.update { it.copy(gestureDoubleTap = v) } }
                            Hairline()
                            ToggleRow("Hold for 2× speed", s.gestureHold) { v -> settings.update { it.copy(gestureHold = v) } }
                            Hairline()
                            ToggleRow("Drag sideways to scrub", s.gestureScrub) { v -> settings.update { it.copy(gestureScrub = v) } }
                            Hairline()
                            ToggleRow("Left side: brightness", s.gestureBrightness) { v -> settings.update { it.copy(gestureBrightness = v) } }
                            Hairline()
                            ToggleRow("Right side: volume", s.gestureVolume) { v -> settings.update { it.copy(gestureVolume = v) } }
                            Hairline()
                            ToggleRow("Drag down to minimize, up for episodes", s.gestureVertical) { v -> settings.update { it.copy(gestureVertical = v) } }
                            Hairline()
                            ToggleRow("Haptic feedback", s.hapticsOn) { v -> settings.update { it.copy(hapticsOn = v) } }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Subtitles")
                        SettingsCard(padded = true) {
                            ToggleRow("Show subtitles", s.showSubtitles) { v -> settings.update { it.copy(showSubtitles = v) } }
                            SettingBlock("Language", value = Settings.Languages.firstOrNull { it.first == s.subtitleLanguage }?.second ?: s.subtitleLanguage) {
                                ChoiceRow(listOf("en", "es", "fr", "de").map { code -> null to (Settings.Languages.first { it.first == code }.second.take(7)) }, listOf("en", "es", "fr", "de").indexOf(s.subtitleLanguage).coerceAtLeast(0), { i -> settings.update { it.copy(subtitleLanguage = listOf("en", "es", "fr", "de")[i]) } })
                            }
                            SettingBlock("Size") {
                                ChoiceRow(listOf("Small", "Normal", "Large", "Huge").map { null to it }, Settings.SubtitleSizes.indexOf(s.subtitleSize).coerceAtLeast(0), { i -> settings.update { it.copy(subtitleSize = Settings.SubtitleSizes[i]) } })
                            }
                        }
                    }
                    SettingsPage.Downloads -> {
                        SettingsTitle("Quality")
                        SettingsCard(padded = true) {
                            SettingBlock("Keep up to", value = s.downloadHeight?.let { "${it}p" } ?: "Best") {
                                ChoiceRow(Settings.QualityChoices.map { null to (it?.let { h -> "${h}p" } ?: "Best") }, Settings.QualityChoices.indexOf(s.downloadHeight).coerceAtLeast(0), { i -> settings.update { it.copy(downloadHeight = Settings.QualityChoices[i]) } })
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Automatic")
                        SettingsCard(padded = true) {
                            SettingBlock("Save the next episodes when one ends", value = if (s.autoDownloadNext == 0) "Off" else "${s.autoDownloadNext}") {
                                ChoiceRow(Settings.AutoDownloadChoices.map { null to if (it == 0) "Off" else "$it" }, Settings.AutoDownloadChoices.indexOf(s.autoDownloadNext).coerceAtLeast(0), { i -> settings.update { it.copy(autoDownloadNext = Settings.AutoDownloadChoices[i]) } })
                            }
                            SettingBlock("Keep saved episodes under", value = if (s.storageCapGb == 0) "No limit" else "${s.storageCapGb} GB") {
                                ChoiceRow(Settings.StorageCaps.map { null to if (it == 0) "None" else "${it} GB" }, Settings.StorageCaps.indexOf(s.storageCapGb).coerceAtLeast(0), { i -> settings.update { it.copy(storageCapGb = Settings.StorageCaps[i]) } })
                            }
                        }
                        Text((if (mouse) "" else "Saving ahead only happens on Wi-Fi. ") + "When the limit is passed, episodes you have watched go first, oldest first.", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Housekeeping")
                        SettingsCard {
                            ToggleRow("Delete an episode once watched", s.deleteWatchedDownloads) { v -> settings.update { it.copy(deleteWatchedDownloads = v) } }
                            if (!mouse) { // a desktop can't tell which kind of connection it has
                                Hairline()
                                ToggleRow("Only save on Wi-Fi", s.wifiOnlyDownloads) { v -> settings.update { it.copy(wifiOnlyDownloads = v) } }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Storage")
                        SettingsCard {
                            ActionRow("Delete episodes you have watched", "Delete") { val n = guard.deleteWatched(); note = if (n == 0) "Nothing watched is saved." else "Removed $n episodes." }
                            Hairline()
                            ActionRow("${doc.items.count { it.state == app.thraize.yume.data.downloads.DownloadState.Done }} saved · ${formatBytes(doc.items.sumOf { it.bytes })}", "Delete all") { if (doc.items.isNotEmpty()) confirmDelete = true }
                        }
                        Text("Saving continues while the app is open. An interrupted episode picks up where it stopped.", style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
                    }
                    SettingsPage.About -> {
                        SettingsTitle("Notifications")
                        SettingsCard {
                            ToggleRow("Tell me when a show in my library airs", s.airingAlerts) { v ->
                                scope.launch {
                                    val on = alerts.setEnabled(v)
                                    if (v && !on) note = "Allow notifications for Yume in Settings to turn this on."
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Backup")
                        SettingsCard {
                            ActionRow("Library, progress and settings", "Export") {
                                scope.launch { note = if (files.share("yume-backup.json", backup.export())) null else "Could not save the backup." }
                            }
                            Hairline()
                            ActionRow("Add a backup to this device", "Import") {
                                scope.launch {
                                    val text = files.pickText() ?: return@launch
                                    note = try { "Added ${backup.restore(text)} shows from the backup." } catch (e: BackupException) { e.message }
                                }
                            }
                        }
                        note?.let { Text(it, style = YumeType.small, color = c.inkSoft, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Credits")
                        SettingsCard(padded = true) {
                            Text("Catalog, scores, schedule and artwork come from AniList's public API. No account, no tracking.", style = YumeType.caption, color = c.ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("Sources")
                        SettingsCard(padded = true) {
                            Text("Episodes are read from Miruro, the site ani-cli uses (${YumeConfig.MIRURO_BASE}), as an anonymous visitor: no logins, no workarounds for blocks. It is unofficial and can change or stop at any time. It may carry copies of licensed shows, so check its terms and your local law before sharing a build.", style = YumeType.caption, color = c.ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                            Text("Each show's page also lists the official services AniList knows for it.", style = YumeType.caption, color = c.inkSoft, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        }
                        Spacer(Modifier.height(18.dp))
                        SettingsTitle("App")
                        SettingsCard { ActionRow("Yume 0.1.0", "") { } }
                    }
                }
                Spacer(Modifier.height(140.dp))
            }
        }
        PageScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
    if (confirmDelete) {
        YumeDialog(title = "Delete everything saved?", body = "Every saved episode and its subtitles will be removed from this device.", confirm = "Delete all", destructive = true,
            onConfirm = { downloads.deleteAll(); confirmDelete = false }, onDismiss = { confirmDelete = false })
    }
}

/** The keys a desktop window answers to. */
@Composable
private fun ShortcutsCard() {
    val c = Yume.colors
    KeyboardShortcuts.forEachIndexed { g, (group, keys) ->
        if (g > 0) Spacer(Modifier.height(18.dp))
        SettingsTitle("Keyboard: ${group.lowercase()}")
        SettingsCard {
            keys.forEachIndexed { i, (what, key) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(what, style = YumeType.button, color = c.ink, modifier = Modifier.weight(1f))
                    Text(key, style = YumeType.chip, color = c.inkSoft, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.inkSoft.copy(alpha = 0.12f)).padding(horizontal = 9.dp, vertical = 4.dp))
                }
                if (i < keys.lastIndex) Hairline()
            }
        }
    }
}
