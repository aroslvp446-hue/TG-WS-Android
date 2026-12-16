package com.flowseal.tgwsproxy

import android.content.Context
import android.util.Log
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform

/**
 * Thin Kotlin wrapper around the [android_entry] Python module.
 *
 * Control calls (configure/start/stop) may block and must be made off the main
 * thread. Status calls are cheap but still perform a JNI round-trip.
 */
object PyBridge {
    private const val TAG = "PyBridge"

    @Synchronized
    fun ensureStarted(context: Context) {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context.applicationContext))
        }
    }

    private fun module(): PyObject = Python.getInstance().getModule("android_entry")

    /** Returns null on success, or an error message. Blocks until listening or timeout. */
    fun configureAndStart(secretHex: String, port: Int): String? {
        return try {
            val m = module()
            if (!m.callAttr("configure", secretHex, port).toBoolean()) {
                return m.callAttr("get_error").toString().ifEmpty { "configure failed" }
            }
            m.callAttr("start")
            val deadline = System.currentTimeMillis() + 8_000
            while (System.currentTimeMillis() < deadline) {
                if (m.callAttr("is_listening").toBoolean()) return null
                val err = m.callAttr("get_error").toString()
                if (err.isNotEmpty()) return err
                if (!m.callAttr("is_running").toBoolean()) {
                    val busy = m.callAttr("get_error").toString()
                    return busy.ifEmpty { "proxy stopped unexpectedly" }
                }
                Thread.sleep(150)
            }
            null
        } catch (t: Throwable) {
            Log.e(TAG, "configureAndStart failed", t)
            t.message ?: t.toString()
        }
    }

    fun stop() {
        try {
            module().callAttr("stop")
        } catch (t: Throwable) {
            Log.e(TAG, "stop failed", t)
        }
    }

    fun isRunning(): Boolean =
        try { module().callAttr("is_running").toBoolean() } catch (t: Throwable) { false }

    fun isListening(): Boolean =
        try { module().callAttr("is_listening").toBoolean() } catch (t: Throwable) { false }

    fun getError(): String =
        try { module().callAttr("get_error").toString() } catch (t: Throwable) { "" }

    fun getLogs(): String =
        try { module().callAttr("get_logs").toString() } catch (t: Throwable) { "" }
}
