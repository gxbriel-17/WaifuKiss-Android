package dev.gxbriel.lite

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlin.random.Random

class SoundEffects(context: Context) {
    private val pool: SoundPool
    private val tapIds: IntArray
    private val commands = AudioCommandQueue()
    private val voices = VoiceReactions(context)

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()
        val rawIds = intArrayOf(
            R.raw.tap_01, R.raw.tap_02, R.raw.tap_03, R.raw.tap_04,
            R.raw.tap_05, R.raw.tap_06, R.raw.tap_07, R.raw.tap_08,
            R.raw.tap_09, R.raw.tap_10, R.raw.tap_11, R.raw.tap_12
        )
        tapIds = IntArray(rawIds.size) { i -> pool.load(context, rawIds[i], 1) }
    }

    fun playTap() {
        if (tapIds.isEmpty()) return
        val id = tapIds[Random.nextInt(tapIds.size)]
        val rate = 0.94f + Random.nextFloat() * 0.12f
        commands.submit { pool.play(id, 0.72f, 0.72f, 1, 0, rate) }
    }

    fun playVoice(enabled: Boolean) = voices.hit(enabled)
    fun setVoiceVolume(volume: Float) = voices.setVolume(volume)
    fun stopVoice() = voices.stop()

    fun release() {
        voices.release()
        commands.close { pool.release() }
    }
}
