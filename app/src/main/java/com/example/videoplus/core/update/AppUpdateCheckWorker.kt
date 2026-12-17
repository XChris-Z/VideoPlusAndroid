package com.example.videoplus.core.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class AppUpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val manager = AppUpdateManager(applicationContext)
        return when (val outcome = manager.checkForUpdates(silent = true)) {
            is AppUpdateState.Available -> {
                AppUpdateNotificationHelper.notifyIfNewVersion(applicationContext, outcome.release)
                Result.success()
            }
            else -> Result.success()
        }
    }
}
