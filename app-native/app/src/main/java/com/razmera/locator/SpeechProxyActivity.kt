package com.razmera.locator

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent

/**
 * An invisible activity whose only job is to run the system speech dialog and hand the words
 * back to the overlay, because a service cannot wait for an activity result.
 */
class SpeechProxyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "قول اسم الزبونة")
        }
        runCatching { startActivityForResult(intent, 1) }.onFailure { finish() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val words = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (resultCode == RESULT_OK && !words.isNullOrBlank()) {
            sendBroadcast(Intent(RESULT_ACTION).setPackage(packageName).putExtra("text", words))
        }
        finish()
    }

    companion object {
        const val RESULT_ACTION = "com.razmera.locator.SPEECH_RESULT"
    }
}
