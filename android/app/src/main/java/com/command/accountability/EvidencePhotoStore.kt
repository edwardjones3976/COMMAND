package com.command.accountability

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

/**
 * Persists selected photo evidence inside app-private storage (`filesDir/evidence_photos`)
 * so proof survives process death and is completely wiped by [com.command.alarm.DataEraser].
 */
object EvidencePhotoStore {
    const val DIRECTORY_NAME = "evidence_photos"
    private const val MAX_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 80
    private const val MAX_RAW_BYTES = 5 * 1024 * 1024

    suspend fun savePickedPhoto(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, DIRECTORY_NAME).apply { mkdirs() }
            val filename = "proof-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}.jpg"
            val target = File(dir, filename)

            val encoded = runCatching {
                openStream(context, uri)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream) ?: return@runCatching false
                    val scaled = scaleDownIfNeeded(bitmap, MAX_DIMENSION_PX)
                    try {
                        FileOutputStream(target).use { out ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                        } && target.length() > 0L
                    } finally {
                        if (scaled !== bitmap) scaled.recycle()
                        bitmap.recycle()
                    }
                } ?: false
            }.getOrDefault(false)

            if (!encoded) {
                val copied = openStream(context, uri)?.use { input ->
                    FileOutputStream(target).use { out ->
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_RAW_BYTES) error("Photo exceeds 5 MiB limit")
                            out.write(buffer, 0, read)
                        }
                        total > 0
                    }
                } ?: false
                if (!copied) {
                    target.delete()
                    return@runCatching null
                }
            }
            "$DIRECTORY_NAME/$filename"
        }.getOrNull()
    }

    private fun openStream(context: Context, uri: Uri): InputStream? {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) return FileInputStream(File(path))
        }
        return context.contentResolver.openInputStream(uri)
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return source
        val longest = maxOf(width, height)
        if (longest <= maxDimension) return source
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }
}
