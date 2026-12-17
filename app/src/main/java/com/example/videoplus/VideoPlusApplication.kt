package com.example.videoplus

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import com.example.videoplus.core.update.AppUpdateCheckWorker
import com.example.videoplus.core.update.AppUpdateNotificationHelper
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Estado de inicialización del motor nativo (Python/yt-dlp, FFmpeg y Aria2c).
 */
sealed interface EngineInitState {
    data object Initializing : EngineInitState
    data object Ready : EngineInitState
    data class Error(val message: String, val cause: Throwable? = null) : EngineInitState
}

/**
 * Application de VideoPlus.
 * Inicializa `youtubedl-android`, `FFmpeg` y `Aria2c` de forma asíncrona en [Dispatchers.IO]
 * para no bloquear el hilo principal durante el arranque en frío.
 */
class VideoPlusApplication : Application(), SingletonImageLoader.Factory {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initDeferred = CompletableDeferred<Boolean>()

    private val _engineInitState = MutableStateFlow<EngineInitState>(EngineInitState.Initializing)
    val engineInitState: StateFlow<EngineInitState> = _engineInitState.asStateFlow()

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        AppUpdateNotificationHelper.ensureChannel(this)
        schedulePeriodicAppUpdateCheck()
        initializeEngineAsync()
    }

    private fun schedulePeriodicAppUpdateCheck() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        runCatching {
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                UPDATE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    private fun initializeEngineAsync() {
        applicationScope.launch {
            try {
                YoutubeDL.getInstance().init(this@VideoPlusApplication)
                FFmpeg.getInstance().init(this@VideoPlusApplication)
                Aria2c.getInstance().init(this@VideoPlusApplication)

                _engineInitState.value = EngineInitState.Ready
                initDeferred.complete(true)
                Log.i(TAG, "VideoPlus engine initialized successfully (yt-dlp + FFmpeg + Aria2c)")
            } catch (t: Throwable) {
                val errorMessage = t.localizedMessage ?: "Error al inicializar el motor yt-dlp"
                _engineInitState.value = EngineInitState.Error(errorMessage, t)
                initDeferred.complete(false)
                Log.e(TAG, "Failed to initialize VideoPlus engine", t)
            }
        }
    }

    /**
     * Permite que el ViewModel o el ForegroundService esperen de forma segura a que el motor
     * termine su inicialización asíncrona (útil cuando la app se abre vía Share Intent).
     */
    suspend fun awaitEngineReady(): Boolean = initDeferred.await()

    companion object {
        private const val TAG = "VideoPlusApplication"
        private const val UPDATE_WORK_NAME = "videoplus_periodic_update_check"
    }
}
