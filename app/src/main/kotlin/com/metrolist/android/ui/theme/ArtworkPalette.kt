package com.metrolist.android.ui.theme

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.ImageLoader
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
                val loader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(thumbnailUrl)
                    .allowHardware(false)
                    .size(144)
                    .build()
                val bitmap: Bitmap = loader.execute(request).image?.toBitmap() ?: return@runCatching null
                val palette = Palette.from(bitmap).generate()
                val dominant = palette.getDominantColor(0)
                val vibrant = palette.getVibrantColor(dominant)
                val darkVibrant = palette.getDarkVibrantColor(palette.getDarkMutedColor(dominant))
                val lightVibrant = palette.getLightVibrantColor(vibrant)
                ArtworkColors(
                    dominant = if (dominant != 0) Color(dominant) else defaultPalette.dominant,
                    vibrant = if (vibrant != 0) Color(vibrant) else defaultPalette.vibrant,
                    darkBackdrop = if (darkVibrant != 0) Color(darkVibrant) else defaultPalette.darkBackdrop,
                    accentGlow = if (lightVibrant != 0) Color(lightVibrant) else defaultPalette.accentGlow,
                )
            }.getOrNull()
        }
        value = result ?: defaultPalette
    }
    return extracted
}
