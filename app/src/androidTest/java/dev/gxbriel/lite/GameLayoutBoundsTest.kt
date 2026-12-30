package dev.gxbriel.lite

import dev.gxbriel.lite.screens.GameScreen

import dev.gxbriel.lite.components.GameHeader
import dev.gxbriel.lite.components.GameHeaderSlot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameLayoutBoundsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tags = listOf(
        "game_header",
        "artwork_slot",
        "stage_action_slot",
        "boost_panel_slot",
        "banner_slot"
    )

    @Test
    fun fiveSlotBoundsRemainEqualAcrossActiveStageCompletedAndHeroineCompleted() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val multiStageCharacter = Character(
            id = "test_heroine",
            name = "Test Heroine",
            subtitle = "Test heroine",
            color = 0xFFFF69A9,
            stages = listOf(
                Stage(title = "Stage 1", art = "webp/missing_1.webp", goal = 100),
                Stage(title = "Stage 2", art = "webp/missing_2.webp", goal = 200)
            )
        )
        val catalog = Catalog(
            title = "Test",
            subtitle = "Test subtitle",
            accent = 0xFFFF69A9,
            allowPlaceholders = true,
            characters = listOf(multiStageCharacter)
        )
        val store = GameStore(context, catalog)
        val sfx = SoundEffects(context)
        var progressState by mutableStateOf(Progress(completed = 0, taps = 0, awaitingNext = false))

        composeRule.setContent {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp)
            ) {
                GameHeaderSlot(modifier = Modifier.fillMaxWidth()) {
                    GameHeader(
                        character = multiStageCharacter,
                        store = store,
                        accent = Color(multiStageCharacter.color),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 56.dp)
                    )
                }
                GameScreen(
                    character = multiStageCharacter,
                    p = progressState,
                    accent = Color(multiStageCharacter.color),
                    store = store,
                    sfx = sfx,
                    onNext = {},
                    onBoostClick = {},
                    onTicketClick = {}
                )
            }
        }

        val activeBounds = captureSlotBounds()

        composeRule.runOnUiThread {
            progressState = Progress(completed = 0, taps = 50, awaitingNext = false)
        }
        composeRule.waitForIdle()
        val halfProgressBounds = captureSlotBounds()

        composeRule.runOnUiThread {
            progressState = Progress(completed = 0, taps = 99, awaitingNext = false)
        }
        composeRule.waitForIdle()
        val nearCompleteBounds = captureSlotBounds()

        composeRule.runOnUiThread {
            progressState = Progress(completed = 0, taps = 100, awaitingNext = true)
        }
        waitForText("\u041f\u0435\u0440\u0435\u0439\u0442\u0438 \u043d\u0430 \u0441\u043b\u0435\u0434\u0443\u044e\u0449\u0438\u0439 \u0443\u0440\u043e\u0432\u0435\u043d\u044c \u0431\u043b\u0438\u0437\u043e\u0441\u0442\u0438")
        val stageCompletedBounds = captureSlotBounds()
        composeRule.onNodeWithText("\u041f\u0435\u0440\u0435\u0439\u0442\u0438 \u043d\u0430 \u0441\u043b\u0435\u0434\u0443\u044e\u0449\u0438\u0439 \u0443\u0440\u043e\u0432\u0435\u043d\u044c \u0431\u043b\u0438\u0437\u043e\u0441\u0442\u0438").assertIsDisplayed()

        composeRule.runOnUiThread {
            progressState = Progress(completed = multiStageCharacter.stages.lastIndex, taps = 200, awaitingNext = true)
        }
        waitForText("\u0417\u0430\u0432\u0435\u0440\u0448\u0438\u0442\u044c \u0438\u0441\u0442\u043e\u0440\u0438\u044e")
        val heroineCompletedBounds = captureSlotBounds()
        composeRule.onNodeWithText("\u0417\u0430\u0432\u0435\u0440\u0448\u0438\u0442\u044c \u0438\u0441\u0442\u043e\u0440\u0438\u044e").assertIsDisplayed()

        composeRule.runOnUiThread {
            progressState = Progress(completed = multiStageCharacter.stages.size, taps = 0, awaitingNext = false)
        }
        waitForText("\u041f\u0435\u0440\u0435\u0439\u0442\u0438 \u043a \u0441\u043b\u0435\u0434\u0443\u044e\u0449\u0435\u0439 \u0433\u0435\u0440\u043e\u0438\u043d\u0435")
        val postStoryBounds = captureSlotBounds()
        composeRule.onNodeWithText("\u041f\u0435\u0440\u0435\u0439\u0442\u0438 \u043a \u0441\u043b\u0435\u0434\u0443\u044e\u0449\u0435\u0439 \u0433\u0435\u0440\u043e\u0438\u043d\u0435").assertIsDisplayed()
        composeRule.onNodeWithText("\u0421\u0432\u043e\u0431\u043e\u0434\u043d\u044b\u0439 \u043f\u0440\u043e\u0441\u043c\u043e\u0442\u0440").assertIsDisplayed()
        composeRule.onNodeWithText("\u041b\u0438\u0441\u0442\u0430\u0439 \u043e\u0442\u043a\u0440\u044b\u0442\u044b\u0435 \u0430\u0440\u0442\u044b. \u0423\u0441\u0438\u043b\u0435\u043d\u0438\u044f \u043d\u0430 \u043f\u0430\u0443\u0437\u0435.").assertIsDisplayed()

        composeRule.runOnUiThread {
            progressState = Progress(completed = 0, taps = 0, awaitingNext = false)
        }
        composeRule.waitForIdle()
        val nextStoryBounds = captureSlotBounds()

        for (tag in tags) {
            assertBoundsClose(tag, "50%", activeBounds.getValue(tag), halfProgressBounds.getValue(tag))
            assertBoundsClose(tag, "99%", activeBounds.getValue(tag), nearCompleteBounds.getValue(tag))
            assertBoundsClose(tag, "STAGE_COMPLETED", activeBounds.getValue(tag), stageCompletedBounds.getValue(tag))
            assertBoundsClose(tag, "HEROINE_COMPLETED", activeBounds.getValue(tag), heroineCompletedBounds.getValue(tag))
            assertBoundsClose(tag, "POST_STORY_NEXT", activeBounds.getValue(tag), postStoryBounds.getValue(tag))
            assertBoundsClose(tag, "NEXT_STORY_ACTIVE", activeBounds.getValue(tag), nextStoryBounds.getValue(tag))
        }
    }

    @Test
    fun singleArtHeroineCompletedOmitsMultiArtSwipeHint() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val singleStageCharacter = Character(
            id = "single_heroine",
            name = "Single Art",
            subtitle = "Single heroine",
            color = 0xFFFF69A9,
            stages = listOf(Stage(title = "Stage 1", art = "webp/missing_1.webp", goal = 50))
        )
        val catalog = Catalog(
            title = "Test",
            subtitle = "Test subtitle",
            accent = 0xFFFF69A9,
            allowPlaceholders = true,
            characters = listOf(singleStageCharacter)
        )
        val store = GameStore(context, catalog)
        val sfx = SoundEffects(context)

        composeRule.setContent {
            GameScreen(
                character = singleStageCharacter,
                p = Progress(completed = 1, taps = 0, awaitingNext = false),
                accent = Color(singleStageCharacter.color),
                store = store,
                sfx = sfx,
                onNext = {},
                onBoostClick = {},
                onTicketClick = {}
            )
        }

        composeRule.onNodeWithText("Свободный просмотр").assertIsDisplayed()
        composeRule.onAllNodesWithText("Листай открытые арты. Усиления на паузе.").assertCountEquals(0)
    }

    private fun captureSlotBounds(): Map<String, DpRect> =
        tags.associateWith { tag ->
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        }

    private fun waitForText(text: String) {
        composeRule.waitUntil(2_500) {
            try {
                composeRule.onAllNodesWithText(text).assertCountEquals(1)
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }

    private fun assertBoundsClose(tag: String, stateName: String, expected: DpRect, actual: DpRect) {
        val tolerance = 1f
        assertTrue("$tag left changed in $stateName: $expected vs $actual", abs(expected.left.value - actual.left.value) <= tolerance)
        assertTrue("$tag top changed in $stateName: $expected vs $actual", abs(expected.top.value - actual.top.value) <= tolerance)
        assertTrue("$tag right changed in $stateName: $expected vs $actual", abs(expected.right.value - actual.right.value) <= tolerance)
        assertTrue("$tag bottom changed in $stateName: $expected vs $actual", abs(expected.bottom.value - actual.bottom.value) <= tolerance)
    }
}
