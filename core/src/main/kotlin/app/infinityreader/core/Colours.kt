package app.infinityreader.core

import kotlin.math.pow

/** Every colour the interface uses, as 0xAARRGGBB. Built from two hues so each palette stays consistent. */
data class Scheme(
    val primary: Int, val onPrimary: Int, val primaryContainer: Int, val onPrimaryContainer: Int,
    val accent: Int, val onAccent: Int, val accentContainer: Int, val onAccentContainer: Int,
    val background: Int, val surface: Int, val surfaceRaised: Int, val surfaceHigh: Int,
    val text: Int, val textQuiet: Int, val outline: Int, val outlineQuiet: Int,
    val error: Int, val onError: Int,
    val threads: List<Int>,
)

object Colours {
    private class Hues(val main: Float, val mainSat: Float, val accent: Float, val accentSat: Float)

    private fun hues(p: Palette) = when (p) {
        Palette.FERN, Palette.PHONE -> Hues(164f, 0.52f, 34f, 0.78f)
        Palette.HARBOUR -> Hues(204f, 0.58f, 14f, 0.70f)
        Palette.CLAY -> Hues(16f, 0.50f, 186f, 0.42f)
        Palette.PLUM -> Hues(322f, 0.38f, 46f, 0.66f)
        Palette.GRAPHITE -> Hues(210f, 0.06f, 210f, 0.10f)
    }

    fun scheme(palette: Palette, dark: Boolean, black: Boolean): Scheme {
        val h = hues(palette)
        fun m(l: Float, s: Float = h.mainSat) = hsl(h.main, s, l)
        fun a(l: Float, s: Float = h.accentSat) = hsl(h.accent, s, l)
        fun n(l: Float) = hsl(h.main, 0.09f, l)
        // Six hues a step apart, starting at the palette's own, for the lines beside replies.
        val threads = List(6) { hsl((h.main + it * 61f) % 360f, if (palette == Palette.GRAPHITE) 0.12f else 0.45f, if (dark) 0.62f else 0.44f) }
        return if (!dark) Scheme(
            m(0.27f), n(0.99f), m(0.88f, 0.42f), m(0.15f), a(0.32f), n(0.99f), a(0.88f), a(0.17f),
            n(0.965f), n(0.985f), n(0.94f), n(0.905f), n(0.11f), n(0.34f), n(0.55f), n(0.84f),
            hsl(4f, 0.65f, 0.40f), n(0.99f), threads,
        ) else Scheme(
            m(0.70f, h.mainSat * 0.8f), m(0.10f), m(0.22f), m(0.88f, 0.35f), a(0.72f), a(0.12f), a(0.23f, h.accentSat * 0.6f), a(0.89f),
            if (black) BLACK else n(0.075f), if (black) BLACK else n(0.095f), if (black) n(0.07f) else n(0.13f), if (black) n(0.11f) else n(0.18f),
            n(0.92f), n(0.70f), n(0.48f), if (black) n(0.16f) else n(0.23f), hsl(4f, 0.80f, 0.76f), hsl(4f, 0.8f, 0.12f), threads,
        )
    }

    /** WCAG contrast ratio, from 1 to 21. */
    fun contrast(a: Int, b: Int): Double {
        val (x, y) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (x + 0.05) / (y + 0.05)
    }

    private fun luminance(c: Int): Double {
        fun ch(v: Int) = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch(c shr 16 and 255) + 0.7152 * ch(c shr 8 and 255) + 0.0722 * ch(c and 255)
    }

    fun hsl(h: Float, s: Float, l: Float): Int {
        val a = s * minOf(l, 1 - l)
        fun f(n: Int): Int {
            val k = (n + h / 30f) % 12f
            return ((l - a * maxOf(-1f, minOf(k - 3, 9 - k, 1f))) * 255 + 0.5f).toInt().coerceIn(0, 255)
        }
        return (255 shl 24) or (f(0) shl 16) or (f(8) shl 8) or f(4)
    }

    private const val BLACK = 0xFF000000.toInt()
}
