package com.diego.mmc.utils

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdaterTest {
    private fun assetsJson(vararg names: String): JSONArray {
        val arr = JSONArray()
        for (name in names) {
            arr.put(JSONObject().apply {
                put("name", name)
                put("browser_download_url", "https://example.com/$name")
                put("size", 42)
            })
        }
        return arr
    }

    @Test
    fun parsesMMusicReleaseAsset() {
        val assets = Updater.parseAssets(assetsJson("M-Music-1.1.apk"))
        val asset = assets.single()
        assertEquals("universal", asset.architecture)
        assertEquals("foss", asset.variant)
        assertEquals("https://example.com/M-Music-1.1.apk", asset.downloadUrl)
    }

    @Test
    fun parsesCiArtifactAsUniversalFoss() {
        val assets = Updater.parseAssets(assetsJson("app-foss-release.apk"))
        val asset = assets.single()
        assertEquals("universal", asset.architecture)
        assertEquals("foss", asset.variant)
    }

    @Test
    fun ignoresOriginalMetrolistAssetNames() {
        val assets = Updater.parseAssets(assetsJson("Metrolist.apk"))
        assertTrue(assets.isEmpty())
    }

    @Test
    fun downloadUrlResolvesForCurrentVariant() {
        val release = ReleaseInfo(
            tagName = "v1.1",
            versionName = "1.1",
            description = "",
            releaseDate = "2026-11-30T00:00:00Z",
            assets = Updater.parseAssets(assetsJson("M-Music-1.1.apk"))
        )
        assertEquals(
            "https://example.com/M-Music-1.1.apk",
            Updater.getDownloadUrlForCurrentVariant(release)
        )
    }

    @Test
    fun updateAvailableWhenLatestIsNewer() {
        assertTrue(Updater.isUpdateAvailable("1.0", "1.1"))
        assertEquals(false, Updater.isUpdateAvailable("1.1", "1.1"))
        assertEquals(false, Updater.isUpdateAvailable("1.1", "1.0"))
    }
}
