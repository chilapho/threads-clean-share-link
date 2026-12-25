package com.chilapho.threadscleanlink

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

class ShareHandlerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = extractSharedText(intent)
        val mainHandler = Handler(Looper.getMainLooper())
        val executor = Executors.newSingleThreadExecutor()

        executor.execute {
            val outcome = ThreadsUrlCleaner.resolveAndClean(sharedText)
            mainHandler.post {
                val url = outcome.url
                if (url != null) {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Threads link", url))
                }

                val message = when (outcome.status) {
                    ThreadsUrlCleaner.Status.CLEANED,
                    ThreadsUrlCleaner.Status.ALREADY_CLEAN -> "Clean Threads link copied"
                    ThreadsUrlCleaner.Status.FALLBACK_ORIGINAL -> "Could not resolve share link; copied original"
                    ThreadsUrlCleaner.Status.NOT_THREADS_LINK -> "No Threads link found"
                }

                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                if (!isFinishing && !isDestroyed) {
                    finish()
                }
            }
        }
        executor.shutdown()
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null
        val extraText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!extraText.isNullOrBlank()) return extraText

        val clipData = intent.clipData ?: return null
        if (clipData.itemCount > 0) {
            return clipData.getItemAt(0).coerceToText(this)?.toString()
        }
        return null
    }
}
