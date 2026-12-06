package com.metrolist.android.ui.theme

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class ArtworkColors(
    val dominant: Color,
    val vibrant: Color,
    val darkBackdrop: Color,
    val accentGlow: Color,
)

@Composable
fun rememberArtworkColors(thumbnailUrl: String?): ArtworkColors {
    val context = LocalContext.current
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackTertiary = MaterialTheme.colorScheme.tertiary
    val fallbackSurface = MaterialTheme.colorScheme.surfaceContainerLow

    val defaultPalette = ArtworkColors(
        dominant = fallbackPrimary,
        vibrant = fallbackTertiary,
        darkBackdrop = fallbackSurface,
        accentGlow = fallbackPrimary,
    )

    val extracted by produceState(initialValue = defaultPalette, key1 = thumbnailUrl) {
        if (thumbnailUrl.isNullOrBlank()) {
            value = defaultPalette
            return@produceState
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val request = ImageRequest.Builder(context)
                    .data(thumbnailUrl)
                    .allowHardware(false)
                    .size(192)
                    .build()
                val bitmap: Bitmap = loader.execute(request).image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bitmap)
                    .maximumColorCount(24)
                    .clearFilters()
                    .generate()

                val maxPop = palette.swatches.maxOfOrNull { it.population }?.coerceAtLeast(1) ?: 1
                val chromaticSwatch = palette.swatches
                    .filter { it.hsl[1] > 0.14f && it.hsl[2] in 0.12f..0.88f }
                    .maxByOrNull { sw ->
                        val popRatio = sw.population.toFloat() / maxPop.toFloat()
                        sw.hsl[1] * 0.65f + popRatio * 0.35f
                    }

                val vibrantRgb = palette.vibrantSwatch?.rgb
                    ?: chromaticSwatch?.rgb
                    ?: palette.lightVibrantSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: defaultPalette.vibrant.toArgb()

                val dominantRgb = palette.dominantSwatch?.rgb
                    ?: chromaticSwatch?.rgb
                    ?: vibrantRgb

                val darkRgb = palette.darkVibrantSwatch?.rgb
                    ?: palette.darkMutedSwatch?.rgb
                    ?: darkenRgb(dominantRgb, 0.32f)

                val glowRgb = palette.lightVibrantSwatch?.rgb
                    ?: boostGlowRgb(vibrantRgb)

                ArtworkColors(
                    dominant = tuneHsv(Color(dominantRgb), minSat = 0.42f, minVal = 0.45f, maxVal = 0.92f),
                    vibrant = tuneHsv(Color(vibrantRgb), minSat = 0.62f, minVal = 0.62f, maxVal = 0.98f),
                    darkBackdrop = tuneHsv(Color(darkRgb), minSat = 0.35f, minVal = 0.14f, maxVal = 0.34f),
                    accentGlow = tuneHsv(Color(glowRgb), minSat = 0.68f, minVal = 0.78f, maxVal = 1.0f),
                )
            }.getOrNull()
        }
        value = result ?: defaultPalette
    }
    return extracted
}

private fun tuneHsv(
    color: Color,
    minSat: Float,
    minVal: Float,
    maxVal: Float,
): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), hsv)
    if (hsv[1] > 0.04f && hsv[1] < minSat) {
        hsv[1] = minSat
    }
    hsv[2] = hsv[2].coerceIn(minVal, maxVal)
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun darkenRgb(rgb: Int, factor: Float): Int {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(rgb, hsv)
    hsv[2] = (hsv[2] * factor).coerceIn(0.08f, 0.32f)
    return AndroidColor.HSVToColor(hsv)
}

private fun boostGlowRgb(rgb: Int): Int {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(rgb, hsv)
    hsv[1] = (hsv[1] * 1.15f).coerceIn(0.55f, 1.0f)
    hsv[2] = (hsv[2] * 1.25f).coerceIn(0.75f, 1.0f)
    return AndroidColor.HSVToColor(hsv)
}
