package app.adrate.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The player the UI sees (SPEC §7.2): no seeking, skipping or speed changes. Removing a command
 * only hides it from UIs; the seek methods are also made no-ops. The server clock is the real
 * enforcement, this is the user-facing half.
 */
@UnstableApi
class NoSeekPlayer(player: Player) : ForwardingPlayer(player) {

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon().removeAll(*BLOCKED).build()

    override fun isCommandAvailable(command: Int): Boolean =
        command !in BLOCKED && super.isCommandAvailable(command)

    override fun seekTo(positionMs: Long) = Unit
    override fun seekTo(mediaItemIndex: Int, positionMs: Long) = Unit
    override fun seekToDefaultPosition() = Unit
    override fun seekToDefaultPosition(mediaItemIndex: Int) = Unit
    override fun seekBack() = Unit
    override fun seekForward() = Unit
    override fun seekToPrevious() = Unit
    override fun seekToPreviousMediaItem() = Unit
    override fun seekToNext() = Unit
    override fun seekToNextMediaItem() = Unit
    override fun setPlaybackSpeed(speed: Float) = Unit
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = Unit

    companion object {
        val BLOCKED = intArrayOf(
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SET_SPEED_AND_PITCH,
        )
    }
}
