package com.diego.mmc.utils

import android.content.Context
import com.diego.mmc.db.InternalDatabase
import com.diego.mmc.db.MusicDatabase
import com.diego.mmc.extensions.div
import com.diego.mmc.extensions.zipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.zip.ZipEntry

/**
 * M Music v1.9 (#73): escribe el mismo respaldo que "Crear respaldo"
 * (ajustes + alias de artistas + base de datos con su WAL/SHM) en
 * cualquier OutputStream, para poder guardarlo automáticamente sin
 * pedirle al usuario que elija dónde.
 */
object BackupWriter {
    const val SETTINGS_FILENAME = "settings.preferences_pb"

    fun writeBackup(context: Context, database: MusicDatabase, output: OutputStream) {
        output.buffered().zipOutputStream().use { outputStream ->
            (context.filesDir / "datastore" / SETTINGS_FILENAME).inputStream().buffered()
                .use { inputStream ->
                    outputStream.putNextEntry(ZipEntry(SETTINGS_FILENAME))
                    inputStream.copyTo(outputStream)
                }
            outputStream.putNextEntry(ZipEntry(ArtistNameAliases.BACKUP_FILENAME))
            outputStream.write(ArtistNameAliases.serialize().encodeToByteArray())
            runBlocking(Dispatchers.IO) {
                database.checkpoint()
            }
            val dbPath = database.openHelper.writableDatabase.path
            if (dbPath != null) {
                FileInputStream(dbPath).use { inputStream ->
                    outputStream.putNextEntry(ZipEntry(InternalDatabase.DB_NAME))
                    inputStream.copyTo(outputStream)
                }
                val walFile = File("$dbPath-wal")
                if (walFile.exists()) {
                    FileInputStream(walFile).use { inputStream ->
                        outputStream.putNextEntry(ZipEntry("${InternalDatabase.DB_NAME}-wal"))
                        inputStream.copyTo(outputStream)
                    }
                }
                val shmFile = File("$dbPath-shm")
                if (shmFile.exists()) {
                    FileInputStream(shmFile).use { inputStream ->
                        outputStream.putNextEntry(ZipEntry("${InternalDatabase.DB_NAME}-shm"))
                        inputStream.copyTo(outputStream)
                    }
                }
            }
        }
    }
}
