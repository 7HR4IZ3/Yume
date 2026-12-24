package app.thraize.yume.core.player

import kotlinx.coroutines.flow.MutableSharedFlow

/** A key pressed while the full player is open. */
enum class PlayerCommand { TogglePlay, Back, Forward, VolumeUp, VolumeDown, Mute, Next, Skip, Subtitles }

/** Keyboard commands on their way to the player screen, which carries them out and shows the same feedback a gesture gets. */
object PlayerCommands {
    val flow = MutableSharedFlow<PlayerCommand>(extraBufferCapacity = 16)

    fun send(command: PlayerCommand) { flow.tryEmit(command) }
}
