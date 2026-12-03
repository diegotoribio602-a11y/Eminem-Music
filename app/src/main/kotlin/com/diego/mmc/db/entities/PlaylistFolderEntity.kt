/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDateTime

/**
 * M Music v1.8 (#36): carpeta para agrupar listas de reproducción.
 * Una lista pertenece como mucho a una carpeta (PlaylistEntity.folderId);
 * sin carpeta, la lista se muestra en "Sin carpeta".
 */
@Immutable
@Entity(tableName = "playlist_folder")
data class PlaylistFolderEntity(
    @PrimaryKey val id: String = generateFolderId(),
    val name: String,
    val createdAt: LocalDateTime? = LocalDateTime.now(),
) {
    companion object {
        fun generateFolderId() = generateLocalId("PF")
    }
}
