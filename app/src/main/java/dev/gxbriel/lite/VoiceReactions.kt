package dev.gxbriel.lite

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

internal enum class VoiceCategory {
    AH,
    OH,
    MMM,
    MOAN,
}

internal data class VoiceClip(
    val resId: Int,
    val durationMs: Int,
)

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

    fun reset() {
        remaining = random.nextInt(35, 56)
    }

    /**
     * 30% AH, 26.25% OH, 18.75% MMM, 25% MOAN (total 10,000 basis points).
     */
    fun category(): VoiceCategory = when (random.nextInt(10_000)) {
        in 0..2999 -> VoiceCategory.AH
        in 3000..5624 -> VoiceCategory.OH
        in 5625..7499 -> VoiceCategory.MMM
        else -> VoiceCategory.MOAN
    }

    /** 55/20/15/10 pitch-variant weights within the Moans category. */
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

    /**
     * Picks a random element from [available], excluding [recent] (up to last 3)
     * whenever at least one non-recent option exists.
     */
    fun <T> chooseAvoidingRecent(available: List<T>, recent: List<T>): T {
        require(available.isNotEmpty())
        val filtered = if (recent.isEmpty()) available else available.filter { it !in recent }
        val candidates = if (filtered.isNotEmpty()) filtered else available
        return candidates[random.nextInt(candidates.size)]
    }
}

internal class VoiceReactions(context: Context) {
    private val ahClips = arrayOf(
        VoiceClip(R.raw.voice_short_ah_1, 846),
        VoiceClip(R.raw.voice_short_ah_6, 856),
        VoiceClip(R.raw.voice_short_ah_11, 841),
        VoiceClip(R.raw.voice_short_ah_12, 2014),
    )

    private val ohClips = arrayOf(
        VoiceClip(R.raw.voice_short_oh_2, 861),
        VoiceClip(R.raw.voice_short_oh_3, 851),
        VoiceClip(R.raw.voice_short_oh_4, 841),
        VoiceClip(R.raw.voice_short_oh_5, 856),
        VoiceClip(R.raw.voice_short_oh_7, 865),
        VoiceClip(R.raw.voice_short_oh_13, 1236),
        VoiceClip(R.raw.voice_short_oh_14, 1240),
    )

    private val mmmClips = arrayOf(
        VoiceClip(R.raw.voice_short_mmm_8, 861),
        VoiceClip(R.raw.voice_short_mmm_9, 861),
        VoiceClip(R.raw.voice_short_mmm_10, 851),
    )

    private val moanGroups = arrayOf(
        intArrayOf(R.raw.voice_original_3, R.raw.voice_original_4, R.raw.voice_original_5, R.raw.voice_original_6, R.raw.voice_original_7, R.raw.voice_original_8, R.raw.voice_original_9, R.raw.voice_original_10, R.raw.voice_original_11, R.raw.voice_original_12, R.raw.voice_original_13, R.raw.voice_original_14, R.raw.voice_original_15, R.raw.voice_original_16, R.raw.voice_original_17),
        intArrayOf(R.raw.voice_up15_3, R.raw.voice_up15_4, R.raw.voice_up15_5, R.raw.voice_up15_6, R.raw.voice_up15_7, R.raw.voice_up15_8, R.raw.voice_up15_9, R.raw.voice_up15_10, R.raw.voice_up15_11, R.raw.voice_up15_12, R.raw.voice_up15_13, R.raw.voice_up15_14, R.raw.voice_up15_15, R.raw.voice_up15_16, R.raw.voice_up15_17),
        intArrayOf(R.raw.voice_down15_3, R.raw.voice_down15_4, R.raw.voice_down15_5, R.raw.voice_down15_6, R.raw.voice_down15_7, R.raw.voice_down15_8, R.raw.voice_down15_9, R.raw.voice_down15_10, R.raw.voice_down15_11, R.raw.voice_down15_12, R.raw.voice_down15_13, R.raw.voice_down15_14, R.raw.voice_down15_15, R.raw.voice_down15_16, R.raw.voice_down15_17),
        intArrayOf(R.raw.voice_up25_3, R.raw.voice_up25_4, R.raw.voice_up25_5, R.raw.voice_up25_6, R.raw.voice_up25_7, R.raw.voice_up25_8, R.raw.voice_up25_9, R.raw.voice_up25_10, R.raw.voice_up25_11, R.raw.voice_up25_12, R.raw.voice_up25_13, R.raw.voice_up25_14, R.raw.voice_up25_15, R.raw.voice_up25_16, R.raw.voice_up25_17),
    )

    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    ).build()

    private val ready = ConcurrentHashMap<Int, Boolean>()
    private val sampleDurationsMs = ConcurrentHashMap<Int, Int>()
    private val ahSamples: IntArray
    private val ohSamples: IntArray
    private val mmmSamples: IntArray
    private val moanSamples: Array<IntArray>
    private val schedule = VoiceSchedule()
    private val commands = AudioCommandQueue()
    private val recentByCategory = EnumMap<VoiceCategory, ArrayDeque<Int>>(VoiceCategory::class.java).apply {
        VoiceCategory.entries.forEach { put(it, ArrayDeque(RECENT_LIMIT)) }
    }

    @Volatile private var generation = 0L
    @Volatile private var volume = DEFAULT_VOLUME
    private var stream = 0
    private var busyUntil = 0L
    private var released = false

    init {
        val appContext = context.applicationContext
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready[id] = true }
        fun loadClips(clips: Array<VoiceClip>): IntArray = IntArray(clips.size) { index ->
            val clip = clips[index]
            val id = pool.load(appContext, clip.resId, 1)
            sampleDurationsMs[id] = clip.durationMs
            id
        }
        ahSamples = loadClips(ahClips)
        ohSamples = loadClips(ohClips)
        mmmSamples = loadClips(mmmClips)
        moanSamples = Array(moanGroups.size) { group ->
            IntArray(moanGroups[group].size) { index ->
                val id = pool.load(appContext, moanGroups[group][index], 1)
                sampleDurationsMs[id] = MAX_MOAN_DURATION_MS
                id
            }
        }
    }

    fun setVolume(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        volume = clamped
        if (released) return
        commands.submit(expire = false) {
            if (stream != 0) pool.setVolume(stream, clamped, clamped)
        }
    }

    fun hit(enabled: Boolean) {
        if (released) return
        val now = SystemClock.elapsedRealtime()
        if (!schedule.hit(now, enabled, now < busyUntil)) return

        val primary = schedule.category()
        var chosen: Pair<VoiceCategory, Int>? = pickSample(primary)
        if (chosen == null) {
            for (fallback in VoiceCategory.entries) {
                if (fallback == primary) continue
                chosen = pickSample(fallback)
                if (chosen != null) break
            }
        }
        val (category, id) = chosen ?: return

        recordRecent(category, id)
        val durationMs = sampleDurationsMs[id] ?: MAX_MOAN_DURATION_MS
        busyUntil = now + durationMs + BUSY_MARGIN_MS
        val token = generation
        val playVolume = volume
        commands.submit {
            if (generation == token) {
                if (stream != 0) pool.stop(stream)
                stream = pool.play(id, playVolume, playVolume, 1, 0, 1f)
            }
        }
    }

    private fun pickSample(category: VoiceCategory): Pair<VoiceCategory, Int>? {
        val available = when (category) {
            VoiceCategory.AH -> ahSamples.filter { ready[it] == true }
            VoiceCategory.OH -> ohSamples.filter { ready[it] == true }
            VoiceCategory.MMM -> mmmSamples.filter { ready[it] == true }
            VoiceCategory.MOAN -> {
                val group = schedule.group()
                val groupAvailable = moanSamples[group].filter { ready[it] == true }
                if (groupAvailable.isNotEmpty()) {
                    groupAvailable
                } else {
                    moanSamples.flatMap { arr -> arr.filter { ready[it] == true } }
                }
            }
        }
        if (available.isEmpty()) return null
        val recent = recentByCategory.getValue(category)
        return category to schedule.chooseAvoidingRecent(available, recent)
    }

    private fun recordRecent(category: VoiceCategory, id: Int) {
        val queue = recentByCategory.getValue(category)
        if (queue.size >= RECENT_LIMIT) queue.removeFirst()
        queue.addLast(id)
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
            sampleDurationsMs.clear()
        }
    }

    private companion object {
        private const val DEFAULT_VOLUME = 0.5f
        private const val RECENT_LIMIT = 3
        private const val MAX_MOAN_DURATION_MS = 760
        private const val BUSY_MARGIN_MS = 200L
    }
}
