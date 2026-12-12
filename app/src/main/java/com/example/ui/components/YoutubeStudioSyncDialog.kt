package com.example.ui.components

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.StreamSettings
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.TelemetryMonoFont
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val YOUTUBE_STUDIO_LIVE_URL = "https://studio.youtube.com/channel/UC/livestreaming"

private val YOUTUBE_KEY_REGEX = Regex(
    pattern = "\\b([a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}(?:-[a-z0-9]{4})?)\\b",
    option = RegexOption.IGNORE_CASE,
)

private val RTMP_URL_REGEX = Regex(
    pattern = "(rtmps?://[a-z0-9._-]+(?::\\d+)?/[a-z0-9/_-]+)",
    option = RegexOption.IGNORE_CASE,
)

private val ALLOWED_WEBVIEW_HOSTS = listOf(
    "youtube.com",
    "youtu.be",
    "google.com",
    "googleapis.com",
    "gstatic.com",
    "googleusercontent.com",
    "googlevideo.com",
)

private fun isAllowedYoutubeAuthHost(host: String?): Boolean {
    val clean = host?.lowercase()?.trim() ?: return false
    return ALLOWED_WEBVIEW_HOSTS.any { domain ->
        clean == domain || clean.endsWith(".$domain")
    }
}

/**
 * Extracts a valid YouTube Live stream key (xxxx-xxxx-xxxx-xxxx-xxxx) from arbitrary text or clipboard.
 */
fun extractYoutubeStreamKey(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return YOUTUBE_KEY_REGEX.find(raw.trim())?.groupValues?.getOrNull(1)
}

/**
 * Extracts a valid YouTube RTMP/RTMPS ingest URL if present in text.
 */
fun extractYoutubeRtmpUrl(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return RTMP_URL_REGEX.find(raw.trim())?.groupValues?.getOrNull(1)
}

private const val READ_ONLY_DOM_SCAN_JS = """
(function() {
  try {
    var keyRegex = /\b([a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}-[a-z0-9]{4}(?:-[a-z0-9]{4})?)\b/i;
    var rtmpRegex = /(rtmps?:\/\/[a-z0-9._-]+(?::\d+)?\/[a-z0-9\/_-]+)/i;
    var foundKey = "";
    var foundRtmp = "";

    function inspect(str) {
      if (!str || typeof str !== "string") return;
      if (!foundKey) {
        var km = str.match(keyRegex);
        if (km && km[1]) foundKey = km[1];
      }
      if (!foundRtmp) {
        var rm = str.match(rtmpRegex);
        if (rm && rm[1]) foundRtmp = rm[1];
      }
    }

    function walkRoot(root) {
      if (!root) return;
      var inputs = root.querySelectorAll ? root.querySelectorAll("input, textarea") : [];
      for (var i = 0; i < inputs.length; i++) {
        inspect(inputs[i].value);
        inspect(inputs[i].getAttribute("value"));
      }
      var all = root.querySelectorAll ? root.querySelectorAll("*") : [];
      for (var j = 0; j < all.length; j++) {
        var el = all[j];
        if (el.shadowRoot) {
          walkRoot(el.shadowRoot);
        }
        if (el.childElementCount === 0 && el.textContent && el.textContent.length < 160) {
          inspect(el.textContent);
        }
      }
    }

    walkRoot(document);
    return JSON.stringify({ key: foundKey, rtmp: foundRtmp });
  } catch (e) {
    return "{}";
  }
})();
"""

/**
 * Zero-config YouTube Studio WebView synchronizer:
 * - No Google Cloud Console project, OAuth Client ID, or SHA-1 verification required.
 * - Lets the user sign into YouTube Studio directly via WebView (with persistent cookies)
 *   and automatically captures their Stream Key & RTMP URL from the Live Control Room DOM
 *   or from YouTube Studio's native "Copy" button via clipboard observer.
 * - Includes a 1-tap "Abrir en navegador" fallback in case Google restricts WebView sign-in
 *   on a specific account.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YoutubeStudioSyncDialog(
    onDismiss: () -> Unit,
    onSyncedCredentials: (rtmpUrl: String?, streamKey: String) -> Unit,
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf(YOUTUBE_STUDIO_LIVE_URL) }
    var detectedKey by remember { mutableStateOf<String?>(null) }
    var detectedRtmp by remember { mutableStateOf<String?>(null) }
    var scanHint by remember { mutableStateOf<String?>(null) }

    fun scanClipboardForKey(): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return false
        val key = extractYoutubeStreamKey(text)
        val rtmp = extractYoutubeRtmpUrl(text)
        if (!rtmp.isNullOrBlank()) detectedRtmp = rtmp
        if (!key.isNullOrBlank()) {
            detectedKey = key
            return true
        }
        return false
    }

    fun scanCurrentPage(manualTrigger: Boolean) {
        if (scanClipboardForKey() && manualTrigger) {
            scanHint = null
            return
        }
        val wv = webViewRef ?: return
        wv.evaluateJavascript(READ_ONLY_DOM_SCAN_JS) { rawResult ->
            val cleaned = rawResult
                ?.trim()
                ?.removePrefix("\"")
                ?.removeSuffix("\"")
                ?.replace("\\\"", "\"")
                ?.replace("\\\\", "\\")
                ?: return@evaluateJavascript
            val parsed = runCatching { JSONObject(cleaned) }.getOrNull() ?: return@evaluateJavascript
            val k = extractYoutubeStreamKey(parsed.optString("key"))
            val r = extractYoutubeRtmpUrl(parsed.optString("rtmp"))
            if (!r.isNullOrBlank()) detectedRtmp = r
            if (!k.isNullOrBlank()) {
                detectedKey = k
                scanHint = null
            } else if (manualTrigger) {
                scanHint = "Abre la pestaña Emitir en YouTube Studio o pulsa Copiar en tu clave de emisión."
            }
        }
    }

    // Listen to Android clipboard changes while WebView is open so tapping YouTube Studio's "Copy" syncs instantly
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            scanClipboardForKey()
        }
        cm?.addPrimaryClipChangedListener(listener)
        onDispose {
            cm?.removePrimaryClipChangedListener(listener)
        }
    }

    // Gentle passive DOM check every 2.2s ONLY while on studio.youtube.com until a key is captured
    LaunchedEffect(currentUrl, detectedKey) {
        if (detectedKey != null) return@LaunchedEffect
        if (!currentUrl.contains("studio.youtube.com", ignoreCase = true)) return@LaunchedEffect
        while (detectedKey == null) {
            delay(2_200L)
            scanCurrentPage(manualTrigger = false)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, SlateOutline),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.94f)
                .testTag("youtube_webview_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Studio WebView Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianBlack)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = canGoBack,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = if (canGoBack) Color.White else SoftSilver.copy(alpha = 0.35f),
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_reload),
                            tint = SoftSilver,
                        )
                    }

                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = stringResource(R.string.youtube_webview_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                        Text(
                            text = stringResource(R.string.youtube_webview_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // 1-tap manual DOM / clipboard capture button
                    Button(
                        onClick = { scanCurrentPage(manualTrigger = true) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PitchEmerald,
                            contentColor = ObsidianBlack,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(38.dp).testTag("webview_capture_key_button"),
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.action_capture_key),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    // Fallback to system browser (Chrome) if Google flags WebView sign-in
                    IconButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(YOUTUBE_STUDIO_LIVE_URL)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier.size(44.dp).testTag("webview_open_external_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = stringResource(R.string.action_open_browser),
                            tint = SoftSilver,
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp).testTag("webview_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = Color.White,
                        )
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = PitchEmerald,
                        trackColor = ObsidianContainer,
                        modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

                                // Clean desktop Chrome UA (without "; wv") so YouTube Studio renders its full Live Control Room
                                val defaultUa = settings.userAgentString
                                val chromeVersion = Regex("Chrome/[\\d.]+").find(defaultUa)?.value ?: "Chrome/128.0.0.0"
                                settings.userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) $chromeVersion Safari/537.36"

                                val cookies = CookieManager.getInstance()
                                cookies.setAcceptCookie(true)
                                cookies.setAcceptThirdPartyCookies(this, true)

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        if (uri.scheme.equals("https", ignoreCase = true) &&
                                            isAllowedYoutubeAuthHost(uri.host)
                                        ) {
                                            return false
                                        }
                                        return true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        currentUrl = url.orEmpty()
                                        canGoBack = view?.canGoBack() == true
                                        CookieManager.getInstance().flush()
                                        if (currentUrl.contains("studio.youtube.com", ignoreCase = true)) {
                                            scanCurrentPage(manualTrigger = false)
                                        }
                                    }
                                }

                                webViewRef = this
                                loadUrl(YOUTUBE_STUDIO_LIVE_URL)
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Hint bar if manual capture didn't see the key yet
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !scanHint.isNullOrBlank() && detectedKey == null,
                        enter = fadeIn() + slideInVertically { it },
                        exit = fadeOut() + slideOutVertically { it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianBlack.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, SlateOutline),
                        ) {
                            Text(
                                text = scanHint.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftSilver,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }

                    // Instant Detected Stream Key Sync Bar
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !detectedKey.isNullOrBlank(),
                        enter = fadeIn() + slideInVertically { it },
                        exit = fadeOut() + slideOutVertically { it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(12.dp),
                    ) {
                        val key = detectedKey.orEmpty()
                        val rtmp = detectedRtmp ?: StreamSettings.DEFAULT_YOUTUBE_RTMP_URL
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianBlack.copy(alpha = 0.96f),
                            border = BorderStroke(1.5.dp, PitchEmerald),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = PitchEmerald,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.youtube_key_detected_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = PitchEmerald,
                                    )
                                    Text(
                                        text = "${key.take(9)}••••••••",
                                        fontFamily = TelemetryMonoFont,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                    )
                                }
                                Button(
                                    onClick = {
                                        onSyncedCredentials(rtmp, key)
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PitchEmerald,
                                        contentColor = ObsidianBlack,
                                    ),
                                    modifier = Modifier.height(42.dp).testTag("webview_apply_key_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_sync_now),
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching { wv.stopLoading() }
                runCatching { wv.destroy() }
            }
            webViewRef = null
        }
    }
}
