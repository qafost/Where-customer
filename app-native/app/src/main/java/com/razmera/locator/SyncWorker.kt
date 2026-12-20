package com.razmera.locator

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.razmera.locator.data.Repo

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    /**
     * مفيش كتابة تلقائية خلاص. التطبيق بقى بيستبدل (تصدير/جلب) بضغطة صريحة من
     * صاحب التليفون، فالشغل في الخلفية مش بيمسك بيانات ولا بيرفعها لوحده.
     */
    override suspend fun doWork(): Result = Result.success()
}
