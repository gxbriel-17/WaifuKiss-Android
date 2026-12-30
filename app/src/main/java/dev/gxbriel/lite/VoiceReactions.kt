package dev.gxbriel.lite

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Counts accepted hits only. A missed opportunity is discarded immediately. */
internal class VoiceSchedule(private val random: Random = Random.Default) {
    private var remaining = random.nextInt(35, 56)
    private var lastStart = Long.MIN_VALUE
    fun hit(now: Long, enabled: Boolean, busy: Boolean): Boolean {
        if (!enabled) return false
        if (--remaining > 0) return false
        remaining = random.nextInt(35, 56)
        if (busy || (lastStart != Long.MIN_VALUE && now - lastStart < 3000)) return false
        lastStart = now
        return true
    }
    fun reset() { remaining = random.nextInt(35, 56) }
    fun group(): Int = when (random.nextInt(100)) {
        in 0..54 -> 0
        in 55..74 -> 1
        in 75..89 -> 2
        else -> 3
    }
    fun choose(size: Int, previous: Int): Int {
        require(size > 0)
        if (size == 1 || previous !in 0 until size) return random.nextInt(size)
        val index = random.nextInt(size - 1)
        return if (index >= previous) index + 1 else index
    }
}

internal class VoiceReactions(context: Context) {
    private val resources = arrayOf(
        intArrayOf(R.raw.voice_original_3, R.raw.voice_original_4, R.raw.voice_original_5, R.raw.voice_original_6, R.raw.voice_original_7, R.raw.voice_original_8, R.raw.voice_original_9, R.raw.voice_original_10, R.raw.voice_original_11, R.raw.voice_original_12, R.raw.voice_original_13, R.raw.voice_original_14, R.raw.voice_original_15, R.raw.voice_original_16, R.raw.voice_original_17),
        intArrayOf(R.raw.voice_up15_3, R.raw.voice_up15_4, R.raw.voice_up15_5, R.raw.voice_up15_6, R.raw.voice_up15_7, R.raw.voice_up15_8, R.raw.voice_up15_9, R.raw.voice_up15_10, R.raw.voice_up15_11, R.raw.voice_up15_12, R.raw.voice_up15_13, R.raw.voice_up15_14, R.raw.voice_up15_15, R.raw.voice_up15_16, R.raw.voice_up15_17),
        intArrayOf(R.raw.voice_down15_3, R.raw.voice_down15_4, R.raw.voice_down15_5, R.raw.voice_down15_6, R.raw.voice_down15_7, R.raw.voice_down15_8, R.raw.voice_down15_9, R.raw.voice_down15_10, R.raw.voice_down15_11, R.raw.voice_down15_12, R.raw.voice_down15_13, R.raw.voice_down15_14, R.raw.voice_down15_15, R.raw.voice_down15_16, R.raw.voice_down15_17),
        intArrayOf(R.raw.voice_up25_3, R.raw.voice_up25_4, R.raw.voice_up25_5, R.raw.voice_up25_6, R.raw.voice_up25_7, R.raw.voice_up25_8, R.raw.voice_up25_9, R.raw.voice_up25_10, R.raw.voice_up25_11, R.raw.voice_up25_12, R.raw.voice_up25_13, R.raw.voice_up25_14, R.raw.voice_up25_15, R.raw.voice_up25_16, R.raw.voice_up25_17)
    )
    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    ).build()
    private val ready = ConcurrentHashMap<Int, Boolean>()
    private val samples: Array<IntArray>
    private val schedule = VoiceSchedule()
    private val commands = AudioCommandQueue()
    @Volatile private var generation = 0L
    private var previous = -1
    private var stream = 0
    private var busyUntil = 0L
    private var released = false
    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready[id] = true }
        samples = Array(resources.size) { group ->
            IntArray(resources[group].size) { index -> pool.load(context.applicationContext, resources[group][index], 1) }
        }
    }
    fun hit(enabled: Boolean, volume: Float = 1f) {
        if (released) return
        val now = SystemClock.elapsedRealtime()
        if (!schedule.hit(now, enabled, now < busyUntil)) return
        val group = schedule.group()
        val available = samples[group].filter { ready[it] == true && it != previous }
        if (available.isEmpty()) return
        val id = available.random()
        previous = id
        busyUntil = now + 1000L
        val token = generation
        commands.submit {
            if (generation == token) {
                if (stream != 0) pool.stop(stream)
                stream = pool.play(id, 0.45f * volume.coerceIn(0f, 1f), 0.45f * volume.coerceIn(0f, 1f), 1, 0, 1f)
            }
        }
    }
    fun stop() {
        if (released) return
        generation++
        busyUntil = 0
        schedule.reset()
        commands.submit(expire = false) {
            if (stream != 0) pool.stop(stream)
            stream = 0
        }
    }
    fun release() {
        if (released) return
        generation++
        released = true
        commands.close {
            if (stream != 0) pool.stop(stream)
            stream = 0
            pool.setOnLoadCompleteListener(null)
            pool.release()
            ready.clear()
        }
    }
}
