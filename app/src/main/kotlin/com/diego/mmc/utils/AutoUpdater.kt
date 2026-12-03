/**
 * M Music v1.10: actualización automática.
 *
 * Cuando hay una versión nueva y la actualización automática está activa, la
 * aplicación descarga sola el APK (DownloadManager) y abre el instalador
 * del sistema, sin que Diego tenga que ir a Ajustes > Actualizador >
 * Buscar actualizaciones. Android pide una sola vez el permiso de
 * "instalar aplicaciones desconocidas" para M Music; después el instalador
 * se abre solo con el botón Instalar. No es una instalación silenciosa:
 * Android no deja instalar sin que el usuario pulse Instalar.
 */
package com.diego.mmc.utils

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import timber.log.Timber
import java.io.File

object AutoUpdater {
    private const val TAG = "AutoUpdate"

    /**
     * Descarga el APK de [downloadUrl] y abre el instalador cuando termina.
     * Devuelve true si se lanzó el instalador, false si falló la descarga.
     * El archivo se guarda como Eminem-Music-<version>.apk en la carpeta de
     * descargas propia de la aplicación.
     */
    suspend fun downloadAndInstall(
        context: Context,
        downloadUrl: String,
        versionName: String,
    ): Boolean {
        return try {
            val fileName = "Eminem-Music-$versionName.apk"
            val downloadsDir =
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "updates").apply { mkdirs() }
            val target = File(downloadsDir, fileName)
            if (target.exists()) target.delete()

            val request =
                DownloadManager.Request(Uri.parse(downloadUrl))
                    .setTitle("Eminem Music $versionName")
                    .setDescription("Descargando actualización de Eminem Music")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationUri(Uri.fromFile(target))
            val downloadManager =
                context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = downloadManager.enqueue(request)
            Timber.tag(TAG).i("Auto-update download started: $fileName (id=$downloadId)")

            // Esperar a que termine la descarga (sondeo cada 2 s, hasta 10 min).
            var status = DownloadManager.STATUS_PENDING
            var waitedMs = 0
            while (status != DownloadManager.STATUS_SUCCESSFUL &&
                status != DownloadManager.STATUS_FAILED &&
                waitedMs < 10 * 60 * 1000
            ) {
                delay(2000)
                waitedMs += 2000
                downloadManager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
                    if (cursor.moveToFirst()) {
                        status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    }
                }
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL || !target.exists()) {
                Timber.tag(TAG).w("Auto-update download failed (status=$status)")
                return false
            }
            Timber.tag(TAG).i("Auto-update download finished, opening installer")
            val uri =
                FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", target)
            val installIntent =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(installIntent)
            true
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Auto-update failed")
            false
        }
    }
}
