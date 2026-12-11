package com.example.youtube

import com.example.model.VideoProfile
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

data class YouTubeChannelProfile(
    val channelTitle: String,
    val thumbnailUrl: String?,
)

data class YouTubeLiveSession(
    val broadcastId: String,
    val streamId: String,
    val rtmpIngestionUrl: String,
    val streamKey: String,
)

/**
 * Native YouTube Data API v3 client using the OAuth access token obtained from
 * the user's selected Google account on the Android device.
 */
class YouTubeLiveApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchMyChannel(accessToken: String): YouTubeChannelProfile = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(parseApiError(bodyStr, "No se pudo leer tu canal de YouTube (${response.code})."))
            }
            val root = JSONObject(bodyStr)
            val items = root.optJSONArray("items")
            if (items == null || items.length() == 0) {
                throw IOException("Esta cuenta de Google no tiene un canal de YouTube creado.")
            }
            val snippet = items.getJSONObject(0).getJSONObject("snippet")
            val title = snippet.optString("title", "Mi Canal de YouTube")
            val thumb = snippet.optJSONObject("thumbnails")
                ?.optJSONObject("default")
                ?.optString("url")
                ?.takeIf { it.isNotBlank() }
            YouTubeChannelProfile(channelTitle = title, thumbnailUrl = thumb)
        }
    }

    suspend fun createAndBindLiveBroadcast(
        accessToken: String,
        title: String,
        privacy: YouTubePrivacy,
        profile: VideoProfile,
    ): YouTubeLiveSession = withContext(Dispatchers.IO) {
        val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(System.currentTimeMillis() + 5_000L))

        // 1. Create liveBroadcast with autoStart + autoStop + low latency
        val broadcastPayload = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", title.ifBlank { "Fútbol 7 en Vivo · Sueños TV" })
                    put("scheduledStartTime", nowIso)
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

        val broadcastResp = executeJsonPost(
            url = "https://www.googleapis.com/youtube/v3/liveBroadcasts?part=snippet,status,contentDetails",
            accessToken = accessToken,
            payload = broadcastPayload,
            fallbackError = "No se pudo crear la transmisión en YouTube. Verifica que tu canal tenga habilitados los directos.",
        )
        val broadcastId = broadcastResp.getString("id")

        // 2. Create liveStream matching selected resolution (720p/1080p) & fps (30fps/60fps)
        val resolutionTag = "${profile.height}p"
        val frameRateTag = "${profile.fps}fps"
        val streamPayload = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", "Sueños TV · $title")
                },
            )
            put(
                "cdn",
                JSONObject().apply {
                    put("frameRate", frameRateTag)
                    put("ingestionType", "rtmp")
                    put("resolution", resolutionTag)
                },
            )
        }

        val streamResp = executeJsonPost(
            url = "https://www.googleapis.com/youtube/v3/liveStreams?part=snippet,cdn",
            accessToken = accessToken,
            payload = streamPayload,
            fallbackError = "No se pudo crear el flujo RTMP en YouTube.",
        )
        val streamId = streamResp.getString("id")
        val ingestionInfo = streamResp.getJSONObject("cdn").getJSONObject("ingestionInfo")
        val ingestionAddress = ingestionInfo.getString("ingestionAddress")
        val streamName = ingestionInfo.getString("streamName")

        // 3. Bind liveBroadcast to liveStream
        val bindUrl = "https://www.googleapis.com/youtube/v3/liveBroadcasts/bind" +
            "?id=$broadcastId&part=id,contentDetails&streamId=$streamId"
        executeJsonPost(
            url = bindUrl,
            accessToken = accessToken,
            payload = JSONObject(),
            fallbackError = "No se pudo vincular el flujo de video con YouTube.",
        )

        YouTubeLiveSession(
            broadcastId = broadcastId,
            streamId = streamId,
            rtmpIngestionUrl = ingestionAddress,
            streamKey = streamName,
        )
    }

    suspend fun completeBroadcast(accessToken: String, broadcastId: String) = withContext(Dispatchers.IO) {
        val url = "https://www.googleapis.com/youtube/v3/liveBroadcasts/transition" +
            "?broadcastStatus=complete&id=$broadcastId&part=status"
        runCatching {
            executeJsonPost(
                url = url,
                accessToken = accessToken,
                payload = JSONObject(),
                fallbackError = "No se pudo finalizar el evento en YouTube.",
            )
        }
    }

    private fun executeJsonPost(
        url: String,
        accessToken: String,
        payload: JSONObject,
        fallbackError: String,
    ): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(parseApiError(bodyStr, "$fallbackError (${response.code})"))
            }
            return if (bodyStr.isBlank()) JSONObject() else JSONObject(bodyStr)
        }
    }

    private fun parseApiError(body: String, fallback: String): String {
        return runCatching {
            val err = JSONObject(body).optJSONObject("error")
            val msg = err?.optString("message").orEmpty()
            val reason = err?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
            when {
                reason == "liveStreamingNotEnabled" ->
                    "Tu canal de YouTube aún no tiene habilitadas las transmisiones en vivo (actívalo una vez en studio.youtube.com)."
                msg.isNotBlank() -> msg
                else -> fallback
            }
        }.getOrDefault(fallback)
    }
}
