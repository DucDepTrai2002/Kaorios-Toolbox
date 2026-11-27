package com.kousei.kaorios.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class ToolboxManualSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = IntegrityDataAutoSync.executeManualSync(applicationContext)
        return when (result) {
            is ToolboxSyncResult.Success -> Result.success()
            is ToolboxSyncResult.Failure -> Result.failure()
        }
    }
}
