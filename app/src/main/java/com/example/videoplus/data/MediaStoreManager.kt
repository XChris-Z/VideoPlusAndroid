package com.example.videoplus.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

data class ExportedMedia(
    val contentUri: Uri,
    val displayName: String,
    val fileSizeBytes: Long,
    val mimeType: String
)

/**
 * Exporta archivos descargados en caché interna hacia la galería pública del dispositivo
 * mediante Scoped Storage (`MediaStore`) en `Movies/VideoPlus` (video) y `Music/VideoPlus` (audio).
 */
class MediaStoreManager(context: Context) {

    private val appContext = context.applicationContext

    suspend fun exportToMediaStore(
        sourceFile: File,
        mimeType: String,
        isAudio: Boolean
    ): Result<ExportedMedia> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IOException("El archivo temporal no existe o está vacío."))
        }

        val sanitizedName = sanitizeFileName(sourceFile.name)
        return@withContext try {
            val exported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportScopedApi29Plus(sourceFile, sanitizedName, mimeType, isAudio)
            } else {
                exportLegacyPre29(sourceFile, sanitizedName, mimeType, isAudio)
            }
            Result.success(exported)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun exportScopedApi29Plus(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isAudio: Boolean
    ): ExportedMedia {
        val resolver = appContext.contentResolver
        val relativeDir = if (isAudio) {
            "${Environment.DIRECTORY_MUSIC}/$APP_FOLDER"
        } else {
            "${Environment.DIRECTORY_MOVIES}/$APP_FOLDER"
        }

        val collectionUri = if (isAudio) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collectionUri, values)
            ?: throw IOException("No se pudo crear la entrada en MediaStore.")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = DEFAULT_BUFFER_SIZE)
                }
            } ?: throw IOException("No se pudo abrir el flujo de escritura hacia MediaStore.")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw t
        }

        return ExportedMedia(
            contentUri = itemUri,
            displayName = displayName,
            fileSizeBytes = sourceFile.length(),
            mimeType = mimeType
        )
    }

    @Suppress("DEPRECATION")
    private suspend fun exportLegacyPre29(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isAudio: Boolean
    ): ExportedMedia {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        )
        val targetDir = File(baseDir, APP_FOLDER)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("No se pudo crear la carpeta de destino: ${targetDir.absolutePath}")
        }

        val targetFile = resolveUniqueFile(targetDir, displayName)
        sourceFile.inputStream().use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE)
            }
        }

        val scannedUri = scanFileBlocking(targetFile.absolutePath, mimeType)
            ?: FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                targetFile
            )

        return ExportedMedia(
            contentUri = scannedUri,
            displayName = targetFile.name,
            fileSizeBytes = targetFile.length(),
            mimeType = mimeType
        )
    }

    suspend fun exportImageToMediaStore(
        sourceFile: File,
        mimeType: String
    ): Result<ExportedMedia> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext Result.failure(IOException("La imagen temporal no existe o está vacía."))
        }

        val sanitizedName = sanitizeFileName(sourceFile.name)
        return@withContext try {
            val exported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val relativeDir = "${Environment.DIRECTORY_PICTURES}/$APP_FOLDER"
                val collectionUri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizedName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(collectionUri, values)
                    ?: throw IOException("No se pudo crear la entrada de imagen en MediaStore.")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(out, bufferSize = DEFAULT_BUFFER_SIZE)
                        }
                    } ?: throw IOException("No se pudo abrir el flujo de escritura de imagen.")

                    val publishValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, publishValues, null, null)
                } catch (t: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    throw t
                }

                ExportedMedia(
                    contentUri = itemUri,
                    displayName = sanitizedName,
                    fileSizeBytes = sourceFile.length(),
                    mimeType = mimeType
                )
            } else {
                @Suppress("DEPRECATION")
                val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val targetDir = File(baseDir, APP_FOLDER)
                if (!targetDir.exists() && !targetDir.mkdirs()) {
                    throw IOException("No se pudo crear la carpeta Pictures/VideoPlus.")
                }
                val targetFile = resolveUniqueFile(targetDir, sanitizedName)
                sourceFile.inputStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE)
                    }
                }
                val scannedUri = scanFileBlocking(targetFile.absolutePath, mimeType)
                    ?: FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        targetFile
                    )
                ExportedMedia(
                    contentUri = scannedUri,
                    displayName = targetFile.name,
                    fileSizeBytes = targetFile.length(),
                    mimeType = mimeType
                )
            }
            Result.success(exported)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun scanFileBlocking(path: String, mimeType: String): Uri? =
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(
                appContext,
                arrayOf(path),
                arrayOf(mimeType)
            ) { _, uri ->
                if (continuation.isActive) {
                    continuation.resume(uri)
                }
            }
        }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        val candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dotIndex = fileName.lastIndexOf('.')
        val base = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex) else ""
        var counter = 1
        while (true) {
            val next = File(dir, "${base}_$counter$ext")
            if (!next.exists()) return next
            counter++
        }
    }

    private fun sanitizeFileName(rawName: String): String {
        return rawName
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifEmpty { "videoplus_${System.currentTimeMillis()}.mp4" }
    }

    companion object {
        private const val APP_FOLDER = "VideoPlus"
    }
}
