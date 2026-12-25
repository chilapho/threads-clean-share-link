package com.chilapho.threadscleanlink

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var cleanButton: Button
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(24)
        val gap = dp(16)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        }

        val instructions = TextView(this).apply {
            text = "In the Threads app, tap Share \u2192 More / Share via \u2192 Clean Threads Link.\n\n" +
                "It resolves shortened /share/ links, removes xmt and slof tracking parameters, " +
                "and copies the clean post URL straight to your clipboard."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, gap, 0, gap)
        }

        cleanButton = Button(this).apply {
            text = "Clean Link from Clipboard"
            setOnClickListener { cleanFromClipboard() }
        }

        statusText = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextIsSelectable(true)
            setPadding(0, gap, 0, 0)
        }

        container.addView(title)
        container.addView(instructions)
        container.addView(cleanButton)
        container.addView(statusText)

        val scrollView = ScrollView(this).apply {
            addView(container)
        }
        setContentView(scrollView)
    }

    private fun cleanFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        val rawText = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()
        } else {
            null
        }

        if (rawText.isNullOrBlank()) {
            statusText.text = "Clipboard is empty."
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            return
        }

        cleanButton.isEnabled = false
        statusText.text = "Resolving link\u2026"

        val executor = Executors.newSingleThreadExecutor()
        executor.execute {
            val outcome = ThreadsUrlCleaner.resolveAndClean(rawText)
            mainHandler.post {
                cleanButton.isEnabled = true

                val url = outcome.url
                if (url != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Threads link", url))
                }

                val summary = when (outcome.status) {
                    ThreadsUrlCleaner.Status.CLEANED,
                    ThreadsUrlCleaner.Status.ALREADY_CLEAN -> "Clean Threads link copied"
                    ThreadsUrlCleaner.Status.FALLBACK_ORIGINAL -> "Could not resolve share link; copied original"
                    ThreadsUrlCleaner.Status.NOT_THREADS_LINK -> "No Threads link found"
                }

                statusText.text = if (url != null) "$summary:\n$url" else summary
                Toast.makeText(applicationContext, summary, Toast.LENGTH_SHORT).show()
            }
        }
        executor.shutdown()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
