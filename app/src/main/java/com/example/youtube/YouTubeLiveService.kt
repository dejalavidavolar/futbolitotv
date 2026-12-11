package com.example.youtube

import com.example.model.YouTubeBroadcastSummary
import com.example.model.YouTubePrivacy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Native YouTube Data API v3 client for authenticating channel info,
 * creating/binding RTMP live broadcasts automatically, listing upcoming streams,
 * and cleanly completing broadcasts on stop.
 */
class YouTubeLiveService {

    companion object {
        const val YOUTUBE_SCOPE = "https://www.googleapis.com/auth/youtube"
        private const val BASE_URL = "https://www.googleapis.com/youtube/v3"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchChannelTitle(accessToken: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$BASE_URL/channels?part=snippet&mine=true")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val json = executeJson(req)
        val items = json.optJSONArray("items")
        if (items != null && items.length() > 0) {
            items.getJSONObject(0)
                .optJSONObject("snippet")
                ?.optString("title")
                ?.takeIf { it.isNotBlank() }
                ?: "Mi canal de YouTube"
        } else {
            "Mi canal de YouTube"
        }
    }

    suspend fun listUpcomingBroadcasts(accessToken: String): List<YouTubeBroadcastSummary> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$BASE_URL/liveBroadcasts?part=snippet,status,contentDetails&broadcastStatus=upcoming&maxResults=8")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val json = executeJson(req)
        val items = json.optJSONArray("items") ?: return@withContext emptyList()
        val result = mutableListOf<YouTubeBroadcastSummary>()

        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val broadcastId = item.optString("id")
            val title = item.optJSONObject("snippet")?.optString("title").orEmpty().ifBlank { "Transmisión programada" }
            val privacy = item.optJSONObject("status")?.optString("privacyStatus").orEmpty()
            val boundStreamId = item.optJSONObject("contentDetails")?.optString("boundStreamId").orEmpty()

            if (broadcastId.isNotBlank() && boundStreamId.isNotBlank()) {
                val streamInfo = runCatching { fetchStreamIngestion(accessToken, boundStreamId) }.getOrNull()
                if (streamInfo != null) {
                    result.add(
                        YouTubeBroadcastSummary(
                            broadcastId = broadcastId,
                            title = title,
                            privacy = privacy,
                            rtmpUrl = streamInfo.first,
                            streamKey = streamInfo.second,
                        ),
                    )
                }
            }
        }
        result
    }

    suspend fun createAndBindLiveBroadcast(
        accessToken: String,
        title: String,
        privacy: YouTubePrivacy,
    ): YouTubeBroadcastSummary = withContext(Dispatchers.IO) {
        val startIso = isoNowUtc()

        // 1. Create liveBroadcast with auto-start & low latency
        val broadcastBody = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", title.take(95))
                    put("scheduledStartTime", startIso)
                },
            )
            put(
                "status",
                JSONObject().apply {
                    put("privacyStatus", privacy.apiValue)
                    put("selfDeclaredMadeForKids", false)
                },
            )
            put(
                "contentDetails",
                JSONObject().apply {
                    put("enableAutoStart", true)
                    put("enableAutoStop", true)
                    put("latencyPreference", "low")
                },
            )
        }

        val createBroadcastReq = Request.Builder()
            .url("$BASE_URL/liveBroadcasts?part=snippet,status,contentDetails")
            .header("Authorization", "Bearer $accessToken")
            .post(broadcastBody.toString().toRequestBody(JSON_MEDIA))
            .build()

        val broadcastResp = executeJson(createBroadcastReq)
        val broadcastId = broadcastResp.optString("id")
        if (broadcastId.isBlank()) {
            throw IOException("YouTube no devolvió el ID de la transmisión. Verifica que tu canal tenga habilitado Transmitir en vivo.")
        }

        // 2. Create reusable variable-bitrate RTMP liveStream
        val streamBody = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", "Sueños TV · ${title.take(60)}")
                },
            )
            put(
                "cdn",
                JSONObject().apply {
                    put("frameRate", "variable")
                    put("ingestionType", "rtmp")
                    put("resolution", "variable")
                },
            )
        }

        val createStreamReq = Request.Builder()
            .url("$BASE_URL/liveStreams?part=snippet,cdn,status")
            .header("Authorization", "Bearer $accessToken")
            .post(streamBody.toString().toRequestBody(JSON_MEDIA))
            .build()

        val streamResp = executeJson(createStreamReq)
        val streamId = streamResp.optString("id")
        val ingestion = streamResp.optJSONObject("cdn")?.optJSONObject("ingestionInfo")
        val rtmpUrl = ingestion?.optString("ingestionAddress").orEmpty()
        val streamKey = ingestion?.optString("streamName").orEmpty()

        if (streamId.isBlank() || rtmpUrl.isBlank() || streamKey.isBlank()) {
            throw IOException("No se pudo obtener la clave RTMP de YouTube Live.")
        }

        // 3. Bind liveBroadcast <-> liveStream
        val bindReq = Request.Builder()
            .url("$BASE_URL/liveBroadcasts/bind?id=$broadcastId&part=id,contentDetails&streamId=$streamId")
            .header("Authorization", "Bearer $accessToken")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        executeJson(bindReq)

        YouTubeBroadcastSummary(
            broadcastId = broadcastId,
            title = title,
            privacy = privacy.apiValue,
            rtmpUrl = rtmpUrl,
            streamKey = streamKey,
        )
    }

    suspend fun completeBroadcast(accessToken: String, broadcastId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$BASE_URL/liveBroadcasts/transition?broadcastStatus=complete&id=$broadcastId&part=id,status")
            .header("Authorization", "Bearer $accessToken")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        runCatching { executeJson(req) }
    }

    private fun fetchStreamIngestion(accessToken: String, streamId: String): Pair<String, String>? {
        val req = Request.Builder()
            .url("$BASE_URL/liveStreams?part=cdn&id=$streamId")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val json = executeJson(req)
        val items = json.optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        val ingestion = items.getJSONObject(0).optJSONObject("cdn")?.optJSONObject("ingestionInfo") ?: return null
        val url = ingestion.optString("ingestionAddress")
        val key = ingestion.optString("streamName")
        return if (url.isNotBlank() && key.isNotBlank()) url to key else null
    }

    private fun executeJson(request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull()
                val friendly = when {
                    apiMsg?.contains("liveStreamingNotEnabled", ignoreCase = true) == true ->
                        "Tu canal de YouTube aún no tiene habilitadas las transmisiones en vivo (actívalo en YouTube Studio)."
                    response.code == 401 ->
                        "La sesión de YouTube expiró. Vuelve a conectar tu cuenta."
                    response.code == 403 ->
                        apiMsg ?: "Permiso denegado por YouTube. Asegúrate de aprobar el acceso a tu canal."
                    else ->
                        apiMsg ?: "Error de YouTube (${response.code})."
                }
                throw IOException(friendly)
            }
            return if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }

    private fun isoNowUtc(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(System.currentTimeMillis() + 5_000L))
    }
}
