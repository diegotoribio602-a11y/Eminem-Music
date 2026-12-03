package com.diego.mmc.innertube.pages

import com.diego.mmc.innertube.models.YTItem

data class ArtistItemsContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
