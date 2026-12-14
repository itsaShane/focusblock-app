package com.focusblock.app

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only diagnostic log: app-private file plus logcat. The app has no
 * network permission, so nothing logged here ever leaves the device.
 *
 * [installCrashHandler] captures "keeps stopping" crashes with their full
 * stack trace into the log before delegating to the system handler.
 */
object AppLog {

    private const val TAG = "FocusBlock"
    private const val FILE_NAME = "focusblock.log"
    private const val MAX_BYTES = 256 * 1024

    @Volatile
    private var logFile: File? = null

    fun init(context: Context) {
        logFile = File(context.applicationContext.filesDir, FILE_NAME)
    }

    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            e("UNCAUGHT on thread ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun d(message: String) = write(Log.DEBUG, message, null)

    fun e(message: String, t: Throwable? = null) = write(Log.ERROR, message, t)

    @Synchronized
    private fun write(priority: Int, message: String, t: Throwable?) {
        val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val line = buildString {
            append(stamp).append(' ').append(message)
            if (t != null) append('\n').append(Log.getStackTraceString(t))
        }
        Log.println(priority, TAG, line)
        val file = logFile ?: return
        runCatching {
            if (file.exists() && file.length() > MAX_BYTES) {
                val bytes = file.readBytes()
                file.writeBytes(bytes.copyOfRange(bytes.size - MAX_BYTES / 2, bytes.size))
            }
            file.appendText(line + "\n")
        }
    }

    /** Tail of the log file, for the in-app viewer and clipboard export. */
    fun readTail(maxChars: Int = 20_000): String {
        val file = logFile ?: return ""
        return runCatching {
            val text = file.readBytes().decodeToString()
            if (text.length <= maxChars) text else "...\n" + text.takeLast(maxChars)
        }.getOrDefault("(log unreadable)")
    }
}
