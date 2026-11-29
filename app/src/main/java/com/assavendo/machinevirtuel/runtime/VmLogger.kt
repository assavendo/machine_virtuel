package com.assavendo.machinevirtuel.runtime

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream

enum class LogLevel { ERROR, WARN, INFO, DEBUG, TRACE }

class VmLogger(private val context: Context, private val vmId: String) {
    private val file = File(context.filesDir, "vms/" + vmId + "/runtime.log")

    @Synchronized
    fun log(level: LogLevel, message: String, throwable: Throwable? = null) {
        file.parentFile?.mkdirs()
        val safeMessage = VmLogPolicy.sanitize(message)
        val safeThrowable = throwable?.let {
            VmLogPolicy.sanitize(it::class.java.simpleName + ": " + (it.message ?: ""))
        }
        val line = buildString {
            append(System.currentTimeMillis())
            append(" [").append(level.name).append("] ")
            append(safeMessage)
            safeThrowable?.let { append(" | ").append(it) }
            append('\n')
        }
        val bytes = line.toByteArray(Charsets.UTF_8)
        runCatching {
            if (file.length() + bytes.size > VmLogPolicy.MAX_LOG_BYTES) rotate()
            FileOutputStream(file, true).buffered(16 * 1024).use { output -> output.write(bytes) }
        }
        when (level) {
            LogLevel.ERROR -> Log.e("PhoenixVM/" + vmId.take(8), safeMessage, throwable)
            LogLevel.WARN -> Log.w("PhoenixVM/" + vmId.take(8), safeMessage, throwable)
            LogLevel.INFO -> Log.i("PhoenixVM/" + vmId.take(8), safeMessage)
            LogLevel.DEBUG, LogLevel.TRACE -> Log.d("PhoenixVM/" + vmId.take(8), safeMessage)
        }
    }

    fun error(message: String, t: Throwable? = null) = log(LogLevel.ERROR, message, t)
    fun warn(message: String) = log(LogLevel.WARN, message)
    fun info(message: String) = log(LogLevel.INFO, message)
    fun debug(message: String) = log(LogLevel.DEBUG, message)
    fun trace(message: String) = log(LogLevel.TRACE, message)

    fun readLast(maxBytes: Int = 256 * 1024): String {
        require(maxBytes > 0) { "maxBytes must be positive" }
        if (!file.isFile) return ""
        val text = file.readText()
        return if (text.length <= maxBytes) text else text.takeLast(maxBytes)
    }

    private fun rotate() {
        val oldest = File(file.parentFile, file.name + "." + VmLogPolicy.MAX_ROTATED_FILES)
        oldest.delete()
        for (index in VmLogPolicy.MAX_ROTATED_FILES - 1 downTo 1) {
            val source = File(file.parentFile, file.name + "." + index)
            val target = File(file.parentFile, file.name + "." + (index + 1))
            if (source.exists()) check(source.renameTo(target)) { "Impossible de faire tourner le journal VM." }
        }
        if (file.exists()) check(file.renameTo(File(file.parentFile, file.name + ".1"))) {
            "Impossible de faire tourner le journal VM."
        }
    }
}
