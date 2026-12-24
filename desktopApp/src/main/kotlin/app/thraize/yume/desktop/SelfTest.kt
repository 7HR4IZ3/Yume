package app.thraize.yume.desktop

import app.thraize.yume.core.player.MpvPlayerController
import app.thraize.yume.core.storage.fileUrl
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.feature.player.PlayerSession
import kotlinx.coroutines.delay
import okio.Path.Companion.toOkioPath
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.net.ssl.SSLContext

/**
 * `yume --self-test`: opens the real window on an empty, throwaway library and plays a six-second clip packed with the app, shaped
 * like the real streams (HLS with segments named .jpg). CI runs it on the finished packages, where a missing library or Java
 * module would otherwise only show up on somebody's computer.
 */
object SelfTest {
    private val files = listOf("index.m3u8", "segment-0.jpg", "segment-1.jpg")

    lateinit var folder: Path
        private set

    fun prepare() {
        folder = Files.createTempDirectory("yume-self-test")
        System.setProperty("yume.home", folder.toString())
        for (name in files) {
            val source = checkNotNull(SelfTest::class.java.getResourceAsStream("/self-test/$name")) { "$name is not packed" }
            source.use { Files.copy(it, folder.resolve(name)) }
        }
    }

    /** Returns the exit code: 0 when the clip played and was drawn. */
    suspend fun run(session: PlayerSession, player: MpvPlayerController): Int {
        SSLContext.getDefault() // https needs modules a trimmed Java may lack
        delay(1_000)
        session.open(PlayRequest(MediaSpec(fileUrl(folder.resolve("index.m3u8").toOkioPath())), title = "Self test"))
        repeat(120) {
            delay(250)
            val s = player.state.value
            if (s.error != null) return report("FAILED: ${s.error}", 1)
            if (s.positionMs > 1_500 && s.durationMs in 5_000..7_000 && player.hasPicture) {
                return report("OK: played to ${s.positionMs} ms of ${s.durationMs}, ${s.audioTracks.size} audio track(s)", 0)
            }
        }
        return report("FAILED: nothing played within 30 seconds (${player.state.value})", 1)
    }

    private fun report(text: String, code: Int): Int {
        println(text)
        System.getenv("SELF_TEST_LOG")?.let { File(it).writeText(text + "\n") }
        return code
    }
}
