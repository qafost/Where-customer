package com.razmera.locator.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
 * Mic button that turns speech into text in the field it sits in. Uses Android's own
 * SpeechRecognizer in Egyptian Arabic, shows partial results while he talks, and leaves the
 * text editable. Nothing is recorded or stored — the words go straight into the input.
 */
@Composable
fun MicButton(onText: (String) -> Unit, onError: (String) -> Unit = {}, filled: Boolean = false) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var listening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val available = remember { runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false) }

    fun begin() {
        if (!available) {
            onError("الجهاز ده مافيهوش تعرّف على الكلام")
            return
        }
        val engine = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                listening = false
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "مسمعتش كلام واضح — جرّب تاني"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "مفيش كلام — دوس المايك واتكلم"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "محتاج نت للتعرّف على الكلام في الجهاز ده"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "إذن المايك مرفوض"
                        else -> "التعرّف على الكلام وقف — جرّب تاني"
                    }
                )
            }
            override fun onResults(results: Bundle?) {
                listening = false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        engine.startListening(intent)
        listening = true
    }

    // Screens rendered off-device (screenshot tests) have no activity-result registry, so the
    // permission launcher is only created when there is one to attach it to.
    var askPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (androidx.activity.compose.LocalActivityResultRegistryOwner.current != null) {
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) begin() else onError("من غير إذن المايك مفيش كتابة بالكلام")
        }
        androidx.compose.runtime.SideEffect {
            askPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recognizer?.destroy()
            recognizer = null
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
                if (listening) {
                    recognizer?.stopListening()
                    listening = false
                } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    begin()
                } else {
                    askPermission?.invoke() ?: onError("مفيش صلاحية مايك في الشاشة دي")
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_mic),
            contentDescription = if (listening) "اقفل المايك" else "اكتب بالكلام",
            tint = if (listening || filled) Color.White else palette.ink,
            modifier = Modifier.size(20.dp)
        )
    }
}
