package com.diego.mmc.innertube.pages

import com.diego.mmc.innertube.models.SongItem

data class PlaylistContinuationPage(
    val songs: List<SongItem>,
    val continuation: String?,
)
