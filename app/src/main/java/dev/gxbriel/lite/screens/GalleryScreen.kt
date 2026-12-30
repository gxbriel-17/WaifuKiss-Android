package dev.gxbriel.lite.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import dev.gxbriel.lite.artwork.Artwork
import dev.gxbriel.lite.BuildConfig
import dev.gxbriel.lite.Catalog
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.GalleryHeroineStatus
import dev.gxbriel.lite.GallerySortMode
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.Progress
import dev.gxbriel.lite.classifyHeroineStatus
import dev.gxbriel.lite.computeGalleryStats
import dev.gxbriel.lite.galleryColumnCount
import dev.gxbriel.lite.sortGalleryCharacters
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(FlowPreview::class)
@Composable
internal fun Gallery(
    catalog: Catalog,
    store: GameStore,
    accent: Color,
    gridState: LazyGridState,
    onPreview: (Character, Int) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columnCount = galleryColumnCount(screenWidthDp)

    val galleryPrefs = remember(context) {
        context.getSharedPreferences("gallery_ux_prefs", android.content.Context.MODE_PRIVATE)
    }
    var sortMode by remember(galleryPrefs) {
        mutableStateOf(GallerySortMode.fromKey(galleryPrefs.getString("gallery_sort_mode", null)))
    }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val progressSnapshot = store.progress
    val stats by remember(catalog.characters, store) {
        derivedStateOf { computeGalleryStats(catalog.characters, store.progress) }
    }
    val sortedCharacters by remember(catalog.characters, store, sortMode) {
        derivedStateOf { sortGalleryCharacters(catalog.characters, store.progress, sortMode) }
    }

    val cardRequestSize = with(density) {
        val horizontalPadding = 32.dp
        val spacing = (12 * (columnCount - 1)).dp
        val cardWidth = ((screenWidthDp.dp - horizontalPadding - spacing) / columnCount)
            .coerceAtLeast(80.dp)
            .roundToPx()
        IntSize(cardWidth, (cardWidth * 1.5f).toInt())
    }

    LaunchedEffect(sortedCharacters, gridState, columnCount, cardRequestSize) {
        snapshotFlow {
            if (gridState.isScrollInProgress) null
            else gridState.layoutInfo.visibleItemsInfo.lastOrNull { it.key != "gallery_header" }?.index
        }
            .distinctUntilChanged()
            .debounce(140)
            .collectLatest { lastVisibleItemIndex ->
                if (sortedCharacters.isEmpty() || lastVisibleItemIndex == null) return@collectLatest
                val lastVisibleCharIndex = lastVisibleItemIndex - 1
                val startIndex = lastVisibleCharIndex + 1
                if (startIndex > sortedCharacters.lastIndex) return@collectLatest
                val endIndex = (startIndex + columnCount - 1).coerceAtMost(sortedCharacters.lastIndex)
                val requests = (startIndex..endIndex).mapNotNull { idx ->
                    val ch = sortedCharacters[idx]
                    val progress = (progressSnapshot[ch.id] ?: Progress()).normalized(ch.stages)
                    val finished = ch.stages.isNotEmpty() && progress.completed >= ch.stages.size
                    val stageIndex = progress.completed.coerceAtMost((ch.stages.size - 1).coerceAtLeast(0))
                    val art = ch.stages.getOrNull(stageIndex)?.art ?: return@mapNotNull null
                    val assetPath = if (finished) art else dev.gxbriel.lite.artwork.blurredThumbAssetPath(art)
                    context.imageLoader.enqueue(
                        ImageRequest.Builder(context)
                            .data("file:///android_asset/$assetPath")
                            .size(cardRequestSize.width, cardRequestSize.height)
                            .precision(coil.size.Precision.INEXACT)
                            .build()
                    )
                }
                try {
                    awaitCancellation()
                } finally {
                    requests.forEach { it.dispose() }
                }
            }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        state = gridState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
        modifier = if (BuildConfig.BENCHMARK_TRACE) {
            Modifier.fillMaxSize().drawWithContent {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Gallery.draw")
                try {
                    drawContent()
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                }
            }
        } else Modifier.fillMaxSize()
    ) {
        item(
            span = { GridItemSpan(maxLineSpan) },
            key = "gallery_header",
            contentType = "gallery_header"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Галерея героинь",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Panel,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Всего" to stats.total.toString(),
                                "Готово" to stats.completed.toString(),
                                "В игре" to stats.inProgress.toString(),
                                "Новые" to stats.notStarted.toString()
                            ).forEach { (label, value) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Ink.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        value,
                                        color = Paper,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        label,
                                        color = Muted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { stats.overallProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = accent,
                            trackColor = Ink.copy(alpha = 0.45f),
                            drawStopIndicator = {}
                        )
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Surface(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(12.dp),
                                color = Ink.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Сортировка: ${sortMode.label}",
                                    color = Paper,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                GallerySortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        onClick = {
                                            sortMode = mode
                                            sortMenuExpanded = false
                                            galleryPrefs.edit().putString("gallery_sort_mode", mode.key).apply()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        gridItems(sortedCharacters, key = { it.id }, contentType = { "character_card" }) { character ->
            val progress = (progressSnapshot[character.id] ?: Progress()).normalized(character.stages)
            val stageCount = character.stages.size
            val status = classifyHeroineStatus(character, progress)
            val finished = status == GalleryHeroineStatus.COMPLETED
            val currentStage = progress.completed.coerceAtMost((stageCount - 1).coerceAtLeast(0))
            val currentFraction = if (finished || stageCount <= 0) 0f else
                (progress.taps.toFloat() / character.stages[currentStage].goal.coerceAtLeast(1)).coerceIn(0f, 1f)
            val totalFraction = if (finished) 1f else if (stageCount <= 0) 0f else
                ((progress.completed + currentFraction) / stageCount).coerceIn(0f, 1f)
            val characterAccent = remember(character.color) { Color(character.color) }
            val cardShape = remember { RoundedCornerShape(18.dp) }
            val borderColor = remember(characterAccent) { characterAccent.copy(alpha = 0.46f) }
            val scrimBrush = remember {
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xEC100F19)))
            }
            val badgeBg = remember { Ink.copy(alpha = 0.72f) }
            val coverStage = currentStage
            val previewStage = (progress.completed - 1).coerceAtLeast(0)

            Card(
                onClick = { onPreview(character, previewStage) },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .border(1.dp, borderColor, cardShape),
                shape = cardShape,
                colors = CardDefaults.cardColors(containerColor = Panel),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Artwork(
                        character = character,
                        index = coverStage,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        requestSize = cardRequestSize,
                        useBlurredThumb = !finished
                    )
                    Box(
                        Modifier.fillMaxWidth().height(92.dp).align(Alignment.BottomCenter)
                            .background(scrimBrush)
                    )
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(badgeBg, CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "${progress.completed.coerceAtMost(stageCount)}/$stageCount",
                            color = Paper,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            character.name,
                            color = Paper,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            status.label,
                            color = when (status) {
                                GalleryHeroineStatus.COMPLETED -> characterAccent
                                GalleryHeroineStatus.IN_PROGRESS -> Paper.copy(alpha = 0.85f)
                                GalleryHeroineStatus.NOT_STARTED -> Muted
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { totalFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = characterAccent,
                            trackColor = Ink.copy(alpha = 0.5f),
                            drawStopIndicator = {}
                        )
                    }
                }
            }
        }
    }
}
