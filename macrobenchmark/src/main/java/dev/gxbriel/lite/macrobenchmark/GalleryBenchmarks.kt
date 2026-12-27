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
class RapidGameTapBenchmark {
    private val configurator = androidx.test.uiautomator.Configurator.getInstance()
    private val originalIdleTimeout = configurator.waitForIdleTimeout

    @org.junit.After fun restoreIdleTimeout() {
        configurator.setWaitForIdleTimeout(originalIdleTimeout)
    }

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test fun normalTapping() = measureTaps(10)
    @Test fun fastTapping() = measureTaps(12)
    @Test fun stressTapping() = measureTaps(15)

    private fun measureTaps(tps: Int) = benchmarkRule.measureRepeated(
        packageName = targetAppId,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            configurator.setWaitForIdleTimeout(0)
            // Only the isolated benchmark application is reset.
            check(targetAppId.endsWith(".benchmark"))
            device.executeShellCommand("pm clear $targetAppId")
            pressHome()
            startActivityAndWait()
            val play = sequenceOf("Играть", "Продолжить")
                .mapNotNull { device.wait(Until.findObject(By.text(it)), STARTUP_TIMEOUT_MS) }.firstOrNull()
            checkNotNull(play).click()
            check(device.wait(Until.hasObject(By.text(GAME_TAP_HINT)), STARTUP_TIMEOUT_MS))
        }
    ) {
        val x = device.displayWidth / 2f
        val y = device.displayHeight * 0.42f
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val progressPattern = java.util.regex.Pattern.compile("[0-9]+ / [0-9]+")
        fun progressText(): String? = device.findObjects(By.text(progressPattern)).firstOrNull()?.text
        var sent = 0
        var observedChanges = 0
        var previous = progressText()
        var nextTap = android.os.SystemClock.uptimeMillis()
        val end = nextTap + 30_000L
        while (android.os.SystemClock.uptimeMillis() < end) {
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
            sent++
            if (sent % (tps * 5) == 0) {
                val current = progressText()
                if (current != null && current != previous) observedChanges++
                previous = current
                // Advance through the real story controls when a stage finishes.
                device.findObject(By.text("Завершить историю"))?.click()
                device.findObject(By.text("Следующий этап"))?.click()
                device.findObject(By.text("Перейти к следующей героине"))?.let {
                    it.click()
                    device.wait(Until.findObject(By.text("Продолжить")), 1500)?.click()
                    device.wait(Until.findObject(By.text("Начать историю")), 1500)?.click()
                }
            }
            nextTap += 1000L / tps
            android.os.SystemClock.sleep((nextTap - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0))
        }
        check(sent >= tps * 30 * 0.95) { "Only $sent input events at $tps TPS" }
        check(observedChanges >= 2) { "Game progress changed only $observedChanges times" }
    }
}
