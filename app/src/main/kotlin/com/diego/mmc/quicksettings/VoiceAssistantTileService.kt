/**
 * M Music v1.10 (#100): el asistente también funciona sin abrir la
 * aplicación. Este mosaico de ajustes rápidos abre el asistente por
 * voz y empieza a escuchar directamente, sin pasar por la pantalla
 * principal.
 */
package com.diego.mmc.quicksettings

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.diego.mmc.MainActivity
import com.diego.mmc.R

class VoiceAssistantTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            icon = Icon.createWithResource(this@VoiceAssistantTileService, R.drawable.mic)
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val launchIntent =
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_VOICE_ASSISTANT
                putExtra(MainActivity.EXTRA_AUTO_START_VOICE_ASSISTANT, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent =
                PendingIntent.getActivity(
                    this,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
    }
}
