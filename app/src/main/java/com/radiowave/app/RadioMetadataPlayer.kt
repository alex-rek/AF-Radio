package com.radiowave.app

import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks

/** Preserve native ICY/ID3 updates, adding a station fallback for system controllers. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class RadioMetadataPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {
    private var streamMetadata = MediaMetadata.EMPTY

    init {
        // ExoPlayer can retain accumulated stream fields across a playlist replacement.
        // Only accept metadata delivered for the current station, and reset on transition.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                streamMetadata = MediaMetadata.EMPTY
                invalidateState()
            }

            override fun onMetadata(metadata: Metadata) { updateStreamMetadata(metadata) }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    for (index in 0 until group.length) {
                        if (group.isTrackSelected(index)) {
                            group.getTrackFormat(index).metadata?.let(::updateStreamMetadata)
                        }
                    }
                }
            }
        })
    }

    private fun updateStreamMetadata(metadata: Metadata) {
        val update = MediaMetadata.Builder().populateFromMetadata(metadata).build()
        val next = when {
            update.title != null -> update
            update.artist != null -> streamMetadata.buildUpon().setArtist(update.artist).build()
            else -> return
        }
        if (next != streamMetadata) {
            streamMetadata = next
            invalidateState()
        }
    }

    override fun getState(): State {
        val state = super.getState()
        if (!player.isCommandAvailable(Player.COMMAND_GET_TIMELINE)) return state
        return state.buildUpon().setPlaylist(player.currentTimeline, player.currentTracks,
            stationFallback(streamMetadata)).build()
    }

    private fun stationFallback(metadata: MediaMetadata): MediaMetadata {
        val station = player.currentMediaItem?.mediaMetadata?.station ?: return metadata
        val title = cleanRadioText(metadata.title) ?: station.toString()
        return (player.currentMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY).buildUpon()
            .populate(metadata).setTitle(title).setDisplayTitle(title)
            .setArtist(cleanRadioText(metadata.artist) ?: station)
            .setSubtitle(station).setStation(station).build()
    }

}

internal fun cleanRadioText(value: CharSequence?): String? = value?.toString()
    ?.replace(Regex("[\\p{Cc}\\s]+"), " ")?.trim()?.takeIf { it.isNotEmpty() }

/** ICY often supplies one combined title; do not guess how to split artist/title. */
internal fun radioTrackText(title: CharSequence?, artist: CharSequence?, station: CharSequence?): String? {
    val name = cleanRadioText(station)
    val track = cleanRadioText(title)?.takeUnless { it.equals(name, ignoreCase = true) } ?: return null
    val performer = cleanRadioText(artist)?.takeUnless {
        it.equals(name, ignoreCase = true) || it.equals(track, ignoreCase = true)
    }
    return if (performer == null) track else "$performer — $track"
}
