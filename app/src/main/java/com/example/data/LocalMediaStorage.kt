package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.RawRes
import com.example.model.GoalAudioClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copies user-selected images and audio clips into private app storage (filesDir)
 * so crests, transparent channel watermarks, and custom goal sound effects persist
 * permanently across app restarts without requiring any broad storage permissions.
 */
object LocalMediaStorage {

    private const val MEDIA_DIR = "suenos_media"
    private const val AUDIO_DIR = "suenos_goal_audio"
    private const val MAX_DIMENSION_PX = 512

    suspend fun persistPickedImage(
        context: Context,
        sourceUri: Uri,
        slotKey: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, MEDIA_DIR).apply { if (!exists()) mkdirs() }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }

            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return@runCatching null

            var sampleSize = 1
            while (max(rawW / sampleSize, rawH / sampleSize) > MAX_DIMENSION_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@runCatching null

            val finalBitmap = if (max(decoded.width, decoded.height) > MAX_DIMENSION_PX) {
                val ratio = MAX_DIMENSION_PX.toFloat() / max(decoded.width, decoded.height)
                val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            dir.listFiles { file -> file.name.startsWith("${slotKey}_") }?.forEach { it.delete() }

            val outFile = File(dir, "${slotKey}_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            finalBitmap.recycle()

            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    suspend fun deleteSlotImages(context: Context, slotKey: String) = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, MEDIA_DIR)
            if (dir.exists()) {
                dir.listFiles { file -> file.name.startsWith("${slotKey}_") }?.forEach { it.delete() }
            }
        }
    }

    /**
     * Extracts a bundled res/raw PNG image into private app storage under [slotKey]
     * so it behaves identically to a user-picked emblem (editable, replaceable, and removable).
     */
    suspend fun persistBundledImage(
        context: Context,
        @RawRes resId: Int,
        slotKey: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, MEDIA_DIR).apply { if (!exists()) mkdirs() }
            val outFile = File(dir, "${slotKey}_default.png")
            if (!outFile.exists() || outFile.length() == 0L) {
                context.resources.openRawResource(resId).use { src ->
                    FileOutputStream(outFile).use { dst ->
                        src.copyTo(dst, bufferSize = 16 * 1024)
                    }
                }
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                return@runCatching null
            }
            Uri.fromFile(outFile).toString()
        }.getOrNull()
    }

    /**
     * Copies a SAF-picked audio file into private app storage so it plays reliably across restarts.
     */
    suspend fun persistPickedAudio(
        context: Context,
        sourceUri: Uri,
    ): GoalAudioClip? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, AUDIO_DIR).apply { if (!exists()) mkdirs() }
            val rawName = queryDisplayName(context, sourceUri) ?: "Audio gol"
            val ext = rawName.substringAfterLast('.', "").lowercase()
                .takeIf { it.length in 2..5 && it.all { ch -> ch.isLetterOrDigit() } }
                ?: "mp3"
            val cleanDisplayName = rawName.substringBeforeLast('.').ifBlank { rawName }.take(48)
            val id = UUID.randomUUID().toString()
            val outFile = File(dir, "goal_${System.currentTimeMillis()}_${id.take(8)}.$ext")

            val input = context.contentResolver.openInputStream(sourceUri) ?: return@runCatching null
            input.use { src ->
                FileOutputStream(outFile).use { dst ->
                    src.copyTo(dst, bufferSize = 16 * 1024)
                }
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                return@runCatching null
            }

            GoalAudioClip(
                id = id,
                displayName = cleanDisplayName,
                fileUri = Uri.fromFile(outFile).toString(),
            )
        }.getOrNull()
    }

    /**
     * Extracts a bundled res/raw audio resource into private app storage so it behaves
     * identically to user-uploaded goal audios (playable, live-mixed, and deletable).
     */
    suspend fun persistBundledAudio(
        context: Context,
        @RawRes resId: Int,
        clipId: String,
        displayName: String,
        fileName: String,
    ): GoalAudioClip? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, AUDIO_DIR).apply { if (!exists()) mkdirs() }
            val outFile = File(dir, fileName)
            if (!outFile.exists() || outFile.length() == 0L) {
                context.resources.openRawResource(resId).use { src ->
                    FileOutputStream(outFile).use { dst ->
                        src.copyTo(dst, bufferSize = 16 * 1024)
                    }
                }
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                return@runCatching null
            }
            GoalAudioClip(
                id = clipId,
                displayName = displayName,
                fileUri = Uri.fromFile(outFile).toString(),
            )
        }.getOrNull()
    }

    suspend fun deleteLocalFile(fileUri: String?) = withContext(Dispatchers.IO) {
        runCatching {
            resolveExistingFile(fileUri)?.delete()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
        }.getOrNull()
    }

    /**
     * Resolves a saved URI string (file:// or raw path) into an existing local File if available.
     */
    fun resolveExistingFile(uriOrPath: String?): File? {
        if (uriOrPath.isNullOrBlank()) return null
        val parsed = runCatching { Uri.parse(uriOrPath) }.getOrNull()
        val path = when {
            parsed?.scheme == "file" -> parsed.path
            parsed?.scheme == null -> uriOrPath
            else -> null
        } ?: return null
        return File(path).takeIf { it.exists() && it.length() > 0L }
    }
}
