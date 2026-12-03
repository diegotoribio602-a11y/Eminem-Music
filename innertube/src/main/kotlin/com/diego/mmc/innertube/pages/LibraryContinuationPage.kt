package com.diego.mmc.innertube.pages

import com.diego.mmc.innertube.models.YTItem

data class LibraryContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
