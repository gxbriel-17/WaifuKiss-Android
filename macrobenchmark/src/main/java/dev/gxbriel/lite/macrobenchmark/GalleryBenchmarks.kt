@file:OptIn(androidx.benchmark.macro.ExperimentalMetricApi::class)

package dev.gxbriel.lite.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

internal const val STARTUP_TIMEOUT_MS = 10_000L
internal const val GALLERY_BUTTON = "Коллекция"
private const val GAME_TAP_HINT = "Касайся изображения, чтобы продолжить"

internal val targetAppId: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: "com.gxbriel.waifukiss.benchmark"

private fun traceSectionMetrics(vararg sectionNames: String) = sectionNames.flatMap { name ->
    listOf(
        TraceSectionMetric(name, TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(name, TraceSectionMetric.Mode.Count)
    )
}

@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.DEFAULT
    ) {
        pressHome()
        startActivityAndWait()
    }
}

@RunWith(AndroidJUnit4::class)
class GalleryScrollBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun flingGalleryWithoutAot() = measureGallery(CompilationMode.None())

    @Test
    fun flingGalleryWithBaselineProfile() = measureGallery(CompilationMode.Partial())

    private fun measureGallery(compilationMode: CompilationMode) = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(FrameTimingMetric()) + traceSectionMetrics("Gallery.draw", "Artwork.draw"),
        iterations = 7,
        startupMode = StartupMode.WARM,
        compilationMode = compilationMode,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.text(GALLERY_BUTTON)), STARTUP_TIMEOUT_MS)
            device.findObject(By.text(GALLERY_BUTTON)).click()
            check(device.wait(Until.hasObject(By.scrollable(true)), STARTUP_TIMEOUT_MS)) {
                "Gallery scroll container did not appear"
            }
        }
    ) {
        val gallery = device.findObject(By.scrollable(true))
        gallery.setGestureMargin(device.displayWidth / 5)
        gallery.fling(Direction.DOWN)
        gallery.fling(Direction.UP)
    }
}

@RunWith(AndroidJUnit4::class)
class TapAcceptanceBenchmark {
    @get:Rule val benchmarkRule = MacrobenchmarkRule()

    @Test fun calm() = measure(4, 5_000)
    @Test fun sustained() = measure(6, 5_000)
    @Test fun fastSustained() = measure(8, 5_000)
    @Test fun intensive() = measure(10, 5_000)
    @Test fun stressDiagnostic() = measure(12, 1_000, 1)
    @Test fun peakDiagnostic() = measure(15, 1_000, 1)

    private fun measure(tps: Int, durationMs: Int, repeats: Int = 3) = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(FrameTimingMetric()) + traceSectionMetrics(
            "WaifuTapAccepted",
            "WaifuTapChanged",
            "ComboEngine.registerTap",
            "BoostManager.processTap",
            "GameStore.progressUpdate",
            "GameStore.progressCommit",
            "SavePipeline.enqueue",
            "SavePipeline.writeSnapshot",
            "SavePipeline.diskWrite",
            "FogReveal.draw",
            "FogReveal.update",
            "Artwork.draw",
            "Particles.draw",
            "LiquidCombo.animation",
            "LiquidCombo.waveDraw"
        ),
        iterations = repeats,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            check(targetAppId.endsWith(".benchmark"))
            // Reset only the isolated test app, then seed the same real 400 HP stage.
            device.executeShellCommand("pm clear $targetAppId")
            device.executeShellCommand(
                "am start -W -n $targetAppId/dev.gxbriel.lite.BenchmarkSeedActivity"
            )
            pressHome()
            startActivityAndWait()
            val play = By.text(java.util.regex.Pattern.compile("Играть|Продолжить"))
            checkNotNull(device.wait(Until.findObject(play), STARTUP_TIMEOUT_MS)).click()
            check(device.wait(Until.hasObject(By.text(GAME_TAP_HINT)), STARTUP_TIMEOUT_MS))
        }
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val x = device.displayWidth / 2f
        val y = device.displayHeight * 0.42f
        val count = tps * durationMs / 1000
        val start = android.os.SystemClock.uptimeMillis()
        var first = 0L
        var last = 0L
        repeat(count) { index ->
            val due = start + index * 1000L / tps
            val wait = due - android.os.SystemClock.uptimeMillis()
            if (wait > 0) android.os.SystemClock.sleep(wait)
            val now = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
            val up = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_UP, x, y, 0)
            try {
                if (index == 0) first = now
                last = now
                check(automation.injectInputEvent(down, false))
                check(automation.injectInputEvent(up, index == count - 1))
            } finally {
                down.recycle()
                up.recycle()
            }
        }
        val rate = (count - 1) * 1000.0 / (last - first).coerceAtLeast(1)
        instrumentation.sendStatus(0, android.os.Bundle().apply {
            putString("tapDriver", "target=$tps sent=$count actualTps=$rate durationMs=$durationMs")
        })
        // Game acceptance and changes are counted from the app trace sections.
    }
}
