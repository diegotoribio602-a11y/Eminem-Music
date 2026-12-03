/**
 * M Music v1.10 (#145): iconos de temporada.
 *
 * El icono de la aplicación cambia según la fecha: Año Nuevo, San
 * Valentín, Día de la Madre, Día del Padre, Patria, Día de Muertos,
 * Navidad y el cumpleaños de la instalación. Se cambia entre alias de
 * actividad (cada uno con su icono); solo uno está activo a la vez. El
 * icono normal es .MainActivityAlias.
 */
package com.diego.mmc.utils

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import timber.log.Timber
import java.time.LocalDate

object SeasonalIcon {
    private const val TAG = "SeasonalIcon"
    private const val DEFAULT_ALIAS = ".MainActivityAlias"

    // alias -> sufijo de la temporada
    private val ALIASES =
        mapOf(
            "navidad" to ".MainActivityNavidad",
            "ano_nuevo" to ".MainActivityAnoNuevo",
            "san_valentin" to ".MainActivitySanValentin",
            "madre" to ".MainActivityMadre",
            "padre" to ".MainActivityPadre",
            "patria" to ".MainActivityPatria",
            "muertos" to ".MainActivityMuertos",
            "cumpleanos" to ".MainActivityCumpleanos",
        )

    /**
     * Temporada actual según la fecha, o null si no hay ninguna.
     * [installDate] es la fecha de la primera instalación (cumpleaños de
     * la aplicación); solo se usa si ese día no cae en otra temporada.
     */
    fun currentSeason(now: LocalDate = LocalDate.now(), installDate: LocalDate? = null): String? {
        val month = now.monthValue
        val day = now.dayOfMonth
        return when {
            month == 12 && day in 12..25 -> "navidad"
            (month == 12 && day >= 26) || (month == 1 && day <= 6) -> "ano_nuevo"
            month == 2 && day in 10..14 -> "san_valentin"
            month == 5 && day in 8..10 -> "madre"
            isFathersDayWindow(now) -> "padre"
            month == 9 && day in 13..16 -> "patria"
            (month == 10 && day == 31) || (month == 11 && day <= 2) -> "muertos"
            installDate != null && month == installDate.monthValue && day == installDate.dayOfMonth -> "cumpleanos"
            else -> null
        }
    }

    /** Tercer domingo de junio, con dos días a cada lado. */
    private fun isFathersDayWindow(now: LocalDate): Boolean {
        if (now.monthValue != 6) return false
        // Primer domingo de junio: día 1 + ((7 - día de semana del 1) % 7).
        val first = LocalDate.of(now.year, 6, 1)
        val firstSunday = 1 + ((7 - first.dayOfWeek.value) % 7)
        val thirdSunday = firstSunday + 14
        return now.dayOfMonth in (thirdSunday - 2)..(thirdSunday + 2)
    }

    /**
     * Activa el icono de la temporada actual (o el normal si no hay
     * temporada o si los iconos de temporada están apagados).
     * [currentAlias] es el alias guardado ([SeasonalIconAliasKey], "" =
     * icono normal). Devuelve el alias que quedó activo ("" = normal)
     * para guardarlo.
     */
    fun apply(context: Context, enabled: Boolean, currentAlias: String, installDate: LocalDate? = null): String {
        val wantedSeason = if (enabled) currentSeason(installDate = installDate) else null
        val wantedAlias = wantedSeason?.let { ALIASES[it] } ?: ""
        if (wantedAlias == currentAlias) return currentAlias
        val pm = context.packageManager
        try {
            // Apagar el anterior.
            val oldComponent =
                ComponentName(context, context.packageName + (currentAlias.ifEmpty { DEFAULT_ALIAS }))
            pm.setComponentEnabledSetting(
                oldComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            // Encender el nuevo (o el normal si no hay temporada).
            val newComponent =
                ComponentName(context, context.packageName + (wantedAlias.ifEmpty { DEFAULT_ALIAS }))
            pm.setComponentEnabledSetting(
                newComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            Timber.tag(TAG).i("Seasonal icon: $currentAlias -> $wantedAlias")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Could not switch seasonal icon")
            return currentAlias
        }
        return wantedAlias
    }
}
