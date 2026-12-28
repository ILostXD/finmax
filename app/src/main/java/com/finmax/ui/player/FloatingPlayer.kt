package com.finmax.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.finmax.playback.PlayerController
import com.finmax.ui.Device
import kotlin.math.roundToInt

/** Android's small window over other apps, on phones and tablets: leaving finmax while a film plays shrinks it to that. */
object FloatingPlayer {
    /** The film is in the small window now: only the picture and its subtitles belong there. */
    var active by mutableStateOf(false)

    /** What the window should look like, while leaving finmax would open it. */
    private var ready: PictureInPictureParams? = null

    fun supported(context: Context) = Device.touch && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Android 12 and newer open the window by themselves, in step with the swipe home. */
    fun onLeaving(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) ready?.let { runCatching { activity.enterPictureInPictureMode(it) } }
    }

    internal fun set(activity: Activity, on: Boolean, video: Rational?) {
        val params = PictureInPictureParams.Builder().apply {
            // Android allows nothing wider than 2.39:1 and refuses the whole window otherwise.
            val shape = video?.takeIf { it.toFloat() in 0.42f..2.39f } ?: if ((video?.toFloat() ?: 0f) > 2.39f) Rational(239, 100) else Rational(16, 9)
            setAspectRatio(shape)
            // Where the picture is now, so the window grows out of it and not out of the black bars.
            val w = activity.window.decorView.width
            val h = activity.window.decorView.height
            if (video != null && w > 0 && h > 0) {
                val pw = minOf(w.toFloat(), h * video.toFloat())
                val ph = pw / video.toFloat()
                setSourceRectHint(Rect(((w - pw) / 2).roundToInt(), ((h - ph) / 2).roundToInt(), ((w + pw) / 2).roundToInt(), ((h + ph) / 2).roundToInt()))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(on)
        }.build()
        ready = params.takeIf { on }
        runCatching { activity.setPictureInPictureParams(params) }
    }
}

/** Play and pause in the window come from the player's media session. [on]: leaving finmax now should keep the film in view. */
@Composable
internal fun FloatingPlayerWindow(activity: Activity, pc: PlayerController, on: Boolean) {
    if (!FloatingPlayer.supported(activity)) return
    val size = pc.videoSize
    val video = if (size.width > 0 && size.height > 0) Rational((size.width * size.pixelWidthHeightRatio).roundToInt(), size.height) else null
    LaunchedEffect(on, video, Device.width, Device.height) { FloatingPlayer.set(activity, on, video) }
    DisposableEffect(activity) { onDispose { FloatingPlayer.set(activity, false, null) } }
}
