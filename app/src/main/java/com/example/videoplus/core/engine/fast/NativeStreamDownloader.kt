package com.example.videoplus.core.engine.fast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Descargador HTTP nativo de alto rendimiento basado en `OkHttp` con buffer de 64 KB,
 * soporte de descarga paralela de audio + video y cancelación inmediata por `processId`.
 */
class NativeStreamDownloader {

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeCalls = ConcurrentHashMap<String, MutableList<Call>>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    fun cancel(processId: String) {
        cancelledIds.add(processId)
        activeCalls.remove(processId)?.forEach { call ->
            runCatching { call.cancel() }
        }
    }

    fun isCancelled(processId: String): Boolean = cancelledIds.contains(processId)

    fun clearCancellation(processId: String) {
        cancelledIds.remove(processId)
    }

    suspend fun downloadToFile(
        url: String,
        outputFile: File,
        processId: String,
        headers: Map<String, String> = emptyMap(),
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (isCancelled(processId)) {
            throw CancellationException("Descarga cancelada")
        }

        outputFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }

        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", DEFAULT_USER_AGENT)
        headers.forEach { (key, value) ->
            requestBuilder.header(key, value)
        }

        val call = okHttpClient.newCall(requestBuilder.build())
        registerCall(processId, call)

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} al descargar stream")
                }
                val body = response.body
                val totalBytes = body.contentLength()
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw IOException("El servidor devolvió HTML en lugar de multimedia")
                }

                var downloadedBytes = 0L
                val startNs = System.nanoTime()
                val buffer = ByteArray(BUFFER_SIZE)

                body.byteStream().use { input ->
                    BufferedOutputStream(FileOutputStream(outputFile), BUFFER_SIZE).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            if (isCancelled(processId)) {
                                throw CancellationException("Descarga cancelada")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0)
                                .coerceAtLeast(0.05)
                            val speedBps = (downloadedBytes / elapsedSec).toLong()
                            onProgress(downloadedBytes, totalBytes, speedBps)
                        }
                        output.flush()
                    }
                }

                if (downloadedBytes <= 0L) {
                    throw IOException("El stream descargado está vacío (0 B)")
                }
                downloadedBytes
            }
        } catch (e: IOException) {
            if (isCancelled(processId) || call.isCanceled()) {
                throw CancellationException("Descarga cancelada", e)
            }
            throw e
        } finally {
            unregisterCall(processId, call)
        }
    }

    suspend fun downloadPairParallel(
        firstUrl: String,
        firstFile: File,
        secondUrl: String,
        secondFile: File,
        processId: String,
        headers: Map<String, String> = emptyMap(),
        onCombinedProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit
    ) = coroutineScope {
        val bytesA = AtomicLong(0L)
        val totalA = AtomicLong(-1L)
        val bytesB = AtomicLong(0L)
        val totalB = AtomicLong(-1L)
        val speedA = AtomicLong(0L)
        val speedB = AtomicLong(0L)

        fun emitCombined() {
            val sumRead = bytesA.get() + bytesB.get()
            val tA = totalA.get()
            val tB = totalB.get()
            val combinedTotal = if (tA > 0L && tB > 0L) tA + tB else -1L
            onCombinedProgress(sumRead, combinedTotal, speedA.get() + speedB.get())
        }

        val firstJob = async(Dispatchers.IO) {
            downloadToFile(
                url = firstUrl,
                outputFile = firstFile,
                processId = processId,
                headers = headers
            ) { read, total, speed ->
                bytesA.set(read)
                if (total > 0L) totalA.set(total)
                speedA.set(speed)
                emitCombined()
            }
        }

        val secondJob = async(Dispatchers.IO) {
            downloadToFile(
                url = secondUrl,
                outputFile = secondFile,
                processId = processId,
                headers = headers
            ) { read, total, speed ->
                bytesB.set(read)
                if (total > 0L) totalB.set(total)
                speedB.set(speed)
                emitCombined()
            }
        }

        firstJob.await()
        secondJob.await()
    }

    private fun registerCall(processId: String, call: Call) {
        if (isCancelled(processId)) {
            call.cancel()
            throw CancellationException("Descarga cancelada")
        }
        val list = activeCalls.getOrPut(processId) { mutableListOf() }
        synchronized(list) {
            if (isCancelled(processId)) {
                call.cancel()
                throw CancellationException("Descarga cancelada")
            }
            list.add(call)
        }
    }

    private fun unregisterCall(processId: String, call: Call) {
        activeCalls[processId]?.let { list ->
            synchronized(list) {
                list.remove(call)
            }
        }
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
