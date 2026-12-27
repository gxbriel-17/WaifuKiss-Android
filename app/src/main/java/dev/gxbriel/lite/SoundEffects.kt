package dev.gxbriel.lite

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.random.Random

class SoundEffects(context: Context) {
    private val pool: SoundPool
    private val tapIds: IntArray
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SoundEffects").apply { isDaemon = true }
    }
    @Volatile
    private var released = false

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
        if (released || tapIds.isEmpty()) return
        val id = tapIds[Random.nextInt(tapIds.size)]
        val rate = 0.94f + Random.nextFloat() * 0.12f
        if (!executor.isShutdown) {
            executor.execute {
                if (!released) {
                    pool.play(id, 0.72f, 0.72f, 1, 0, rate)
                }
            }
        }
    }

    fun release() {
        released = true
        if (!executor.isShutdown) {
            executor.execute { pool.release() }
            executor.shutdown()
        }
    }
}
