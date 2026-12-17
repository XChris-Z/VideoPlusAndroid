package com.example.videoplus.core.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.videoplus.MainActivity
import com.example.videoplus.R
import com.example.videoplus.data.VideoPlusRepository

object AppUpdateNotificationHelper {

    const val CHANNEL_ID = "videoplus_updates_quiet"
    private const val CHANNEL_NAME = "Actualizaciones de VideoPlus"
    private const val NOTIFICATION_ID = 4102
    private const val VIDEOPLUS_ACCENT_COLOR = 0xFF8B2CF5.toInt()
    const val EXTRA_OPEN_UPDATE_SHEET = "extra_open_update_sheet"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Avisos silenciosos cuando hay una nueva versión oficial de VideoPlus en GitHub Releases"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    suspend fun notifyIfNewVersion(context: Context, release: AppUpdateRelease): Boolean {
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val repository = VideoPlusRepository.getInstance(context)
        val lastNotified = repository.getLastNotifiedAppVersion()
        if (lastNotified == release.versionName) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE_SHEET, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setColor(VIDEOPLUS_ACCENT_COLOR)
            .setContentTitle("VideoPlus v${release.versionName} disponible")
            .setContentText("Toca para ver novedades y actualizar")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Ver novedades", pendingIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            repository.setLastNotifiedAppVersion(release.versionName)
            true
        }.getOrDefault(false)
    }
}
