package dev.gxbriel.lite

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticEngine(context: Context) {
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    fun tap(comboMultiplier: Float = 1f) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val amp = (55 + ((comboMultiplier - 1f) / 0.3f).coerceIn(0f, 1f) * 55f).toInt().coerceIn(1, 255)
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(11L, amp))
        }
    }

    fun stageComplete() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 16, 40, 26), intArrayOf(0, 90, 0, 140), -1))
        }
    }

    fun sliderTick() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(8L, 45))
        }
    }
}
