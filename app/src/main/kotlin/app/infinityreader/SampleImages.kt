package app.infinityreader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import app.infinityreader.core.Colours
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.pxOrElse
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Draws a landscape from a seed for sample://image/seed/WxH.jpg, so sample posts need no network and no photographs. */
class SampleImages(private val uri: Uri, private val options: Options) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val seed = uri.pathSegments.firstOrNull().orEmpty()
        val (w, h) = uri.lastPathSegment.orEmpty().substringBefore('.').split('x').mapNotNull { it.toIntOrNull() }.let { if (it.size == 2) it[0] to it[1] else 1200 to 800 }
        val want = options.size.width.pxOrElse { w }.coerceIn(64, w)
        val scale = want.toFloat() / w
        val bitmap = draw(seed, want, (h * scale).toInt().coerceAtLeast(64))
        return DrawableResult(BitmapDrawable(options.context.resources, bitmap), isSampled = scale < 1f, dataSource = DataSource.MEMORY)
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == "sample") SampleImages(data, options) else null
    }

    companion object {
        fun draw(seed: String, w: Int, h: Int): Bitmap {
            val r = Random(seed.hashCode())
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val hue = r.nextInt(360).toFloat()
            val night = r.nextInt(3) == 0
            val top = Colours.hsl(hue, 0.35f, if (night) 0.12f else 0.62f)
            val low = Colours.hsl((hue + 35 + r.nextInt(40)) % 360, 0.6f, if (night) 0.36f else 0.84f)
            paint.shader = LinearGradient(0f, 0f, 0f, h * 0.8f, top, low, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
            val unit = minOf(w, h).toFloat()
            if (night) {
                paint.color = 0xCCFFFFFF.toInt()
                repeat(90) { c.drawCircle(r.nextFloat() * w, r.nextFloat() * h * 0.6f, unit * (0.0012f + r.nextFloat() * 0.0028f), paint) }
            }
            paint.color = Colours.hsl((hue + 40) % 360, 0.8f, if (night) 0.88f else 0.93f)
            c.drawCircle(w * (0.2f + r.nextFloat() * 0.6f), h * (0.16f + r.nextFloat() * 0.22f), unit * (0.05f + r.nextFloat() * 0.05f), paint)
            val layers = 4
            for (i in 0 until layers) {
                val t = i / (layers - 1f)
                paint.color = Colours.hsl((hue + 150 + i * 6) % 360, 0.28f, (if (night) 0.24f else 0.56f) * (1f - t * 0.66f))
                val base = h * (0.5f + 0.13f * i)
                val waves = 0.7f + r.nextFloat() * 1.4f
                val phase = r.nextFloat() * 6.28f
                val rise = h * (0.10f - 0.012f * i)
                val hill = Path().apply {
                    moveTo(0f, h.toFloat())
                    for (s in 0..60) {
                        val x = s / 60f
                        val y = sin(x * waves * 2 * PI + phase) + 0.45 * sin(x * waves * 5 * PI + phase * 2)
                        lineTo(x * w, base - rise * y.toFloat())
                    }
                    lineTo(w.toFloat(), h.toFloat())
                    close()
                }
                c.drawPath(hill, paint)
            }
            return bitmap
        }
    }
}
