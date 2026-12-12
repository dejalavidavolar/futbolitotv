package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import com.example.data.LocalMediaStorage
import com.example.model.GoalAudioClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.ceil
import kotlin.random.Random

/**
 * MediaPlayer controller for goal sound effects that plays at the app's exact configured
 * [volume] (0.0..1.0) completely independently of the device's current media volume (temporarily
 * overriding STREAM_MUSIC during playback and restoring the user's original device volume right
 * when playback finishes or stops).
 */
class GoalAudioPlayer(private val context: Context) {

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var mediaPlayer: MediaPlayer? = null
    private var lastRandomClipId: String? = null
    private var savedSystemMediaVolume: Int? = null
    private var currentVolume: Float = 0.85f

    private val _playingClipId = MutableStateFlow<String?>(null)
    val playingClipId: StateFlow<String?> = _playingClipId.asStateFlow()

    /**
     * Picks and plays a random valid goal audio clip at [volume] (0.0..1.0), returning the resolved
     * local [File] so [LiveBroadcastEngine] can also mix the exact same clip directly into the live
     * YouTube RTMP & local MP4 AAC stream.
     */
    @Synchronized
    fun playRandom(clips: List<GoalAudioClip>, volume: Float): File? {
        currentVolume = volume.coerceIn(0f, 1f)
        val validClips = clips.mapNotNull { clip ->
            LocalMediaStorage.resolveExistingFile(clip.fileUri)?.let { clip to it }
        }
        if (validClips.isEmpty()) return null

        val pool = if (validClips.size > 1 && lastRandomClipId != null) {
            validClips.filter { it.first.id != lastRandomClipId }.ifEmpty { validClips }
        } else {
            validClips
        }
        val (chosenClip, chosenFile) = pool[Random.nextInt(pool.size)]
        lastRandomClipId = chosenClip.id
        if (currentVolume > 0.001f) {
            playClipInternal(chosenClip, chosenFile, currentVolume)
        }
        return chosenFile
    }

    @Synchronized
    fun togglePreview(clip: GoalAudioClip, volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        if (_playingClipId.value == clip.id) {
            stopInternal()
        } else {
            val file = LocalMediaStorage.resolveExistingFile(clip.fileUri) ?: return
            playClipInternal(clip, file, currentVolume)
        }
    }

    /**
     * Live-updates playback volume if a preview or goal clip is currently playing.
     */
    @Synchronized
    fun updateVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        val mp = mediaPlayer ?: return
        applyIndependentVolume(mp, currentVolume)
    }

    private fun playClipInternal(clip: GoalAudioClip, file: File, volume: Float) {
        stopMediaPlayerOnly()
        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setDataSource(context, Uri.fromFile(file))
                setOnCompletionListener {
                    synchronized(this@GoalAudioPlayer) {
                        stopInternal()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    synchronized(this@GoalAudioPlayer) {
                        stopInternal()
                    }
                    true
                }
                prepare()
                applyIndependentVolume(this, volume)
                start()
            }
            mediaPlayer = player
            _playingClipId.value = clip.id
        }.onFailure {
            stopInternal()
        }
    }

    private fun applyIndependentVolume(player: MediaPlayer, volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        val am = audioManager
        if (am != null) {
            runCatching {
                val maxSteps = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                if (maxSteps > 0) {
                    if (savedSystemMediaVolume == null) {
                        savedSystemMediaVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    }
                    val (targetStep, fineGain) = computeHardwareVolumeTarget(clamped, maxSteps)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                    player.setVolume(fineGain, fineGain)
                    return
                }
            }
        }
        player.setVolume(clamped, clamped)
    }

    private fun restoreSystemMediaVolume() {
        val prev = savedSystemMediaVolume ?: return
        savedSystemMediaVolume = null
        val am = audioManager ?: return
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
        }
    }

    private fun stopMediaPlayerOnly() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        _playingClipId.value = null
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        stopMediaPlayerOnly()
        restoreSystemMediaVolume()
    }

    fun release() {
        stop()
    }

    companion object {
        /**
         * Maps a normalized app volume (`0.0..1.0`) onto an Android hardware [STREAM_MUSIC] step
         * (`0..maxSteps`) plus a fractional MediaPlayer fine-gain (`0.0..1.0`) so output loudness
         * matches the exact configured percentage regardless of the phone's own volume setting.
         */
        internal fun computeHardwareVolumeTarget(volume: Float, maxSteps: Int): Pair<Int, Float> {
            val clamped = volume.coerceIn(0f, 1f)
            if (clamped <= 0.001f || maxSteps <= 0) return 0 to 0f
            val desiredSteps = clamped * maxSteps.toFloat()
            val hardwareStep = ceil(desiredSteps.toDouble()).toInt().coerceIn(1, maxSteps)
            val fineGain = (desiredSteps / hardwareStep.toFloat()).coerceIn(0f, 1f)
            return hardwareStep to fineGain
        }
    }
}
