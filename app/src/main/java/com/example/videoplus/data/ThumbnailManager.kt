package com.example.videoplus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Gestiona la descarga, extracción y almacenamiento offline de miniaturas locales en
 * `filesDir/thumbnails/{itemId}.jpg`, además de lectura de `DISPLAY_NAME` desde `MediaStore`.
 */
class ThumbnailManager(context: Context) {

    private val appContext = context.applicationContext
    private val thumbnailsDir: File
        get() = File(appContext.filesDir, THUMBNAILS_DIR_NAME)

    suspend fun saveThumbnailForDownload(
        itemId: String,
        thumbnailUrl: String?,
        cachedMediaFile: File?,
        contentUri: Uri?,
        isAudio: Boolean,
        isImage: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        val targetFile = targetFileForId(itemId)
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile.absolutePath
        }

        val bitmap = if (isImage && cachedMediaFile != null && cachedMediaFile.exists()) {
            decodeImageFile(cachedMediaFile)
                ?: thumbnailUrl?.takeIf { it.isNotBlank() }?.let { downloadBitmap(it) }
                ?: contentUri?.let { extractFromContentUri(it, isAudio = false, isImage = true) }
        } else {
            thumbnailUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { downloadBitmap(it) }
                ?: cachedMediaFile?.takeIf { it.exists() && it.length() > 0L }?.let {
                    extractFromFile(it, isAudio)
                }
                ?: contentUri?.let { extractFromContentUri(it, isAudio, isImage = false) }
        }

        if (bitmap != null) {
            saveBitmapAsJpeg(bitmap, targetFile)
        } else {
            Log.w(TAG, "No thumbnail generated for itemId=$itemId (isAudio=$isAudio, isImage=$isImage)")
            null
        }
    }

    suspend fun recoverThumbnailForHistoryItem(
        item: DownloadHistoryItem
    ): String? = withContext(Dispatchers.IO) {
        val existingPath = item.localThumbnailPath?.takeIf { it.isNotBlank() }
        if (existingPath != null) {
            val existingFile = File(existingPath)
            if (existingFile.exists() && existingFile.length() > 0L) {
                return@withContext existingFile.absolutePath
            }
        }

        val targetFile = targetFileForId(item.id)
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext targetFile.absolutePath
        }

        val contentUri = runCatching { Uri.parse(item.contentUri) }.getOrNull()
        val bitmap = contentUri?.let { extractFromContentUri(it, item.isAudio, item.isImage) }
            ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { downloadBitmap(it) }

        if (bitmap != null) {
            saveBitmapAsJpeg(bitmap, targetFile)
        } else {
            Log.w(TAG, "Could not recover thumbnail for history itemId=${item.id} uri=${item.contentUri}")
            null
        }
    }

    suspend fun resolveDisplayNameFromContentUri(contentUri: String): String? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return@withContext null
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed querying DISPLAY_NAME for $contentUri", err)
        }.getOrNull()
    }

    fun deleteThumbnail(itemId: String, explicitPath: String? = null) {
        runCatching {
            explicitPath?.takeIf { it.isNotBlank() }?.let { path ->
                val f = File(path)
                if (f.exists()) f.delete()
            }
            val defaultFile = targetFileForId(itemId)
            if (defaultFile.exists()) defaultFile.delete()
        }
    }

    fun clearAllThumbnails() {
        runCatching {
            if (thumbnailsDir.exists()) {
                thumbnailsDir.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    private fun targetFileForId(itemId: String): File {
        val sanitizedId = itemId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(thumbnailsDir, "$sanitizedId.jpg")
    }

    private fun downloadBitmap(rawUrl: String): Bitmap? {
        return runCatching {
            val connection = (URI.create(rawUrl).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    Log.w(TAG, "Thumbnail HTTP ${connection.responseCode} for $rawUrl")
                    return@runCatching null
                }
                connection.inputStream.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { prepareBitmap(it) }
                }
            } finally {
                connection.disconnect()
            }
        }.onFailure { err ->
            Log.w(TAG, "Thumbnail download failed for $rawUrl", err)
        }.getOrNull()
    }

    private fun extractFromFile(file: File, isAudio: Boolean): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            extractBitmapFromRetriever(retriever, isAudio)
        } catch (t: Throwable) {
            Log.w(TAG, "MediaMetadataRetriever failed for file=${file.name}", t)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeImageFile(file: File): Bitmap? {
        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath)?.let { prepareBitmap(it) }
        }.onFailure { err ->
            Log.w(TAG, "Failed decoding local image file=${file.name}", err)
        }.getOrNull()
    }

    private fun extractFromContentUri(
        uri: Uri,
        isAudio: Boolean,
        isImage: Boolean = false
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val loaded = runCatching {
                appContext.contentResolver.loadThumbnail(uri, Size(480, 270), null)
            }.onFailure { err ->
                Log.w(TAG, "contentResolver.loadThumbnail failed for $uri", err)
            }.getOrNull()
            if (loaded != null) {
                return prepareBitmap(loaded)
            }
        }

        if (isImage) {
            return runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { prepareBitmap(it) }
                }
            }.onFailure { err ->
                Log.w(TAG, "openInputStream failed for image uri=$uri", err)
            }.getOrNull()
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            extractBitmapFromRetriever(retriever, isAudio)
        } catch (t: Throwable) {
            Log.w(TAG, "MediaMetadataRetriever failed for contentUri=$uri", t)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractBitmapFromRetriever(
        retriever: MediaMetadataRetriever,
        isAudio: Boolean
    ): Bitmap? {
        val bitmap = if (isAudio) {
            val art = retriever.embeddedPicture ?: return null
            BitmapFactory.decodeByteArray(art, 0, art.size)
        } else {
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        }
        return bitmap?.let { prepareBitmap(it) }
    }

    private fun prepareBitmap(source: Bitmap): Bitmap {
        val software = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            val copied = source.copy(Bitmap.Config.ARGB_8888, false)
            source.recycle()
            copied ?: return source
        } else {
            source
        }

        val width = software.width
        val height = software.height
        if (width <= 0 || height <= 0 || (width <= MAX_THUMB_DIMENSION && height <= MAX_THUMB_DIMENSION)) {
            return software
        }

        val scale = MAX_THUMB_DIMENSION.toFloat() / maxOf(width, height).toFloat()
        val targetW = (width * scale).toInt().coerceAtLeast(1)
        val targetH = (height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(software, targetW, targetH, true)
        if (scaled != software) {
            software.recycle()
        }
        return scaled
    }

    private fun saveBitmapAsJpeg(bitmap: Bitmap, targetFile: File): String? {
        return try {
            val dir = targetFile.parentFile ?: thumbnailsDir
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val tempFile = File(dir, "${targetFile.name}.tmp")
            FileOutputStream(tempFile).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
                if (!ok) {
                    Log.e(TAG, "Bitmap.compress returned false for ${targetFile.name}")
                    tempFile.delete()
                    return null
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (tempFile.renameTo(targetFile)) {
                targetFile.absolutePath
            } else {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
                targetFile.absolutePath
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed saving JPEG thumbnail ${targetFile.name}", t)
            null
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    companion object {
        private const val TAG = "ThumbnailManager"
        private const val THUMBNAILS_DIR_NAME = "thumbnails"
        private const val HTTP_TIMEOUT_MS = 5_000
        private const val MAX_THUMB_DIMENSION = 480
        private const val JPEG_QUALITY = 82
    }
}
