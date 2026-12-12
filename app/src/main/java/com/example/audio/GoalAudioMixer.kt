package com.example.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Software broadcast audio mixer that decodes user-selected goal audio clips (MP3/WAV/M4A/AAC)
 * into 44.1 kHz mono PCM16 and mixes them directly into the live AAC broadcast & local MP4 stream
 * at the user's configured [volume] (0.0..1.0), completely independent of phone speaker volume.
 */
class GoalAudioMixer(
    private val targetSampleRate: Int = 44_100,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var activeSamples: ShortArray? = null
    private var readCursor: Int = 0
    @Volatile private var activeVolume: Float = 0.85f
    private var decodeJob: Job? = null

    fun setVolume(volume: Float) {
        activeVolume = volume.coerceIn(0f, 1f)
    }

    fun playFile(file: File, volume: Float) {
        activeVolume = volume.coerceIn(0f, 1f)
        if (activeVolume <= 0.001f || !file.exists()) {
            clear()
            return
        }
        decodeJob?.cancel()
        decodeJob = scope.launch {
            val decoded = decodeToMonoPcm16(file, targetSampleRate)
            if (decoded != null && decoded.isNotEmpty()) {
                synchronized(lock) {
                    activeSamples = decoded
                    readCursor = 0
                }
            }
        }
    }

    /**
     * Loads pre-decoded mono PCM16 samples directly (also used by unit tests).
     */
    internal fun loadPcmSamples(samples: ShortArray, volume: Float) {
        synchronized(lock) {
            activeSamples = samples
            readCursor = 0
            activeVolume = volume.coerceIn(0f, 1f)
        }
    }

    fun clear() {
        decodeJob?.cancel()
        decodeJob = null
        synchronized(lock) {
            activeSamples = null
            readCursor = 0
        }
    }

    fun isPlaying(): Boolean = synchronized(lock) {
        val samples = activeSamples
        samples != null && readCursor < samples.size
    }

    /**
     * Mixes active goal audio PCM16 samples in-place into [micPcmBytes] (little-endian 16-bit mono).
     * Applies gentle mic ducking (0.78x) and smooth soft-clipping so crowd noise + goal audio never distort.
     */
    fun mixIntoPcm16(micPcmBytes: ByteArray, lengthBytes: Int) {
        val sampleCount = lengthBytes / 2
        if (sampleCount <= 0) return

        val gain = activeVolume.coerceIn(0f, 1f)
        val chunk: ShortArray
        val startOffset: Int
        val available: Int

        synchronized(lock) {
            val src = activeSamples ?: return
            if (readCursor >= src.size) {
                activeSamples = null
                readCursor = 0
                return
            }
            chunk = src
            startOffset = readCursor
            available = minOf(sampleCount, src.size - readCursor)
            readCursor += available
            if (readCursor >= src.size) {
                activeSamples = null
                readCursor = 0
            }
        }

        if (gain <= 0.001f) return

        val micDuck = (1f - 0.24f * gain).coerceIn(0.70f, 1f)
        for (i in 0 until available) {
            val byteIdx = i * 2
            val lo = micPcmBytes[byteIdx].toInt() and 0xFF
            val hi = micPcmBytes[byteIdx + 1].toInt()
            val micSample = (hi shl 8) or lo

            val sfxSample = chunk[startOffset + i].toInt()
            val mixedFloat = (micSample * micDuck) + (sfxSample * gain)
            val clipped = softClip16(mixedFloat)

            micPcmBytes[byteIdx] = (clipped and 0xFF).toByte()
            micPcmBytes[byteIdx + 1] = ((clipped ushr 8) and 0xFF).toByte()
        }
    }

    companion object {
        /**
         * Smooth soft-limiter that stays linear up to 85% full scale and smoothly saturates
         * peaks using tanh to prevent harsh digital wrap-around clipping.
         */
        internal fun softClip16(value: Float): Int {
            val norm = value / 32767f
            val shaped = if (norm in -0.85f..0.85f) {
                norm
            } else {
                val sign = if (norm >= 0f) 1f else -1f
                val excess = (kotlin.math.abs(norm) - 0.85f) / 0.15f
                sign * (0.85f + 0.15f * tanh(excess.toDouble()).toFloat())
            }
            return (shaped * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        }

        /**
         * Resamples & downmixes raw interleaved PCM16 to mono at [targetSampleRate].
         */
        internal fun resampleToMono(
            interleaved: ShortArray,
            channelCount: Int,
            srcSampleRate: Int,
            targetSampleRate: Int,
        ): ShortArray {
            if (interleaved.isEmpty() || channelCount <= 0 || srcSampleRate <= 0) return ShortArray(0)
            val frameCount = interleaved.size / channelCount
            if (frameCount <= 0) return ShortArray(0)

            val mono = if (channelCount == 1) {
                interleaved
            } else {
                ShortArray(frameCount) { f ->
                    var sum = 0
                    val base = f * channelCount
                    for (c in 0 until channelCount) {
                        sum += interleaved[base + c].toInt()
                    }
                    (sum / channelCount).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
            }

            if (srcSampleRate == targetSampleRate) return mono

            val outFrames = ((mono.size.toLong() * targetSampleRate) / srcSampleRate).toInt().coerceAtLeast(1)
            val ratio = (mono.size - 1).toDouble() / (outFrames - 1).coerceAtLeast(1).toDouble()
            return ShortArray(outFrames) { idx ->
                val pos = idx * ratio
                val i0 = pos.toInt().coerceIn(0, mono.size - 1)
                val i1 = (i0 + 1).coerceAtMost(mono.size - 1)
                val frac = (pos - i0).toFloat()
                val interpolated = mono[i0] * (1f - frac) + mono[i1] * frac
                interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        private fun decodeToMonoPcm16(file: File, targetRate: Int): ShortArray? {
            var extractor: MediaExtractor? = null
            var codec: MediaCodec? = null
            return try {
                extractor = MediaExtractor().apply { setDataSource(file.absolutePath) }
                var audioTrack = -1
                var inputFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        audioTrack = i
                        inputFormat = fmt
                        break
                    }
                }
                if (audioTrack < 0 || inputFormat == null) return null
                extractor.selectTrack(audioTrack)

                val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
                var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    targetRate
                }
                var channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    1
                }

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(inputFormat, null, null, 0)
                codec.start()

                val pcmOut = ByteArrayOutputStream(64 * 1024)
                val info = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                // Cap decoded clip length at 18 seconds to bound RAM cleanly on long files
                val maxBytes = targetRate * 2 * 2 * 18

                while (!sawOutputEos && pcmOut.size() < maxBytes) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val read = extractor.readSampleData(inBuf, 0)
                                if (read < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val tmp = ByteArray(info.size)
                                outBuf.get(tmp)
                                pcmOut.write(tmp)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }

                val rawBytes = pcmOut.toByteArray()
                val shortCount = rawBytes.size / 2
                if (shortCount <= 0) return null
                val rawShorts = ShortArray(shortCount)
                ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(rawShorts)
                resampleToMono(rawShorts, channels, sampleRate, targetRate)
            } catch (e: Exception) {
                Log.w("GoalAudioMixer", "Audio decode failed: ${e.message}")
                null
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor?.release() }
            }
        }
    }
}
