package dev.gxbriel.lite.artwork

import android.os.Build
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import dev.gxbriel.lite.*

internal fun artworkBlurFraction(progress: Float): Float {
    val t = ((progress.coerceIn(0f, 1f) - 0.55f) / 0.45f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

@Composable
internal fun Artwork(character: Character, index: Int, modifier: Modifier = Modifier,
                    saturation: Float = 1f, revealProgress: State<Float>? = null,
                    contentScale: ContentScale = ContentScale.Crop,
                    alignment: Alignment = Alignment.TopCenter,
                    requestSize: IntSize? = null) {
    val stage = character.stages[index]
    val context = LocalContext.current
    val model = remember(context, stage.art, requestSize) {
        val assetUri = "file:///android_asset/" + stage.art
        requestSize?.let { size ->
            ImageRequest.Builder(context)
                .data(assetUri)
                .size(size.width, size.height)
                .build()
        } ?: assetUri
    }
    val colorFilter = remember(saturation) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 1f)) })
    }
    val artworkModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && revealProgress != null) {
        val density = LocalDensity.current
        val initialRadius = with(density) { 5.dp.toPx() }
        val blurSteps = remember(initialRadius) {
            Array(9) { step ->
                if (step == 0) null else {
                    val radius = initialRadius * step / 8f
                    BlurEffect(radius, radius, TileMode.Decal)
                }
            }
        }
        // Reuse effects while the reveal moves through visually similar radii.
        val blurFraction = remember(revealProgress) {
            androidx.compose.runtime.derivedStateOf {
                (artworkBlurFraction(revealProgress.value) * 8f).roundToInt().coerceIn(0, 8)
            }
        }
        modifier.graphicsLayer {
            renderEffect = blurSteps[blurFraction.value]
        }
    } else {
        modifier
    }
    val tracedArtworkModifier = if (BuildConfig.BENCHMARK_TRACE) {
        artworkModifier.drawWithContent {
            if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Artwork.draw")
            try {
                drawContent()
            } finally {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
            }
        }
    } else artworkModifier
    Box(tracedArtworkModifier.clip(Corners).background(Panel), contentAlignment = Alignment.Center) {
        if (stage.art != null) {
            var failed by remember(stage.art) { mutableStateOf(false) }
            AsyncImage(model = model,
                contentDescription = character.name + " · " + stage.title,
                contentScale = contentScale, alignment = alignment,
                modifier = Modifier.fillMaxSize(),
                colorFilter = colorFilter,
                onError = { failed = true }, onSuccess = { failed = false })
            if (failed) Text("Изображение недоступно", color = Muted)
        } else {
            val color = Color(character.color)
            Canvas(Modifier.fillMaxSize()) {
                drawRect(brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.7f), Ink)))
                val center = Offset(size.width * 0.5f, size.height * 0.40f)
                val radius = size.minDimension * (0.22f + (index % 6) * 0.035f)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.8f), Color.Transparent),
                    center = center, radius = radius * 2f), radius * 2f, center)
                repeat(5) { n ->
                    val x = size.width * (0.15f + n * 0.18f)
                    val y = size.height * (0.18f + ((n * 7 + index * 3) % 9) * 0.075f)
                    drawCircle(Paper.copy(alpha = 0.5f), size.minDimension * 0.008f, Offset(x, y))
                }
                drawCircle(Paper.copy(alpha = 0.83f), radius * 0.38f, center)
                drawCircle(color.copy(alpha = 0.95f), radius * 0.35f,
                    center + Offset(radius * 0.15f, -radius * 0.10f))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text("DEMO  /  0${index + 1}", color = Paper, fontSize = 10.sp, letterSpacing = 2.sp)
                Text(stage.title, color = Paper, fontWeight = FontWeight.Medium)
            }
        }
    }
}
