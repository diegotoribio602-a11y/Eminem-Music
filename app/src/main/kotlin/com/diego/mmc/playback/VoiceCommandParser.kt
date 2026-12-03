/**
 * M Music v1.10 (#99): órdenes por voz para la música.
 *
 * Convierte lo que el usuario dice (en español) en una orden concreta.
 * No entiende nada fuera de la música: si no reconoce la orden, dice
 * que no la entendió. Los números se entienden en cifras ("15") y en
 * palabras ("quince").
 */
package com.diego.mmc.playback

sealed interface VoiceCommand {
    data class PlaySong(val query: String) : VoiceCommand
    data object PlaySimilar : VoiceCommand
    data object Repeat : VoiceCommand
    data object NextSong : VoiceCommand
    data class GoToNumber(val number: Int) : VoiceCommand
    data class SleepTimer(val minutes: Int) : VoiceCommand
    data object SpeedUp : VoiceCommand
    data object SpeedDown : VoiceCommand
    data object PitchUp : VoiceCommand
    data object PitchDown : VoiceCommand
    data object DownloadCurrent : VoiceCommand
    data object Lyrics : VoiceCommand
    data object Recognize : VoiceCommand
    data class CreatePlaylist(val name: String) : VoiceCommand
    data class RenamePlaylist(val oldName: String, val newName: String) : VoiceCommand
    data object Pause : VoiceCommand
    data object Resume : VoiceCommand
    data object Next : VoiceCommand
    data object Previous : VoiceCommand
    data object VolumeUp : VoiceCommand
    data object VolumeDown : VoiceCommand
    data object Unknown : VoiceCommand
}

object VoiceCommandParser {
    private val numberWords = mapOf(
        "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4,
        "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9,
        "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13,
        "catorce" to 14, "quince" to 15, "dieciséis" to 16, "diecisiete" to 17,
        "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
        "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60,
        "noventa" to 90,
    )

    private fun parseNumber(text: String): Int? {
        text.trim().toIntOrNull()?.let { return it }
        val words = text.trim().lowercase().split(" ")
        var total = 0
        var found = false
        for (word in words) {
            val value = numberWords[word] ?: continue
            total += value
            found = true
        }
        return if (found) total else null
    }

    fun parse(rawText: String): VoiceCommand {
        val text = rawText.trim().lowercase()
        if (text.isEmpty()) return VoiceCommand.Unknown

        // Controles básicos.
        when {
            text == "pausa" || text == "pausar" || text == "para" -> return VoiceCommand.Pause
            text == "sigue" || text == "continúa" || text == "continua" ||
                text == "reproduce" || text == "reproducir" -> return VoiceCommand.Resume
            text == "siguiente" || text == "la siguiente" -> return VoiceCommand.Next
            text == "anterior" || text == "la anterior" -> return VoiceCommand.Previous
            text.startsWith("sube el volumen") || text == "más volumen" ||
                text == "mas volumen" -> return VoiceCommand.VolumeUp
            text.startsWith("baja el volumen") || text == "menos volumen" -> return VoiceCommand.VolumeDown
        }

        // Canción número X de la cola.
        Regex("""canci[oó]n n[úu]mero (.+)""").find(text)?.let {
            parseNumber(it.groupValues[1])?.let { n -> return VoiceCommand.GoToNumber(n) }
        }
        // Temporizador de X minutos.
        Regex("""(?:temporizador|duerme|apaga|ap[aá]gate) (?:en |de )?(.+?) ?minutos?""")
            .find(text)?.let {
                parseNumber(it.groupValues[1])?.let { n -> return VoiceCommand.SleepTimer(n) }
            }
        // Velocidad y tono.
        when {
            Regex("""m[aá]s r[aá]pido""").containsMatchIn(text) ||
                text == "acelera" -> return VoiceCommand.SpeedUp
            Regex("""m[aá]s lento""").containsMatchIn(text) ||
                text == "desacelera" -> return VoiceCommand.SpeedDown
            Regex("""m[aá]s agudo""").containsMatchIn(text) -> return VoiceCommand.PitchUp
            Regex("""m[aá]s grave""").containsMatchIn(text) -> return VoiceCommand.PitchDown
        }
        // Canciones parecidas.
        if (text.contains("parecid")) return VoiceCommand.PlaySimilar
        // Repetir.
        if (text == "repite" || text == "repetir" || text.contains("repite esta")) {
            return VoiceCommand.Repeat
        }
        // Qué canción sigue.
        if (text.contains("qu[eé] canci[oó]n sigue") || text.contains("cu[aá]l sigue")) {
            return VoiceCommand.NextSong
        }
        // Qué canción es / qué suena.
        if (text.contains("qu[eé] canci[oó]n es") || text.contains("qu[eé] suena") ||
            text.contains("reconoce") || text.contains("qué es esto")
        ) {
            return VoiceCommand.Recognize
        }
        // Descargar la que suena.
        if (text.contains("descarg")) return VoiceCommand.DownloadCurrent
        // Letra.
        if (text.contains("letra")) return VoiceCommand.Lyrics
        // Crear lista.
        Regex("""crea (?:una )?lista (.+)""").find(text)?.let {
            return VoiceCommand.CreatePlaylist(it.groupValues[1].trim())
        }
        // Renombrar lista: "renombra la lista X a Y".
        Regex("""renombra (?:la )?lista (.+) a (.+)""").find(text)?.let {
            return VoiceCommand.RenamePlaylist(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        // Poner una canción: "pon X", "reproduce X", "ponme X".
        Regex("""^(?:pon|ponme|reproduce|reproducir|toca|escuchar) (.+)""").find(text)?.let {
            val query = it.groupValues[1].trim()
            if (query.isNotEmpty()) return VoiceCommand.PlaySong(query)
        }
        return VoiceCommand.Unknown
    }
}
