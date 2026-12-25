package com.example.gamehub

import org.junit.Assert.*
import org.junit.Test

class PickerAndUpdateTest {
    private val apps = listOf(
        InstalledApp("game.alpha", "Alpha Racing", true),
        InstalledApp("game.beta", "Beta Racing", true),
        InstalledApp("app.clock", "Clock", false),
        InstalledApp("app.news", "Racing News", false),
    )

    @Test fun selectAllRespectsGamesFilterAndPreservesExisting() {
        val games = filterInstalledApps(apps, "", true)
        assertEquals(listOf("game.alpha", "game.beta"), games.map { it.pkg })
        assertEquals(listOf("game.beta"), unselectedApps(games, setOf("game.alpha")).map { it.pkg })
        assertTrue(unselectedApps(games, setOf("game.alpha", "game.beta")).isEmpty())
    }

    @Test fun selectAllRespectsSearchAndCombinedFilters() {
        assertEquals(listOf("game.alpha", "game.beta", "app.news"),
            filterInstalledApps(apps, "rAcInG", false).map { it.pkg })
        assertEquals(listOf("game.alpha", "game.beta"),
            filterInstalledApps(apps, "Racing", true).map { it.pkg })
        assertTrue(filterInstalledApps(apps, "inexistant", false).isEmpty())
    }

    @Test fun releaseAssetsUseNumericAndroidVersionCodes() {
        assertEquals(2L, releaseAssetVersion("GameHub-2.apk"))
        assertEquals(100L, releaseAssetVersion("GameHub-100.apk"))
        assertNull(releaseAssetVersion("app-debug.apk"))
        assertNull(releaseAssetVersion("GameHub-0.apk"))
        assertNull(releaseAssetVersion("GameHub-2.apk.zip"))
        assertNull(releaseAssetVersion("GameHub-99999999999999999999.apk"))
    }
}
