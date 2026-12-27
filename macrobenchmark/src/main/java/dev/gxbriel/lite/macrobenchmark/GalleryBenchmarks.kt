package dev.gxbriel.lite.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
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
internal const val GALLERY_BUTTON = "Галерея тян"
private const val GAME_TAP_HINT = "Касайся изображения, чтобы продолжить"

internal val targetAppId: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: "dev.gxbriel.hentaiclickerdesu"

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
        metrics = listOf(FrameTimingMetric()),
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
class RapidGameTapBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun twelveTapsPerSecond() = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            val playButton = sequenceOf("Играть", "Продолжить")
                .mapNotNull { label -> device.wait(Until.findObject(By.text(label)), STARTUP_TIMEOUT_MS) }
                .firstOrNull()
            checkNotNull(playButton) { "Game entry button did not appear" }.click()
            check(device.wait(Until.hasObject(By.text(GAME_TAP_HINT)), STARTUP_TIMEOUT_MS)) {
                "Game artwork did not appear"
            }
        }
    ) {
        val x = device.displayWidth / 2
        val y = (device.displayHeight * 0.42f).toInt()
        repeat(20) {
            check(device.click(x, y)) { "Tap $it was not delivered" }
            Thread.sleep(80L)
        }
    }
}
