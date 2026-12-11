package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copies user-selected Android Photo Picker images into private app storage (filesDir)
 * as alpha-preserving PNG files so crests and transparent channel watermarks persist
 * permanently across app restarts without requiring any storage permissions.
 */
object LocalMediaStorage {

    private const val MEDIA_DIR = "suenos_media"
    private const val MAX_DIMENSION_PX = 512

    suspend fun persistPickedImage(
        context: Context,
        sourceUri: Uri,
        slotKey: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, MEDIA_DIR).apply { if (!exists()) mkdirs() }

            // First decode bounds only so huge gallery photos don't OOM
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

            // Delete previous file(s) for this slot so storage stays tidy and Coil refreshes immediately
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
