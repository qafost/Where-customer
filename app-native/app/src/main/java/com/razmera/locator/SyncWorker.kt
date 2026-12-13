package com.razmera.locator

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.razmera.locator.data.Repo

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            Repo(applicationContext).sync()
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
