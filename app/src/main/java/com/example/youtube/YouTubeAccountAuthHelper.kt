package com.example.youtube

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

sealed interface NativeYouTubeTokenResult {
    data class Success(val accessToken: String) : NativeYouTubeTokenResult
    data class NeedsConsent(val consentIntent: Intent) : NativeYouTubeTokenResult
    data class Error(val message: String, val isUnregisteredSignature: Boolean = false) : NativeYouTubeTokenResult
}

/**
 * Native Android Google Account -> YouTube OAuth 2.0 helper using GoogleAuthUtil
 * (from play-services-auth) with UserRecoverableAuthException consent handling and
 * exact APK signing SHA-1 diagnostics (including Play Services INTERNAL_ERROR code 8).
 */
object YouTubeAccountAuthHelper {

    const val YOUTUBE_SCOPE_URI = "https://www.googleapis.com/auth/youtube"
    private const val OAUTH2_YOUTUBE_SCOPE = "oauth2:$YOUTUBE_SCOPE_URI"

    suspend fun requestAccessToken(
        context: Context,
        accountEmail: String,
    ): NativeYouTubeTokenResult = withContext(Dispatchers.IO) {
        val account = Account(accountEmail, "com.google")
        try {
            val token = GoogleAuthUtil.getToken(context, account, OAUTH2_YOUTUBE_SCOPE)
            if (token.isNotBlank()) {
                NativeYouTubeTokenResult.Success(token)
            } else {
                NativeYouTubeTokenResult.Error("No se obtuvo un token válido de YouTube para $accountEmail.")
            }
        } catch (recoverable: UserRecoverableAuthException) {
            val intent = recoverable.intent
            if (intent != null) {
                NativeYouTubeTokenResult.NeedsConsent(intent)
            } else {
                NativeYouTubeTokenResult.Error("Se requiere aprobar el permiso de YouTube para $accountEmail.")
            }
        } catch (authEx: GoogleAuthException) {
            val raw = authEx.message.orEmpty()
            val likelyShaMismatch = raw.contains("Unknown", ignoreCase = true) ||
                raw.contains("UNREGISTERED", ignoreCase = true) ||
                raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                raw.contains("INTERNAL_ERROR", ignoreCase = true)
            NativeYouTubeTokenResult.Error(
                message = buildSignatureAwareError(context, accountEmail, raw, likelyShaMismatch),
                isUnregisteredSignature = likelyShaMismatch,
            )
        } catch (ioEx: IOException) {
            NativeYouTubeTokenResult.Error(
                "Error de red al conectar con Google (${ioEx.message ?: "sin respuesta"}). Revisa tu internet.",
            )
        } catch (e: Exception) {
            NativeYouTubeTokenResult.Error(
                e.message ?: "No se pudo autorizar la cuenta $accountEmail con YouTube.",
            )
        }
    }

    suspend fun trySilentToken(context: Context, accountEmail: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val account = Account(accountEmail, "com.google")
            GoogleAuthUtil.getToken(context, account, OAUTH2_YOUTUBE_SCOPE).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun clearCachedToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
    }

    fun buildSignatureAwareError(
        context: Context,
        email: String,
        detail: String?,
        likelyUnregistered: Boolean,
    ): String {
        return if (likelyUnregistered) {
            "Google rechazó la autorización para $email (${detail ?: "firma no registrada"}). Registra el paquete y la huella SHA-1 de abajo en Google Cloud Console (cliente OAuth Android + YouTube Data API v3), o usa la clave RTMP manual."
        } else if (!detail.isNullOrBlank()) {
            "No se pudo autorizar YouTube para $email ($detail). Puedes usar la clave RTMP manual abajo."
        } else {
            "No se pudo completar la autorización de YouTube para $email. Puedes usar la clave RTMP manual abajo."
        }
    }

    @Suppress("DEPRECATION")
    fun getAppSigningSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrNull()
}
