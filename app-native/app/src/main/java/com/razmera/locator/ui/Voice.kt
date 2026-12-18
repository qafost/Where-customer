package com.razmera.locator.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.razmera.locator.R

/**
 * Voice input that always opens the phone's own speech screen.
 *
 * The in-app SpeechRecognizer was silent on his phone (no Arabic offline pack, and Android 11+
 * package visibility hides the recognition service), so the primary path is now the system
 * RecognizerIntent dialog, which works on any phone with the Google app. Every failure is shown
 * to the user instead of doing nothing.
 */
@Composable
fun MicButton(onText: (String) -> Unit, onError: (String) -> Unit = {}, filled: Boolean = false) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var listening by remember { mutableStateOf(false) }
    val launcherHolder = remember { androidx.compose.runtime.mutableStateOf<((Intent) -> Unit)?>(null) }
    val hasRegistry = androidx.activity.compose.LocalActivityResultRegistryOwner.current != null

    fun fail(message: String) {
        listening = false
        onError(message)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    fun openSpeech() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم، وأنا هكتب اللي بتقوله")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            listening = true
            launcherHolder.value?.invoke(intent)
                ?: fail("مفيش تعرّف على الكلام على الموبايل ده — نزّل تطبيق Google")
        } catch (e: Exception) {
            fail("مفيش تعرّف على الكلام على الموبايل ده — نزّل تطبيق Google")
        }
    }

    var askPermission by remember { mutableStateOf<(() -> Unit)?>(null) }

    if (hasRegistry) {
        val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            listening = false
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (result.resultCode == Activity.RESULT_OK && !words.isNullOrBlank()) {
                onText(words)
            } else {
                fail("مسمعتش كلام واضح — جرّب تاني")
            }
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) openSpeech() else fail("من غير إذن المايك مفيش كتابة بالكلام")
        }
        androidx.compose.runtime.SideEffect {
            launcherHolder.value = { intent -> speech.launch(intent) }
            askPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) }
        }
    }

    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                when {
                    listening -> NotDoneRed
                    filled -> palette.ink
                    else -> palette.searchBg
                }
            )
            .clickable {
                val allowed = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (allowed) openSpeech()
                else askPermission?.invoke() ?: fail("مفيش صلاحية مايك في الشاشة دي")
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_mic),
            contentDescription = if (listening) "بيسمع" else "اكتب بالكلام",
            tint = if (listening || filled) Color.White else palette.ink,
            modifier = Modifier.size(20.dp)
        )
    }
}
