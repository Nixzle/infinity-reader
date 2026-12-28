package app.infinityreader.ui

import android.view.HapticFeedbackConstants
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infinityreader.R
import app.infinityreader.canUseDynamicColour
import app.infinityreader.core.AppSettings
import app.infinityreader.core.Colours
import app.infinityreader.core.Palette
import app.infinityreader.core.Scheme

@OptIn(ExperimentalTextApi::class)
private fun lora(weight: Int) = Font(R.font.lora, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Titles are set in a book face; everything you operate is set in the phone's own font. */
val TitleFace = FontFamily(lora(500), lora(600))

@Immutable
class Look(val settings: AppSettings, val dark: Boolean, val threads: List<Color>, val buzz: () -> Unit) {
    fun gap(d: Dp): Dp = d * settings.spacing
    val motion: Boolean get() = !settings.reduceMotion
}

val LocalLook = staticCompositionLocalOf<Look> { error("ReaderTheme is missing") }

@Composable
fun ReaderTheme(settings: AppSettings, dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scheme = remember(settings.palette, dark, settings.amoled) { Colours.scheme(settings.palette, dark, settings.amoled) }
    val colours = remember(scheme, settings.palette, context) {
        if (settings.palette == Palette.PHONE && canUseDynamicColour) {
            val c = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (dark && settings.amoled) c.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black) else c
        } else material(scheme, dark)
    }
    val buzz = remember(view, settings.haptics) {
        { if (settings.haptics) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
    }
    val look = remember(settings, dark, scheme, buzz) { Look(settings, dark, scheme.threads.map(::Color), { buzz() }) }
    val density = LocalDensity.current
    // The app's text size multiplies the phone's, so large system text is always respected.
    val scaled = remember(density, settings.textScale) { Density(density.density, density.fontScale * settings.textScale) }
    CompositionLocalProvider(LocalLook provides look, LocalDensity provides scaled) {
        MaterialTheme(colorScheme = colours, typography = type, shapes = shapes, content = content)
    }
}

private fun material(s: Scheme, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(s.primary), onPrimary = Color(s.onPrimary), primaryContainer = Color(s.primaryContainer), onPrimaryContainer = Color(s.onPrimaryContainer),
        secondary = Color(s.accent), onSecondary = Color(s.onAccent), secondaryContainer = Color(s.accentContainer), onSecondaryContainer = Color(s.onAccentContainer),
        tertiary = Color(s.accent), onTertiary = Color(s.onAccent), tertiaryContainer = Color(s.accentContainer), onTertiaryContainer = Color(s.onAccentContainer),
        background = Color(s.background), onBackground = Color(s.text), surface = Color(s.surface), onSurface = Color(s.text),
        surfaceVariant = Color(s.surfaceHigh), onSurfaceVariant = Color(s.textQuiet), surfaceTint = Color(s.primary),
        surfaceContainerLowest = Color(s.background), surfaceContainerLow = Color(s.surfaceRaised), surfaceContainer = Color(s.surfaceRaised),
        surfaceContainerHigh = Color(s.surfaceHigh), surfaceContainerHighest = Color(s.surfaceHigh),
        outline = Color(s.outline), outlineVariant = Color(s.outlineQuiet), error = Color(s.error), onError = Color(s.onError),
        inverseSurface = Color(s.text), inverseOnSurface = Color(s.background),
    )
}

private val shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(26.dp))

private val type = Typography().run {
    fun TextStyle.title(weight: Int) = copy(fontFamily = TitleFace, fontWeight = FontWeight(weight), letterSpacing = 0.sp)
    copy(
        headlineMedium = headlineMedium.title(600),
        headlineSmall = headlineSmall.title(600),
        titleLarge = titleLarge.title(600),
        titleMedium = titleMedium.title(600).copy(fontSize = 17.sp, lineHeight = 23.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.1.sp),
    )
}
