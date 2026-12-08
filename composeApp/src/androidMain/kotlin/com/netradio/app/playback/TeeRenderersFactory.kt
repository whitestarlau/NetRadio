package com.netradio.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.netradio.app.asr.PcmTeeProcessor

/**
 * Builds the audio sink with the subtitle tee installed.
 *
 * Two details that are easy to get wrong:
 *  - the tee is a pass-through processor, so the played format is unchanged;
 *  - offload is explicitly disabled for this player. With hardware offload the decoder writes
 *    straight to the DSP and `AudioProcessor.queueInput` is never called, i.e. subtitles would
 *    silently receive nothing.
 */
@OptIn(UnstableApi::class)
class TeeRenderersFactory(
    context: Context,
    private val tee: PcmTeeProcessor,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setAudioProcessors(arrayOf(tee))
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioOffloadSupportProvider { _, _ -> AudioOffloadSupport.DEFAULT_UNSUPPORTED }
        .build()
}
