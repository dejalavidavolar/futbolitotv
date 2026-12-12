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
import kotlin.random.Random

/**
 * Clean MediaPlayer controller for goal sound effects synced naturally to the device's
 * own media volume (USAGE_MEDIA). Also exposes [currentPhoneVolumeRatio] so the live RTMP
 * broadcast audio mixer follows the exact same phone volume level seamlessly.
 */
class GoalAudioPlayer(private val context: Context) {

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var mediaPlayer: MediaPlayer? = null
    private var lastRandomClipId: String? = null

    private val _playingClipId = MutableStateFlow<String?>(null)
    val playingClipId: StateFlow<String?> = _playingClipId.asStateFlow()

    /**
     * Reads the phone's current media volume as a normalized `0.0..1.0` ratio so the live stream
     * mixer mirrors the phone's volume naturally.
     */
    fun currentPhoneVolumeRatio(): Float {
        val am = audioManager ?: return 0.85f
        return runCatching {
            val maxSteps = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxSteps <= 0) 0.85f
            else (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxSteps.toFloat()).coerceIn(0f, 1f)
        }.getOrDefault(0.85f)
    }

    /**
     * Picks and plays a random valid goal audio clip using the phone's current media volume,
     * returning the resolved local [File] so [LiveBroadcastEngine] can mix the exact same clip
     * directly into the live YouTube RTMP & local MP4 AAC stream.
     */
    @Synchronized
    fun playRandom(clips: List<GoalAudioClip>): File? {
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
        playClipInternal(chosenClip, chosenFile)
        return chosenFile
    }

    @Synchronized
    fun togglePreview(clip: GoalAudioClip) {
        if (_playingClipId.value == clip.id) {
            stopInternal()
        } else {
            val file = LocalMediaStorage.resolveExistingFile(clip.fileUri) ?: return
            playClipInternal(clip, file)
        }
    }

    private fun playClipInternal(clip: GoalAudioClip, file: File) {
        stopInternal()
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
                setVolume(1f, 1f)
                start()
            }
            mediaPlayer = player
            _playingClipId.value = clip.id
        }.onFailure {
            stopInternal()
        }
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        _playingClipId.value = null
    }

    fun release() {
        stop()
    }
}
