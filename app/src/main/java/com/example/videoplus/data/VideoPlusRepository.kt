package com.example.videoplus.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

private val Context.videoPlusDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "videoplus_store"
)

class VideoPlusRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.videoPlusDataStore

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val historyFlow: Flow<List<DownloadHistoryItem>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val raw = prefs[KEY_HISTORY_JSON].orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching {
                    json.decodeFromString<List<DownloadHistoryItem>>(raw)
                        .sortedByDescending { it.createdAtMillis }
                }.getOrDefault(emptyList())
            }
        }

    val preferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val autoShare = prefs[KEY_AUTO_DOWNLOAD_SHARE]
                ?: prefs[KEY_LEGACY_AUTO_DOWNLOAD_TIKTOK]
                ?: false
            val autoLoadPreview = prefs[KEY_AUTO_LOAD_PREVIEW] ?: true
            val formatName = prefs[KEY_LAST_FORMAT] ?: DownloadFormat.VIDEO.name
            val qualityName = prefs[KEY_LAST_QUALITY] ?: DownloadQuality.MAX.name
            val wifiOnly = prefs[KEY_WIFI_ONLY] ?: false
            val autoUpdate = prefs[KEY_AUTO_UPDATE_ENGINE] ?: true
            val lastAutoUpdateMs = prefs[KEY_LAST_AUTO_UPDATE_MS] ?: 0L
            val lastNotifiedAppVer = prefs[KEY_LAST_NOTIFIED_APP_VERSION]

            val format = runCatching { DownloadFormat.valueOf(formatName) }
                .getOrDefault(DownloadFormat.VIDEO)
            val quality = runCatching { DownloadQuality.valueOf(qualityName) }
                .getOrDefault(DownloadQuality.MAX)

            UserPreferences(
                autoDownloadOnShare = autoShare,
                autoLoadPreview = autoLoadPreview,
                lastFormat = format,
                lastQuality = quality,
                wifiOnlyDownloads = wifiOnly,
                autoUpdateEngine = autoUpdate,
                lastEngineAutoUpdateMs = lastAutoUpdateMs,
                lastNotifiedAppVersion = lastNotifiedAppVer
            )
        }

    suspend fun addHistoryItem(item: DownloadHistoryItem) {
        dataStore.edit { prefs ->
            val current = decodeHistory(prefs[KEY_HISTORY_JSON])
            val updated = (listOf(item) + current.filterNot { it.id == item.id })
                .take(MAX_HISTORY_ITEMS)
            prefs[KEY_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun updateHistoryItemRepair(
        id: String,
        title: String? = null,
        formatLabel: String? = null,
        fileName: String? = null,
        localThumbnailPath: String? = null
    ) {
        dataStore.edit { prefs ->
            val current = decodeHistory(prefs[KEY_HISTORY_JSON])
            var changed = false
            val updated = current.map { item ->
                if (item.id == id) {
                    val nextTitle = title?.takeIf { it.isNotBlank() } ?: item.title
                    val nextFormat = formatLabel?.takeIf { it.isNotBlank() } ?: item.formatLabel
                    val nextFileName = fileName?.takeIf { it.isNotBlank() } ?: item.fileName
                    val nextThumb = localThumbnailPath?.takeIf { it.isNotBlank() } ?: item.localThumbnailPath
                    if (nextTitle != item.title ||
                        nextFormat != item.formatLabel ||
                        nextFileName != item.fileName ||
                        nextThumb != item.localThumbnailPath
                    ) {
                        changed = true
                        item.copy(
                            title = nextTitle,
                            formatLabel = nextFormat,
                            fileName = nextFileName,
                            localThumbnailPath = nextThumb
                        )
                    } else {
                        item
                    }
                } else {
                    item
                }
            }
            if (changed) {
                prefs[KEY_HISTORY_JSON] = json.encodeToString(updated)
            }
        }
    }

    suspend fun removeHistoryItem(id: String) {
        var removedThumbPath: String? = null
        dataStore.edit { prefs ->
            val current = decodeHistory(prefs[KEY_HISTORY_JSON])
            removedThumbPath = current.firstOrNull { it.id == id }?.localThumbnailPath
            val updated = current.filterNot { it.id == id }
            prefs[KEY_HISTORY_JSON] = json.encodeToString(updated)
        }
        withContext(Dispatchers.IO) {
            ThumbnailManager(appContext).deleteThumbnail(id, removedThumbPath)
        }
    }

    suspend fun clearHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_HISTORY_JSON)
        }
        withContext(Dispatchers.IO) {
            ThumbnailManager(appContext).clearAllThumbnails()
        }
    }

    suspend fun setAutoDownloadOnShare(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_DOWNLOAD_SHARE] = enabled
            prefs.remove(KEY_LEGACY_AUTO_DOWNLOAD_TIKTOK)
        }
    }

    suspend fun setAutoLoadPreview(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_LOAD_PREVIEW] = enabled
        }
    }

    suspend fun setLastFormatAndQuality(format: DownloadFormat, quality: DownloadQuality) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_FORMAT] = format.name
            prefs[KEY_LAST_QUALITY] = quality.name
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_WIFI_ONLY] = enabled
        }
    }

    suspend fun setAutoUpdateEngine(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AUTO_UPDATE_ENGINE] = enabled
        }
    }

    suspend fun setLastEngineAutoUpdateMs(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_AUTO_UPDATE_MS] = timestampMs
        }
    }

    suspend fun getLastNotifiedAppVersion(): String? {
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .firstOrNull()
            ?.get(KEY_LAST_NOTIFIED_APP_VERSION)
    }

    suspend fun setLastNotifiedAppVersion(version: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_NOTIFIED_APP_VERSION] = version
        }
    }

    suspend fun getTempCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        calculateDirectorySize(appContext.cacheDir)
    }

    suspend fun clearTempCache(): Long = withContext(Dispatchers.IO) {
        appContext.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        calculateDirectorySize(appContext.cacheDir)
    }

    private fun calculateDirectorySize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { calculateDirectorySize(it) } ?: 0L
    }

    private fun decodeHistory(raw: String?): List<DownloadHistoryItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<DownloadHistoryItem>>(raw) }
            .getOrDefault(emptyList())
    }

    companion object {
        private val KEY_HISTORY_JSON = stringPreferencesKey("history_items_json")
        private val KEY_AUTO_DOWNLOAD_SHARE = booleanPreferencesKey("auto_download_on_share")
        private val KEY_LEGACY_AUTO_DOWNLOAD_TIKTOK = booleanPreferencesKey("auto_download_tiktok_share")
        private val KEY_AUTO_LOAD_PREVIEW = booleanPreferencesKey("auto_load_preview")
        private val KEY_LAST_FORMAT = stringPreferencesKey("last_format")
        private val KEY_LAST_QUALITY = stringPreferencesKey("last_quality")
        private val KEY_WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        private val KEY_AUTO_UPDATE_ENGINE = booleanPreferencesKey("auto_update_engine")
        private val KEY_LAST_AUTO_UPDATE_MS = longPreferencesKey("last_engine_auto_update_ms")
        private val KEY_LAST_NOTIFIED_APP_VERSION = stringPreferencesKey("last_notified_app_version")
        private const val MAX_HISTORY_ITEMS = 100

        @Volatile
        private var instance: VideoPlusRepository? = null

        fun getInstance(context: Context): VideoPlusRepository {
            return instance ?: synchronized(this) {
                instance ?: VideoPlusRepository(context).also { instance = it }
            }
        }
    }
}
