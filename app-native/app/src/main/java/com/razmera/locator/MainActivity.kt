package com.razmera.locator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.razmera.locator.data.Repo
import com.razmera.locator.ui.LocatorApp
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = Repo(applicationContext)
        scheduleSync()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkScheme() else lightScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) { LocatorApp(repo) }
            }
        }
    }

    private fun isSystemInDarkTheme(): Boolean {
        val mode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun lightScheme() = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF111111),
        onPrimary = androidx.compose.ui.graphics.Color.White,
        surface = androidx.compose.ui.graphics.Color.White,
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFF0F0F0),
        background = androidx.compose.ui.graphics.Color.White
    )

    private fun darkScheme() = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
        onPrimary = androidx.compose.ui.graphics.Color.Black,
        surface = androidx.compose.ui.graphics.Color(0xFF000000),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFF1C1C1C),
        background = androidx.compose.ui.graphics.Color.Black
    )

    private fun scheduleSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "store-sync", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }
}
