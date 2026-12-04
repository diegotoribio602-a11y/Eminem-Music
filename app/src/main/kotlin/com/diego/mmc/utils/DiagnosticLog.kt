package com.diego.mmc.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.diego.mmc.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * In-memory ring buffer of Timber log lines, plus export/share of the
 * playback diagnostic log. Used to find out why playback has no sound:
 * the buffer captures the InnerTube extractor lines (via the Timber
 * bridge in InnerTubeXPlayer) and the MusicService stream-resolution
 * lines, without ever storing full stream URLs.
 */
object DiagnosticLog {
    const val FILE_NAME = "Eminem-Music-registro.txt"
    private const val MAX_LINES = 500

    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private fun levelName(priority: Int): String =
        when (priority) {
            android.util.Log.VERBOSE -> "V"
            android.util.Log.DEBUG -> "D"
            android.util.Log.INFO -> "I"
            android.util.Log.WARN -> "W"
            android.util.Log.ERROR -> "E"
            android.util.Log.ASSERT -> "A"
            else -> "?"
        }

    fun append(priority: Int, tag: String?, message: String, t: Throwable?) {
        // SimpleDateFormat is not thread-safe: format inside the lock.
        val line =
            synchronized(lock) {
                "${timeFormat.format(Date())} ${levelName(priority)}/${tag ?: "?"}: $message"
            }
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(line)
            if (t != null) {
                val sw = StringWriter()
                t.printStackTrace(PrintWriter(sw))
                sw.toString().lines().forEach { traceLine ->
                    if (lines.size >= MAX_LINES) lines.removeFirst()
                    lines.addLast("    $traceLine")
                }
            }
        }
    }

    /** Timber tree that captures ALL Timber lines into the ring buffer. */
    class FileTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            append(priority, tag, message, t)
        }
    }

    fun text(): String {
        val header =
            buildString {
                appendLine("Eminem Music - registro de reproduccion")
                appendLine("App: ${BuildConfig.BASE_VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Paquete: com.diego.eminemmusic")
                appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Fecha: ${synchronized(dateFormat) { dateFormat.format(Date()) }}")
                appendLine("----------------------------------------")
            }
        val buffered =
            synchronized(lock) {
                lines.joinToString("\n")
            }
        return header + buffered + "\n"
    }

    /**
     * Writes the log to a cache file, then copies it into public Downloads
     * via MediaStore (no storage permission needed for your own file).
     * Any previous Downloads file with the same name is deleted first, so
     * there is exactly one stable file: Eminem-Music-registro.txt
     */
    fun saveToDownloads(context: Context): Result<Uri> {
        return try {
            val cacheFile = File(context.cacheDir, FILE_NAME)
            cacheFile.writeText(text())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection =
                    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

                // Delete any existing Downloads file with the same name first.
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                    arrayOf(FILE_NAME),
                    null,
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idColumn)
                        resolver.delete(
                            Uri.withAppendedPath(collection, id.toString()),
                            null,
                            null,
                        )
                    }
                }

                val values =
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                val destUri =
                    resolver.insert(collection, values)
                        ?: return Result.failure(IOException("Failed to create destination in MediaStore"))

                resolver.openOutputStream(destUri)?.use { out ->
                    cacheFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                } ?: return Result.failure(IOException("Failed to open output stream for MediaStore uri"))

                val complete = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(destUri, complete, null, null)

                Result.success(destUri)
            } else {
                Result.success(
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.FileProvider",
                        cacheFile,
                    ),
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Saves the log to Downloads and shares it with a chooser.
     * Runs on Dispatchers.IO; calls onDone(true) on success, onDone(false)
     * on any failure. Never logs or shares full stream URLs.
     */
    fun share(context: Context, onDone: (Boolean) -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            val ok =
                try {
                    saveToDownloads(context).getOrElse { throw it }
                    val cacheFile = File(context.cacheDir, FILE_NAME)
                    cacheFile.writeText(text())
                    val uri =
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.FileProvider",
                            cacheFile,
                        )
                    val shareIntent =
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "Registro de Eminem Music")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    withContext(Dispatchers.Main) {
                        context.startActivity(
                            Intent.createChooser(shareIntent, "Compartir registro").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                    true
                } catch (e: Exception) {
                    Timber.e(e, "DiagnosticLog.share failed")
                    false
                }
            withContext(Dispatchers.Main) { onDone(ok) }
        }
    }
}
