package com.finmax.playback

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.finmax.data.FramePacing

/**
 * The hardware video renderer of both players, with frames timed for a TV running at the film's rate ([FramePacing]).
 * @param freshDecoder a new decoder for every surface: the Chromecast's, moved to another one, keeps showing
 *   stale frames (smears, pictures inside pictures).
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
class FilmRenderer(
    context: Context, selector: MediaCodecSelector, joiningMs: Long, fallback: Boolean,
    handler: Handler, listener: VideoRendererEventListener, private val freshDecoder: Boolean,
) : MediaCodecVideoRenderer(
    context, selector, joiningMs, fallback, handler, listener, DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
) {
    private val display: Display? = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    override fun codecNeedsSetOutputSurfaceWorkaround(name: String) =
        freshDecoder || super.codecNeedsSetOutputSurfaceWorkaround(name)

    override fun renderOutputBufferV21(codec: MediaCodecAdapter, index: Int, presentationTimeUs: Long, releaseTimeNs: Long) {
        val later = display?.let { FramePacing.delayNs(it.refreshRate, it.presentationDeadlineNanos) } ?: 0
        super.renderOutputBufferV21(codec, index, presentationTimeUs, releaseTimeNs + later)
    }
}
