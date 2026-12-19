package com.razmera.locator

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.razmera.locator.data.Repo
import com.razmera.locator.ui.LocalPalette
import com.razmera.locator.ui.LocatorApp
import com.razmera.locator.ui.LocatorTheme
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private var sharedText by mutableStateOf<String?>(null)
    private var focusSearch by mutableStateOf(false)
    private var openPerson by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    /** A message shared from WhatsApp, or the widget / shortcut asking for the search box. */
    private fun read(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) {
                sharedText = text
                return
            }
        }
        if (intent.getStringExtra("focus") == "search") focusSearch = true
        intent.getStringExtra("person")?.let { openPerson = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        val repo = Repo(applicationContext)
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)

        scheduleSync()
        setContent {
            // 3.6 turns the stale-name alert on by default (7 days) once.
            LaunchedEffect(Unit) {
                if (!prefs.getBoolean("staleDefault", false)) {
                    prefs.edit().putBoolean("staleDefault", true).apply()
                    if (repo.ensureSettings().staleDays == 0) repo.setStaleDays(7)
                }
            }
            // Light is the default; the header toggle remembers the choice.
            var dark by remember { mutableStateOf(prefs.getString("theme", "light") == "dark") }
            LocatorTheme(dark = dark) {
                Surface(modifier = Modifier.fillMaxSize(), color = LocalPalette.current.bg) {
                    LocatorApp(
                        repo = repo,
                        dark = dark,
                        sharedText = sharedText,
                        onSharedHandled = { sharedText = null },
                        autoFocusSearch = focusSearch,
                        onFocusHandled = { focusSearch = false },
                        openPersonId = openPerson,
                        onPersonHandled = { openPerson = null },
                        onToggleTheme = {
                            dark = !dark
                            prefs.edit().putString("theme", if (dark) "dark" else "light").apply()
                        }
                    )
                }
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
