package dev.gxbriel.lite.macrobenchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startupProfile() = baselineProfileRule.collect(
        packageName = targetAppId,
        includeInStartupProfile = true
    ) {
        startActivityAndWait()
    }

    @Test
    fun startupAndGalleryScrollProfile() = baselineProfileRule.collect(
        packageName = targetAppId,
        includeInStartupProfile = false
    ) {
        startActivityAndWait()
        device.wait(Until.hasObject(By.text(GALLERY_BUTTON)), STARTUP_TIMEOUT_MS)
        device.findObject(By.text(GALLERY_BUTTON)).click()
        check(device.wait(Until.hasObject(By.scrollable(true)), STARTUP_TIMEOUT_MS)) {
            "Gallery scroll container did not appear"
        }
        val gallery = device.findObject(By.scrollable(true))
        gallery.setGestureMargin(device.displayWidth / 5)
        gallery.fling(Direction.DOWN)
        gallery.fling(Direction.UP)
    }
    @Test
    fun gameAndTapsProfile() = baselineProfileRule.collect(
        packageName = targetAppId,
        includeInStartupProfile = false
    ) {
        startActivityAndWait()
        val play = sequenceOf("Играть", "Продолжить")
            .mapNotNull { device.wait(Until.findObject(By.text(it)), STARTUP_TIMEOUT_MS) }.firstOrNull()
        checkNotNull(play).click()
        check(device.wait(Until.hasObject(By.text("Касайся изображения, чтобы продолжить")), STARTUP_TIMEOUT_MS))
        repeat(20) {
            check(device.click(device.displayWidth / 2, (device.displayHeight * 0.42f).toInt()))
            Thread.sleep(80)
        }
    }
}
