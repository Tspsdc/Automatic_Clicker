package com.example.autoclicker.util

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {

    private const val LOG_DIR = "logs"
    private const val LOG_FILE = "autoclicker.log"
    private const val MAX_LOG_SIZE = 5 * 1024 * 1024L // 5MB

    private var logFile: File? = null
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private val fileDateFormat = SimpleDateFormat("yyyyMMdd", Locale.getDefault())

    fun init(context: Context) {
        val logDir = File(context.filesDir, LOG_DIR)
        if (!logDir.exists()) {
            logDir.mkdirs()
        }
        logFile = File(logDir, LOG_FILE)
        info("AppLogger", "日志系统初始化完成，日志文件: ${logFile?.absolutePath}")
    }

    @JvmStatic
    fun debug(tag: String, message: String) {
        log(Level.DEBUG, tag, message, null)
    }

    @JvmStatic
    fun info(tag: String, message: String) {
        log(Level.INFO, tag, message, null)
    }

    @JvmStatic
    fun warn(tag: String, message: String) {
        log(Level.WARN, tag, message, null)
    }

    @JvmStatic
    fun error(tag: String, message: String, throwable: Throwable? = null) {
        log(Level.ERROR, tag, message, throwable)
    }

    @JvmStatic
    fun error(tag: String, throwable: Throwable) {
        log(Level.ERROR, tag, throwable.message ?: "异常", throwable)
    }

    @Synchronized
    private fun log(level: Level, tag: String, message: String, throwable: Throwable?) {
        val timestamp = dateFormat.format(Date())
        val threadName = Thread.currentThread().name
        val logLine = StringBuilder()
            .append(timestamp)
            .append(" [").append(level.name).append("]")
            .append(" [").append(threadName).append("]")
            .append(" [").append(tag).append("] ")
            .append(message)

        if (throwable != null) {
            logLine.append("\n").append(getStackTrace(throwable))
        }

        val line = logLine.toString()

        // Write to logcat
        when (level) {
            Level.VERBOSE -> Log.v(tag, message, throwable)
            Level.DEBUG -> Log.d(tag, message, throwable)
            Level.INFO -> Log.i(tag, message, throwable)
            Level.WARN -> Log.w(tag, message, throwable)
            Level.ERROR -> Log.e(tag, message, throwable)
        }

        // Write to file
        writeToFile(line)
    }

    private fun writeToFile(line: String) {
        try {
            val file = logFile ?: return
            checkRotate()
            FileWriter(file, true).use { writer ->
                writer.append(line).append("\n")
            }
        } catch (e: Exception) {
            Log.w("AppLogger", "写入日志文件失败", e)
        }
    }

    private fun checkRotate() {
        val file = logFile ?: return
        if (file.exists() && file.length() > MAX_LOG_SIZE) {
            val backupName = "autoclicker_${fileDateFormat.format(Date())}.log"
            val backupFile = File(file.parent, backupName)
            file.renameTo(backupFile)
            file.createNewFile()
            Log.i("AppLogger", "日志文件已轮转: $backupName")
        }
    }

    fun getLogFilePath(): String? = logFile?.absolutePath

    fun getLogContent(): String {
        return try {
            logFile?.readText() ?: "日志为空"
        } catch (e: Exception) {
            "读取日志失败: ${e.message}"
        }
    }

    fun getLogFiles(): List<File> {
        val logDir = logFile?.parentFile ?: return emptyList()
        return logDir.listFiles()
            ?.filter { it.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun clearLogs() {
        try {
            val logDir = logFile?.parentFile
            logDir?.listFiles()?.forEach { it.delete() }
            info("AppLogger", "日志已清空")
        } catch (e: Exception) {
            Log.w("AppLogger", "清空日志失败", e)
        }
    }

    private fun getStackTrace(throwable: Throwable): String {
        val sw = StringWriter()
        PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
        return sw.toString()
    }

    enum class Level {
        VERBOSE, DEBUG, INFO, WARN, ERROR
    }
}
