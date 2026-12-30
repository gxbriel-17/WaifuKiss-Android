package dev.gxbriel.lite.artwork

import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.GameStore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun ArtPaletteObserver(
    character: Character,
    store: GameStore,
    fallback: List<Color>,
    onPalette: (List<Color>) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(character.id) {
        snapshotFlow {
            val stageIndex = store.progress.getValue(character.id).completed
                .coerceAtMost(character.stages.lastIndex)
            character.stages.getOrNull(stageIndex)?.art
        }.distinctUntilChanged().collectLatest { art ->
            if (art == null) {
                onPalette(fallback)
                return@collectLatest
            }
            val request = ImageRequest.Builder(context)
                .data("file:///android_asset/$art")
                .size(32, 32)
                .allowHardware(false)
                .build()
            val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
                ?: return@collectLatest
            val buckets = HashMap<Int, LongArray>()
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    if ((pixel ushr 24) > 128) {
                        val red = (pixel shr 16) and 0xFF
                        val green = (pixel shr 8) and 0xFF
                        val blue = pixel and 0xFF
                        val key = ((red shr 5) shl 6) or ((green shr 5) shl 3) or (blue shr 5)
                        val bucket = buckets.getOrPut(key) { LongArray(4) }
                        bucket[0] += red
                        bucket[1] += green
                        bucket[2] += blue
                        bucket[3]++
                    }
                }
            }
            val topColors = buckets.values.sortedByDescending { it[3] }.take(5).map { bucket ->
                val count = bucket[3].coerceAtLeast(1)
                Color((bucket[0] / count).toInt(), (bucket[1] / count).toInt(), (bucket[2] / count).toInt())
            }
            if (topColors.isNotEmpty()) onPalette(List(5) { topColors[it % topColors.size] })
        }
    }
}
