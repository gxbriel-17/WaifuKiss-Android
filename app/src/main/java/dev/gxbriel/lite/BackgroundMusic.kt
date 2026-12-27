package dev.gxbriel.lite

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Streams the edition's background tracks and yields cleanly to other audio apps. */
class BackgroundMusic(
    context: Context,
    enabledInitially: Boolean,
    volumeInitially: Float
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setOnAudioFocusChangeListener(::onAudioFocusChanged)
        .build()

    private val tracks = appContext.assets.list("music")
        ?.filter { it.endsWith(".mp3", ignoreCase = true) }
        ?.sorted()
        ?.map { "music/$it" }
        .orEmpty()
    private val fadeHandler = Handler(Looper.getMainLooper())
    private var trackIndex = 0
    private var player: MediaPlayer? = null
    private var prepared = false
    private var enabled = enabledInitially
    private var volume = volumeInitially.coerceIn(0f, 1f)
    private var wantsPlayback = false
    private var hasAudioFocus = false
    private var ducked = false
    private var fadeFraction = 1f
    private var fadeTask: Runnable? = null
    private var consecutiveErrors = 0

    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (value) resume() else pause()
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        applyVolume()
    }

    fun resume() {
        if (!enabled || tracks.isEmpty()) return
        wantsPlayback = true
        if (!hasAudioFocus) {
            hasAudioFocus = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        startWhenReady()
    }

    fun pause() {
        wantsPlayback = false
        pausePlayerForFade()
        if (hasAudioFocus) {
            audioManager.abandonAudioFocusRequest(focusRequest)
            hasAudioFocus = false
        }
    }

    fun release() {
        pause()
        releasePlayer()
    }

    private fun onAudioFocusChanged(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                ducked = false
                applyVolume()
                startWhenReady()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                ducked = true
                applyVolume()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                pausePlayerForFade()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                wantsPlayback = false
                pausePlayerForFade()
            }
        }
    }

    private fun startWhenReady() {
        if (!enabled || !wantsPlayback || !hasAudioFocus || tracks.isEmpty()) return
        val current = player
        if (current == null) {
            loadTrack()
        } else if (prepared && !runCatching { current.isPlaying }.getOrDefault(false)) {
            startWithFade(current)
        }
    }

    private fun startWithFade(target: MediaPlayer) {
        cancelFade()
        fadeFraction = 0f
        applyVolume()
        runCatching { target.start() }.onFailure { return }
        val startedAt = SystemClock.uptimeMillis()
        val task = object : Runnable {
            override fun run() {
                if (player !== target || !prepared || !wantsPlayback || !hasAudioFocus) {
                    fadeTask = null
                    return
                }
                fadeFraction = ((SystemClock.uptimeMillis() - startedAt) / FADE_IN_MILLIS)
                    .coerceIn(0f, 1f)
                applyVolume()
                if (fadeFraction < 1f) {
                    fadeHandler.postDelayed(this, FADE_FRAME_MILLIS)
                } else {
                    fadeTask = null
                }
            }
        }
        fadeTask = task
        fadeHandler.post(task)
    }

    private fun pausePlayerForFade() {
        cancelFade()
        fadeFraction = 0f
        if (prepared) {
            applyVolume()
            runCatching { player?.pause() }
        }
    }

    private fun cancelFade() {
        fadeTask?.let(fadeHandler::removeCallbacks)
        fadeTask = null
    }

    private fun loadTrack() {
        releasePlayer()
        val newPlayer = MediaPlayer()
        player = newPlayer
        newPlayer.setAudioAttributes(audioAttributes)
        newPlayer.setOnPreparedListener { ready ->
            if (player !== ready) return@setOnPreparedListener
            prepared = true
            consecutiveErrors = 0
            applyVolume()
            startWhenReady()
        }
        newPlayer.setOnCompletionListener { completed ->
            if (player !== completed) return@setOnCompletionListener
            completed.release()
            player = null
            prepared = false
            trackIndex = (trackIndex + 1) % tracks.size
            startWhenReady()
        }
        newPlayer.setOnErrorListener { failed, _, _ ->
            if (player === failed) {
                consecutiveErrors += 1
                failed.release()
                player = null
                prepared = false
                if (consecutiveErrors >= tracks.size) {
                    wantsPlayback = false
                } else {
                    trackIndex = (trackIndex + 1) % tracks.size
                    startWhenReady()
                }
            }
            true
        }

        try {
            appContext.assets.openFd(tracks[trackIndex]).use { descriptor ->
                newPlayer.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
            }
            newPlayer.prepareAsync()
        } catch (_: Exception) {
            newPlayer.release()
            player = null
            prepared = false
            consecutiveErrors += 1
            if (consecutiveErrors >= tracks.size) {
                wantsPlayback = false
            } else {
                trackIndex = (trackIndex + 1) % tracks.size
                startWhenReady()
            }
        }
    }

    private fun applyVolume() {
        if (!prepared) return
        val output = volume * fadeFraction * if (ducked) 0.25f else 1f
        runCatching { player?.setVolume(output, output) }
    }

    private fun releasePlayer() {
        cancelFade()
        player?.let { current ->
            runCatching { current.reset() }
            current.release()
        }
        player = null
        prepared = false
    }

    private companion object {
        const val FADE_IN_MILLIS = 900f
        const val FADE_FRAME_MILLIS = 32L
    }
}
