package com.example.streaming

import com.example.model.VideoProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit
import kotlin.random.Random

data class SpeedTestMeasurement(
    val uploadMbps: Float,
    val latencyMs: Int,
    val recommendedProfile: VideoProfile,
)

/**
 * Real upload bandwidth & latency tester using HTTPS upload probes so the app can
 * recommend the optimal YouTube RTMP video profile (720p/1080p, 30/60fps) with safety headroom.
 */
object NetworkSpeedTester {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private const val PING_URL = "https://speed.cloudflare.com/__down?bytes=0"
    private const val UPLOAD_URL_PRIMARY = "https://speed.cloudflare.com/__up"
    private const val UPLOAD_URL_FALLBACK = "https://httpbin.org/post"

    suspend fun runUploadTest(): SpeedTestMeasurement = withContext(Dispatchers.IO) {
        val latencyMs = measureMedianLatencyMs()
        val uploadMbps = runCatching {
            measureUploadMbps(UPLOAD_URL_PRIMARY, totalBytes = 2_400_000)
        }.getOrElse {
            measureUploadMbps(UPLOAD_URL_FALLBACK, totalBytes = 1_200_000)
        }
        SpeedTestMeasurement(
            uploadMbps = uploadMbps,
            latencyMs = latencyMs,
            recommendedProfile = recommendProfile(uploadMbps),
        )
    }

    /**
     * Maps measured real-world upload speed (Mbps) to the best stable YouTube Live profile,
     * leaving ~1.5x headroom above target video+audio bitrate to prevent dropped frames.
     */
    fun recommendProfile(uploadMbps: Float): VideoProfile = when {
        uploadMbps >= 10.0f -> VideoProfile.FHD_1080_60 // 6.5 Mbps video + audio
        uploadMbps >= 7.0f -> VideoProfile.FHD_1080_30  // 4.5 Mbps video + audio
        uploadMbps >= 5.8f -> VideoProfile.HD_720_60    // 4.0 Mbps video + audio
        else -> VideoProfile.HD_720_30                  // 2.5 Mbps video + audio
    }

    private fun measureMedianLatencyMs(): Int {
        val samples = mutableListOf<Long>()
        repeat(3) {
            runCatching {
                val startNs = System.nanoTime()
                val req = Request.Builder().url(PING_URL).get().build()
                client.newCall(req).execute().use { resp ->
                    resp.body?.close()
                }
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                if (elapsedMs in 1L..5_000L) {
                    samples.add(elapsedMs)
                }
            }
        }
        if (samples.isEmpty()) return 0
        samples.sort()
        return samples[samples.size / 2].toInt()
    }

    private fun measureUploadMbps(url: String, totalBytes: Int): Float {
        // Pre-allocate a single 64 KB random chunk reused to avoid GC pressure during upload
        val chunk = ByteArray(64 * 1024).also { Random.nextBytes(it) }
        var bytesWritten = 0L
        var writeStartNs = 0L
        var writeEndNs = 0L

        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength(): Long = totalBytes.toLong()
            override fun writeTo(sink: BufferedSink) {
                writeStartNs = System.nanoTime()
                var remaining = totalBytes
                while (remaining > 0) {
                    val toWrite = minOf(remaining, chunk.size)
                    sink.write(chunk, 0, toWrite)
                    remaining -= toWrite
                    bytesWritten += toWrite
                }
                sink.flush()
                writeEndNs = System.nanoTime()
            }
        }

        val req = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-store")
            .post(body)
            .build()

        val callStartNs = System.nanoTime()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Servidor de prueba respondió ${resp.code}")
            }
            resp.body?.close()
        }
        val callEndNs = System.nanoTime()

        val measuredStart = if (writeStartNs > 0L) writeStartNs else callStartNs
        val measuredEnd = if (writeEndNs > measuredStart) maxOf(writeEndNs, callEndNs) else callEndNs
        val durationSec = ((measuredEnd - measuredStart) / 1_000_000_000.0).coerceAtLeast(0.08)
        val bits = (if (bytesWritten > 0L) bytesWritten else totalBytes.toLong()) * 8.0
        return (bits / durationSec / 1_000_000.0).toFloat().coerceIn(0.1f, 999f)
    }
}
