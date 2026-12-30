package dev.gxbriel.lite.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun GameHeaderSlot(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .testTag("game_header"),
        content = content
    )
}

@Composable
internal fun GameHeader(character: Character, store: GameStore, accent: Color, modifier: Modifier) {
    var completed by remember(character.id) { mutableIntStateOf(0) }
    LaunchedEffect(character.id, store) {
        snapshotFlow { store.progress.getValue(character.id).completed }
            .distinctUntilChanged()
            .collectLatest { completed = it }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            character.name,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        StageProgressDots(stageCount = character.stages.size, completed = completed, accent = accent)
    }
}

@Composable
private fun StageProgressDots(stageCount: Int, completed: Int, accent: Color) {
    val listState = rememberLazyListState()
    LaunchedEffect(completed, stageCount) {
        if (stageCount > 16) {
            listState.animateScrollToItem(completed.coerceIn(0, stageCount - 1))
        }
    }
    val current = completed.coerceAtMost(stageCount - 1)
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(stageCount, key = { it }, contentType = { "stage_chip" }) { index ->
            val target = when {
                index < completed -> accent
                index == current && completed < stageCount -> Paper
                else -> Panel
            }
            val color by animateColorAsState(target, label = "stage_dot")
            Box(
                Modifier
                    .size(if (index == current && completed < stageCount) 8.dp else 6.dp)
                    .background(color, CircleShape)
            )
        }
    }
}
