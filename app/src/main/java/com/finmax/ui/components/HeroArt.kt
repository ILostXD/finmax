package com.finmax.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A carousel picture with its glass already on it. */
internal class HeroPicture(val url: String, val image: ImageBitmap)

/**
 * The carousel's background, [url] now and [next], the ones likely to follow, kept ready. Each is one finished
 * picture: putting the glass together on screen took ~10 full-screen passes, redone on every frame while
 * a slide's art was still fading in. Until a picture is ready the last one stays up. Behind rows, [restMs]
 * keeps the work and the fade out of the way while the focus is still moving.
 */
@Composable
internal fun rememberHeroPicture(url: String?, next: List<String>, glass: BakedGlass = BakedGlass.Hero, restMs: Long = 0): HeroPicture? {
    val context = LocalContext.current
    val loader = SingletonImageLoader.get(context)
    fun request(u: String) = ImageRequest.Builder(context).data(u).size(Size.ORIGINAL).memoryCacheKey(glass.key(u)).transformations(glass).build()
    // Coming back to the page shows it in the first frame. The page holds on to its last one: the pictures of the
    // title opened from here push it out of the cache.
    val last = com.finmax.ui.entryState(glass.key("last")) { arrayOfNulls<HeroPicture>(1) }
    var shown by remember {
        mutableStateOf(last[0]?.takeIf { it.url == url } ?: url?.let { u -> (loader.memoryCache?.get(MemoryCache.Key(glass.key(u)))?.image as? BitmapImage)?.let { HeroPicture(u, it.bitmap.asImageBitmap()) } })
    }
    LaunchedEffect(url, next) {
        if (restMs > 0) delay(restMs)
        if (url == null) { shown = null; return@LaunchedEffect }
        if (shown?.url != url) {
            val image = (loader.execute(request(url)) as? SuccessResult)?.image as? BitmapImage
            // No art to be had: plain black rather than the previous title's picture.
            shown = image?.let { HeroPicture(url, it.bitmap.asImageBitmap()) }
        }
        // One after the other, nearest first.
        next.forEach { loader.execute(request(it)) }
    }
    last[0] = shown
    return shown
}

/**
 * The picture travels with the words ([direction] 0: it stays put). The new one fades in over the old one, which stays up underneath:
 * fading both at once dipped the whole screen to black between slides. Each picture goes on past the
 * screen as its own reflection, so moving it never bares an edge.
 */
@Composable
internal fun HeroArt(picture: HeroPicture?, mirrored: Boolean, direction: Int) {
    AnimatedContent(
        picture,
        contentKey = { it?.url },
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished },
        label = "art",
    ) { p ->
        // Own animations instead of slide and fade transitions: those cut a fading layer off at the screen's edge.
        val place = transition.animateFloat({ tween(420, easing = QuickOut) }, label = "place") {
            when (it) { EnterExitState.PreEnter -> direction.toFloat(); EnterExitState.Visible -> 0f; EnterExitState.PostExit -> -direction.toFloat() }
        }
        val shown = transition.animateFloat({ tween(HeroMs) }, label = "shown") { if (it == EnterExitState.PreEnter) 0f else 1f }
        if (p == null) Box(Modifier.fillMaxSize())
        else Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    if (mirrored) scaleX = -1f
                    translationX = place.value * size.width / 5
                    alpha = shown.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawBehind {
                    val scale = maxOf(size.width / p.image.width, size.height / p.image.height)
                    val at = IntSize((p.image.width * scale).roundToInt(), (p.image.height * scale).roundToInt())
                    val from = IntOffset(((size.width - at.width) / 2).roundToInt(), ((size.height - at.height) / 2).roundToInt())
                    // Flipped copies, not a mirroring shader: with a hardware bitmap that costs a full copy every frame.
                    drawImage(p.image, dstOffset = from, dstSize = at)
                    if (place.value != 0f) for (edge in listOf(from.x.toFloat(), (from.x + at.width).toFloat())) {
                        scale(-1f, 1f, Offset(edge, 0f)) { drawImage(p.image, dstOffset = from, dstSize = at) }
                    }
                },
        )
    }
}

private const val HeroMs = 320

/** Off at full speed, then settles: what a key press starts must be seen to start at once. */
internal val QuickOut = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * What `GlassBackdrop(blur = 64.dp, reach = 0.12f)` draws, text side at the start, as one 16:9 picture,
 * with its [dim] and its bottom fade [fadeFrom]..[fadeTo].
 * The glass is worked out small, since it is soft anyway, and laid under the art in one pass over the
 * pixels: drawing the same layers one by one at full size took the Chromecast 0.8 s a picture.
 */
internal class BakedGlass private constructor(private val dim: Float, private val fadeFrom: Float, private val fadeTo: Float) : Transformation() {
    override val cacheKey = "bakedGlass/$dim/$fadeFrom/$fadeTo"
    fun key(url: String) = "$cacheKey/$url"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap = coroutineScope {
        val art = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
        // The middle 16:9.
        val w = minOf(art.width, art.height * 16 / 9)
        val h = minOf(art.height, w * 9 / 16)
        val left = (art.width - w) / 2
        val top = (art.height - h) / 2
        val soft = softened(art, 64f / 960f, GlassWidth)
        val sw = soft.width
        val glass = IntArray(sw * soft.height).also { soft.getPixels(it, 0, sw, 0, 0, sw, soft.height) }

        // Per column, 0..256: how much of the art shows, how dark the glass is, and where in the small glass it lies.
        fun ramp(at: Float, from: Float, to: Float) = ((at - from) / (to - from)).coerceIn(0f, 1f)
        val sharp = IntArray(w) { (ramp(it / w.toFloat(), 0.42f, 0.82f) * 256).toInt() }
        val tint = FloatArray(w) { (1f - 0.42f) * (1f - 0.5f * (1f - ramp(it / w.toFloat(), 0f, 0.72f))) }
        val scale = sw / art.width.toFloat()
        val column = IntArray(w) { (((left + it + 0.5f) * scale - 0.5f).coerceIn(0f, sw - 1.001f) * 256).toInt() }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val band = (h + Bands - 1) / Bands
        (0 until h step band).map { first ->
            async(Dispatchers.Default) {
                val rows = minOf(band, h - first)
                val px = IntArray(w * rows)
                art.getPixels(px, 0, w, left, top + first, w, rows)
                for (row in 0 until rows) {
                    val y = first + row
                    val gy = ((top + y + 0.5f) * scale - 0.5f).coerceIn(0f, soft.height - 1.001f)
                    val g0 = gy.toInt() * sw
                    val fy = ((gy - gy.toInt()) * 256).toInt()
                    val artHere = ((1f - ramp(y / h.toFloat(), fadeFrom, fadeTo)) * 256).toInt()
                    // A whisper of shade at the very top keeps the top bar legible on bright art.
                    val light = (1f - dim) * (1f - 0.35f * (1f - ramp(y / h.toFloat(), 0f, 0.2f)))
                    val o = row * w
                    for (x in 0 until w) {
                        val c = px[o + x]
                        val a = sharp[x] * artHere shr 8
                        val g = g0 + (column[x] shr 8)
                        val fx = column[x] and 255
                        val p = glass[g]; val q = glass[g + 1]; val r = glass[g + sw]; val s = glass[g + sw + 1]
                        val dim = tint[x] * light * (256 - a) / (256f * 65536f)
                        val keep = light * a / 256f
                        // The remainder is spread over neighbouring pixels, or the dark glass shows bands.
                        val d = Dither[(y and 3) * 4 + (x and 3)]
                        var mixed = 255 shl 24
                        var shift = 16
                        while (shift >= 0) {
                            val up = ((p shr shift) and 255) * (256 - fx) + ((q shr shift) and 255) * fx
                            val low = ((r shr shift) and 255) * (256 - fx) + ((s shr shift) and 255) * fx
                            val v = ((up * (256 - fy) + low * fy) * dim + ((c shr shift) and 255) * keep + d).toInt()
                            mixed = mixed or ((if (v > 255) 255 else v) shl shift)
                            shift -= 8
                        }
                        px[o + x] = mixed
                    }
                }
                out.setPixels(px, 0, w, 0, first, w, rows)
            }
        }.awaitAll()
        // On the graphics chip from the start, or the first frame of the slide waits for 8 MB to be copied there.
        if (hardware) out.copy(Bitmap.Config.HARDWARE, false) ?: out else out
    }

    companion object {
        val Hero = BakedGlass(0f, 0.62f, 1f)
        /** Behind Discover's rows: glass from the middle down. */
        val Rows = BakedGlass(0.2f, 0.36f, 0.56f)
        /** Behind a Discover genre's posters. */
        val Grid = BakedGlass(0.35f, 0.62f, 1f)

        private const val GlassWidth = 240
        private const val Bands = 4
        private val Dither = floatArrayOf(0f, 8f, 2f, 10f, 12f, 4f, 14f, 6f, 3f, 11f, 1f, 9f, 15f, 7f, 13f, 5f).also { d -> d.indices.forEach { d[it] = (d[it] + 0.5f) / 16f } }

        private val hardware = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P && android.os.Build.FINGERPRINT != "robolectric"
    }
}
