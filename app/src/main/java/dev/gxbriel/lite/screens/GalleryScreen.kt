package dev.gxbriel.lite.screens

import dev.gxbriel.lite.Artwork
import dev.gxbriel.lite.Catalog
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.GalleryHeroineStatus
import dev.gxbriel.lite.GallerySortMode
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Progress
import dev.gxbriel.lite.classifyHeroineStatus
import dev.gxbriel.lite.computeGalleryStats
import dev.gxbriel.lite.galleryColumnCount
import dev.gxbriel.lite.sortGalleryCharacters
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(FlowPreview::class)
@Composable
internal fun Gallery(catalog: Catalog, store: GameStore, accent: Color,
                    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
                    onPreview: (Character, Int) -> Unit) {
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

    LaunchedEffect(sortedCharacters, progressSnapshot, gridState, columnCount, cardRequestSize) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .debounce(140)
            .collectLatest { lastVisibleIndex ->
                if (sortedCharacters.isEmpty()) return@collectLatest
                val startIndex = ((lastVisibleIndex ?: 0)).coerceIn(0, sortedCharacters.lastIndex)
                val endIndex = (startIndex + columnCount - 1).coerceAtMost(sortedCharacters.lastIndex)
                val requests = (startIndex..endIndex).mapNotNull { idx ->
                    val ch = sortedCharacters[idx]
                    val progress = (progressSnapshot[ch.id] ?: Progress()).normalized(ch.stages)
                    val stageIndex = progress.completed.coerceAtMost(ch.stages.lastIndex)
                    val art = ch.stages.getOrNull(stageIndex)?.art ?: return@mapNotNull null
                    context.imageLoader.enqueue(
                        ImageRequest.Builder(context)
                            .data("file:///android_asset/$art")
                            .size(cardRequestSize.width, cardRequestSize.height)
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
        modifier = Modifier.fillMaxSize()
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
                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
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
                                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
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
            val characterAccent = Color(character.color)
            val coverStage = currentStage
            val previewStage = (progress.completed - 1).coerceAtLeast(0)

            Card(
                onClick = { onPreview(character, previewStage) },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .border(1.dp, characterAccent.copy(alpha = 0.46f), RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Panel),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Artwork(
                        character,
                        coverStage,
                        Modifier.fillMaxSize().then(
                            if (finished) Modifier else Modifier.blur(18.dp)
                        ),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        requestSize = cardRequestSize
                    )
                    Box(
                        Modifier.fillMaxWidth().height(92.dp).align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xEC100F19))
                            ))
                    )
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(Ink.copy(alpha = 0.72f), CircleShape)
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

@Composable
private fun GalleryLockIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(25.dp)) {
        val strokeWidth = 2.dp.toPx()
        val lockWidth = size.width * 0.66f
        val lockLeft = (size.width - lockWidth) / 2f
        drawArc(
            color = Paper.copy(alpha = 0.9f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(size.width * 0.29f, size.height * 0.12f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.42f, size.height * 0.48f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
        drawRoundRect(
            color = Paper.copy(alpha = 0.95f),
            topLeft = Offset(lockLeft, size.height * 0.42f),
            size = androidx.compose.ui.geometry.Size(lockWidth, size.height * 0.48f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.08f)
        )
        drawCircle(
            color = Ink, radius = size.width * 0.055f,
            center = Offset(size.width * 0.5f, size.height * 0.59f)
        )
        drawLine(
            color = Ink, start = Offset(size.width * 0.5f, size.height * 0.62f),
            end = Offset(size.width * 0.5f, size.height * 0.77f),
            strokeWidth = strokeWidth * 0.65f
        )
    }
}


@Composable
internal fun GalleryPreview(character: Character, progress: Progress, initialIndex: Int, accent: Color) {
    val unlocked = remember(character.id, progress.completed) {
        character.stages.indices.filter { it < progress.completed }
    }
    if (unlocked.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GalleryLockIcon(modifier = Modifier.size(36.dp))
                    Text(
                        "Этот этап ещё не открыт",
                        style = MaterialTheme.typography.titleMedium,
                        color = Paper,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "Откройте хотя бы один этап героини в игре, чтобы просматривать арты.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }
    val n = unlocked.size
    val isCarousel = n > 1
    val initialIdx = unlocked.indexOf(initialIndex).coerceAtLeast(0)
    val startPage = if (isCarousel) (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % n) + initialIdx else 0
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = startPage,
        pageCount = { if (isCarousel) Int.MAX_VALUE else 1 }
    )
    val currentPos = pagerState.currentPage % n
    val currentStageIdx = unlocked[currentPos]
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(character.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(character.stages[currentStageIdx].title, color = accent, fontSize = 14.sp)
            }
            Text(
                "${currentPos + 1} / $n",
                color = Muted,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            pageSpacing = 12.dp
        ) { page ->
            val stageIdx = unlocked[page % n]
            var targetScale by remember(stageIdx) { mutableFloatStateOf(1f) }
            var targetOffset by remember(stageIdx) { mutableStateOf(Offset.Zero) }
            var imageSize by remember(stageIdx) { mutableStateOf(IntSize.Zero) }
            val smoothScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_scale"
            )
            val smoothOffset by androidx.compose.animation.core.animateOffsetAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_offset"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(Corners)
                    .pointerInput(stageIdx) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (targetScale > 1.05f) {
                                    targetScale = 1f
                                    targetOffset = Offset.Zero
                                } else {
                                    targetScale = 2.2f
                                }
                            }
                        )
                    }
                    .pointerInput(stageIdx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || targetScale > 1.02f) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f || targetScale > 1.02f) {
                                        val nextScale = (targetScale * zoom).coerceIn(1f, 3f)
                                        targetScale = nextScale
                                        if (nextScale <= 1.02f) {
                                            targetOffset = Offset.Zero
                                        } else {
                                            val imageRatio = if (imageSize.width > 0 && imageSize.height > 0) {
                                                imageSize.width.toFloat() / imageSize.height
                                            } else size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val boundsRatio = size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val fittedWidth = if (imageRatio > boundsRatio) {
                                                size.width.toFloat()
                                            } else size.height * imageRatio
                                            val fittedHeight = if (imageRatio > boundsRatio) {
                                                size.width / imageRatio
                                            } else size.height.toFloat()
                                            val maxX = ((fittedWidth * nextScale - size.width) * 0.5f).coerceAtLeast(0f)
                                            val maxY = ((fittedHeight * nextScale - size.height) * 0.5f).coerceAtLeast(0f)
                                            targetOffset = Offset(
                                                (targetOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                (targetOffset.y + pan.y).coerceIn(-maxY, maxY)
                                            )
                                        }
                                        if (pressedCount >= 2 || pan != Offset.Zero) {
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val stage = character.stages[stageIdx]
                if (stage.art != null) {
                    AsyncImage(
                        model = "file:///android_asset/" + stage.art,
                        contentDescription = character.name + " · " + stage.title,
                        contentScale = ContentScale.Fit,
                        onSuccess = { result ->
                            imageSize = IntSize(
                                result.result.drawable.intrinsicWidth.coerceAtLeast(1),
                                result.result.drawable.intrinsicHeight.coerceAtLeast(1)
                            )
                        },
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                } else {
                    Artwork(
                        character = character,
                        index = stageIdx,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

