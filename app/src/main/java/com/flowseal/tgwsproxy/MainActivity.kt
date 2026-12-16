package com.flowseal.tgwsproxy

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.security.SecureRandom
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS = "tgwsproxy"
        private const val PREF_PORT = "port"
        private const val PREF_SECRET = "secret"
        private const val REQ_NOTIFICATIONS = 1
        private const val DEFAULT_PORT = 1443
    }

    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var detailText: TextView
    private lateinit var logsText: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var portInput: EditText
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var openButton: Button
    private lateinit var copyButton: Button

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private val pollTask = object : Runnable {
        override fun run() {
            io.execute {
                val running = PyBridge.isRunning()
                val listening = PyBridge.isListening()
                val error = PyBridge.getError()
                val logs = PyBridge.getLogs()
                uiHandler.post { render(running, listening, error, logs) }
            }
            uiHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusDot = findViewById(R.id.statusDot)
        statusText = findViewById(R.id.statusText)
        detailText = findViewById(R.id.detailText)
        logsText = findViewById(R.id.logsText)
        logScroll = findViewById(R.id.logScroll)
        portInput = findViewById(R.id.portInput)
        startButton = findViewById(R.id.startButton)
        stopButton = findViewById(R.id.stopButton)
        openButton = findViewById(R.id.openButton)
        copyButton = findViewById(R.id.copyButton)

        val savedPort = prefs.getInt(PREF_PORT, DEFAULT_PORT)
        portInput.setText(savedPort.toString())
        getOrCreateSecret()

        portInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val p = s?.toString()?.toIntOrNull()
                if (p != null && p in 1..65535) {
                    prefs.edit().putInt(PREF_PORT, p).apply()
                    if (!isFinishing && !isDestroyed) detailText.text = buildLink()
                }
            }
        })

        startButton.setOnClickListener { startProxy() }
        stopButton.setOnClickListener { stopProxy() }
        openButton.setOnClickListener { openInTelegram() }
        copyButton.setOnClickListener { copyLink() }

        statusText.text = getString(R.string.status_stopped)
        tintStatus(R.color.on_surface_variant)
        detailText.text = buildLink()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(pollTask)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(pollTask)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        io.shutdown()
        super.onDestroy()
    }

    private fun startProxy() {
        val port = portInput.text.toString().toIntOrNull()
        if (port == null || port !in 1..65535) {
            toast(getString(R.string.invalid_port))
            return
        }
        prefs.edit().putInt(PREF_PORT, port).apply()
        maybeRequestNotificationPermission()

        val intent = Intent(this, ProxyService::class.java).apply {
            action = ProxyService.ACTION_START
            putExtra(ProxyService.EXTRA_PORT, port)
            putExtra(ProxyService.EXTRA_SECRET, getOrCreateSecret())
        }
        startForegroundService(intent)
        statusText.text = getString(R.string.status_starting)
        tintStatus(R.color.brand)
    }

    private fun stopProxy() {
        val intent = Intent(this, ProxyService::class.java).setAction(ProxyService.ACTION_STOP)
        startService(intent)
        statusText.text = getString(R.string.status_stopped)
        tintStatus(R.color.on_surface_variant)
    }

    private fun openInTelegram() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(buildLink()))
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast(getString(R.string.telegram_not_found))
        }
    }

    private fun copyLink() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("tg://proxy", buildLink()))
        toast(getString(R.string.link_copied))
    }

    private fun render(running: Boolean, listening: Boolean, error: String, logs: String) {
        if (isFinishing || isDestroyed) return
        val port = prefs.getInt(PREF_PORT, DEFAULT_PORT)
        val status = when {
            running && listening -> getString(R.string.status_listening, port)
            running -> getString(R.string.status_starting)
            error.isNotEmpty() -> getString(R.string.status_error)
            else -> getString(R.string.status_stopped)
        }
        val colorRes = when {
            running && listening -> R.color.success
            running -> R.color.brand
            error.isNotEmpty() -> R.color.error
            else -> R.color.on_surface_variant
        }
        if (statusText.text.toString() != status) statusText.text = status
        tintStatus(colorRes)
        detailText.text = buildLink()
        if (startButton.isEnabled == running) startButton.isEnabled = !running
        if (stopButton.isEnabled != running) stopButton.isEnabled = running
        if (portInput.isEnabled == running) portInput.isEnabled = !running

        val newLogs = if (logs.isBlank()) {
            getString(R.string.logs_empty)
        } else {
            val lines = logs.trimEnd().split('\n')
            if (lines.size > 80) lines.takeLast(80).joinToString("\n") else lines.joinToString("\n")
        }
        if (logsText.text.toString() != newLogs) {
            logsText.text = newLogs
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun tintStatus(colorRes: Int) {
        val color = getColor(colorRes)
        statusText.setTextColor(color)
        statusDot.backgroundTintList = ColorStateList.valueOf(color)
    }

    private fun buildLink(): String {
        val port = prefs.getInt(PREF_PORT, portInput.text.toString().toIntOrNull() ?: DEFAULT_PORT)
        return "tg://proxy?server=127.0.0.1&port=$port&secret=dd${getOrCreateSecret()}"
    }

    private fun getOrCreateSecret(): String {
        val existing = prefs.getString(PREF_SECRET, null)
        if (existing != null && existing.length == 32 && existing.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            return existing
        }
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val secret = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(PREF_SECRET, secret).apply()
        return secret
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
