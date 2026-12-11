package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.example.data.LocalMediaStorage
import com.example.model.GoalAudioClip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * Lightweight MediaPlayer controller for playing user-configured goal sound effects
 * randomly whenever either team scores, plus single-tap previewing inside Settings.
 */
class GoalAudioPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var lastRandomClipId: String? = null

    private val _playingClipId = MutableStateFlow<String?>(null)
    val playingClipId: StateFlow<String?> = _playingClipId.asStateFlow()

    @Synchronized
    fun playRandom(clips: List<GoalAudioClip>) {
        val validClips = clips.filter { LocalMediaStorage.resolveExistingFile(it.fileUri) != null }
        if (validClips.isEmpty()) return

        val pool = if (validClips.size > 1 && lastRandomClipId != null) {
            validClips.filter { it.id != lastRandomClipId }.ifEmpty { validClips }
        } else {
            validClips
        }
        val chosen = pool[Random.nextInt(pool.size)]
        lastRandomClipId = chosen.id
        playClip(chosen)
    }

    @Synchronized
    fun togglePreview(clip: GoalAudioClip) {
        if (_playingClipId.value == clip.id) {
            stop()
        } else {
            playClip(clip)
        }
    }

    @Synchronized
    private fun playClip(clip: GoalAudioClip) {
        stopInternal()
        val file = LocalMediaStorage.resolveExistingFile(clip.fileUri) ?: return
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
