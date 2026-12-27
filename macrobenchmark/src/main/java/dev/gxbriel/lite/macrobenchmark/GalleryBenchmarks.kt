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
internal const val GALLERY_BUTTON = "Коллекция"
private const val GAME_TAP_HINT = "Касайся изображения, чтобы продолжить"

internal val targetAppId: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: "com.gxbriel.waifukiss.benchmark"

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
class ArtworkBlurBenchmark {
    @get:Rule val benchmarkRule = MacrobenchmarkRule()

    // A focused frame-timing check. Input injection alone does not verify game acceptance.
    @Test fun blurDuringTapping() = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(FrameTimingMetric()),
        iterations = 1,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            check(targetAppId.endsWith(".benchmark"))
            device.executeShellCommand("am force-stop $targetAppId")
            pressHome()
            startActivityAndWait()
            val play = By.text(java.util.regex.Pattern.compile("Играть|Продолжить"))
            checkNotNull(device.wait(Until.findObject(play), STARTUP_TIMEOUT_MS)).click()
            check(device.wait(Until.hasObject(By.text(GAME_TAP_HINT)), STARTUP_TIMEOUT_MS))
        }
    ) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val x = device.displayWidth / 2f
        val y = device.displayHeight * 0.42f
        val start = android.os.SystemClock.uptimeMillis()
        repeat(80) { index ->
            val wait = start + index * 125L - android.os.SystemClock.uptimeMillis()
            if (wait > 0) android.os.SystemClock.sleep(wait)
            val now = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
            val up = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_UP, x, y, 0)
            try {
                check(automation.injectInputEvent(down, false))
                check(automation.injectInputEvent(up, false))
            } finally {
                down.recycle()
                up.recycle()
            }
        }
    }
}
