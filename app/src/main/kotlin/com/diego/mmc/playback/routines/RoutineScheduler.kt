/**
 * M Music v1.10 (#101–#105): programa las rutinas con AlarmManager.
 *
 * Cada rutina activada se programa a su hora en los días elegidos. Al
 * sonar, el receptor despierta el servicio, que ejecuta la acción, y la
 * rutina se vuelve a programar para el día siguiente. Si el teléfono no
 * permite alarmas exactas (Android 12+), se usa una alarma inexacta.
 */
package com.diego.mmc.playback.routines

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.diego.mmc.playback.MusicService
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

object RoutineScheduler {
    fun scheduleFromPreferences(context: Context) {
        val routines = RoutineStore.loadRoutinesBlocking(context)
        scheduleAll(context, routines)
    }

    fun scheduleAll(context: Context, routines: List<Routine>) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val knownIds = (RoutineStore.loadRoutinesBlocking(context).map { it.id } + routines.map { it.id }).distinct()
        knownIds.forEach { cancel(context, it) }
        val updated =
            routines.map { routine ->
                if (!routine.enabled) {
                    routine.copy(nextTriggerAt = -1L)
                } else {
                    val triggerAt = nextTriggerMillis(routine)
                    val pendingIntent = routinePendingIntent(context, routine)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                    } else {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                    }
                    routine.copy(nextTriggerAt = triggerAt)
                }
            }
        // Guardar sin bloquear el hilo que llama (se guarda en segundo plano).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            RoutineStore.saveRoutines(context, updated)
        }
    }

    fun cancel(context: Context, routineId: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(routinePendingIntent(context, routineId))
    }

    /** Próxima vez que debe sonar la rutina (hora + días). */
    fun nextTriggerMillis(routine: Routine): Long {
        val now = LocalDateTime.now()
        var candidate = now.withHour(routine.hour).withMinute(routine.minute).withSecond(0).withNano(0)
        // Si la hora de hoy ya pasó, empezar mañana.
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        // Avanzar hasta un día permitido.
        var guard = 0
        while (guard < 8) {
            val dayOfWeek = candidate.dayOfWeek.value // 1 = lunes … 7 = domingo
            if (routine.days.isEmpty() || dayOfWeek in routine.days) break
            candidate = candidate.plusDays(1)
            guard++
        }
        return candidate.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun routinePendingIntent(context: Context, routine: Routine): PendingIntent {
        val intent =
            Intent(context, MusicService::class.java)
                .setAction(MusicService.ACTION_ROUTINE_TRIGGER)
                .putExtra(MusicService.EXTRA_ROUTINE_ID, routine.id)
                .putExtra(MusicService.EXTRA_ROUTINE_ACTION, routine.action)
                .putExtra(MusicService.EXTRA_ROUTINE_PLAYLIST_ID, routine.playlistId)
                .putExtra(MusicService.EXTRA_ROUTINE_MESSAGE, routine.message)
                .putExtra(MusicService.EXTRA_ROUTINE_VOLUME, routine.volume)
                .putExtra(MusicService.EXTRA_ROUTINE_PACKAGE, routine.packageName)
        return PendingIntent.getForegroundService(
            context,
            requestCode(routine.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun routinePendingIntent(context: Context, routineId: String): PendingIntent {
        val intent =
            Intent(context, MusicService::class.java)
                .setAction(MusicService.ACTION_ROUTINE_TRIGGER)
                .putExtra(MusicService.EXTRA_ROUTINE_ID, routineId)
        return PendingIntent.getForegroundService(
            context,
            requestCode(routineId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCode(id: String): Int = ("routine:$id").hashCode()
}
