package com.razmera.locator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.razmera.locator.data.Repo
import com.razmera.locator.ui.LocatorApp
import com.razmera.locator.ui.LocatorTheme
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = Repo(applicationContext)
        scheduleSync()
        setContent {
            LocatorTheme(dark = isSystemInDarkTheme()) {
                Surface(modifier = Modifier.fillMaxSize()) { LocatorApp(repo) }
            }
        }
    }

    private fun scheduleSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "store-sync", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }
}
