package com.flowseal.tgwsproxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import java.util.concurrent.Executors

class ProxyService : Service() {

    companion object {
        const val ACTION_START = "com.flowseal.tgwsproxy.action.START"
        const val ACTION_STOP = "com.flowseal.tgwsproxy.action.STOP"
        const val EXTRA_PORT = "port"
        const val EXTRA_SECRET = "secret"

        private const val CHANNEL_ID = "proxy"
        private const val NOTIF_ID = 1
        private const val TAG = "ProxyService"
    }

    private val exec = Executors.newSingleThreadExecutor()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        PyBridge.ensureStarted(applicationContext)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val port = intent.getIntExtra(EXTRA_PORT, 1443)
                val secret = intent.getStringExtra(EXTRA_SECRET).orEmpty()
                startForeground(NOTIF_ID, buildNotification(getString(R.string.notif_starting)))
                acquireWakeLock()
                exec.execute {
                    val error = PyBridge.configureAndStart(secret, port)
                    val text = if (error == null) {
                        getString(R.string.notif_running, port)
                    } else {
                        Log.e(TAG, "start failed: $error")
                        releaseWakeLock()
                        getString(R.string.notif_error)
                    }
                    updateNotification(text)
                }
                return START_NOT_STICKY
            }

            ACTION_STOP -> {
                startForeground(NOTIF_ID, buildNotification(getString(R.string.notif_stopping)))
                exec.execute {
                    PyBridge.stop()
                    releaseWakeLock()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        exec.execute { PyBridge.stop() }
        exec.shutdown()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            description = getString(R.string.notif_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getForegroundService(
            this, 1,
            Intent(this, ProxyService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_stat_proxy),
            getString(R.string.stop),
            stopIntent
        ).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_proxy)
            .setColor(getColor(R.color.brand))
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openIntent)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(stopAction)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    private fun acquireWakeLock() {
        if (wakeLock != null) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tgwsproxy:proxy").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }
}
