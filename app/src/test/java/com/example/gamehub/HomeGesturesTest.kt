package com.example.gamehub

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp", sdk = [34])
class HomeGesturesTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var store: Store
    private val labels = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo")

    @Before fun setUp() {
        ctx.getSharedPreferences("apps", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("order", Context.MODE_PRIVATE).edit().clear().commit()
        store = Store(ctx)
        labels.forEach { store.save(AppConfig("pkg.${it.lowercase()}", it)) }
        store.save(AppConfig("link:1", "Zulu site", url = "https://zulu.example/play?a=1|b=2", browser = BRAVE))
        rule.setContent { GameHubTheme { HomeScreen(store, pollShizuku = false) } }
        rule.waitForIdle()
    }

    @Test fun libraryOverviewCountsAppsAndLinks() {
        rule.onNodeWithText("5 applications  •  1 lien web").assertIsDisplayed()
    }

    @Test fun searchStillFiltersAndClears() {
        rule.onNode(hasSetTextAction()).performTextInput("Charl")
        rule.onNodeWithText("Charlie").assertIsDisplayed()
        rule.onNodeWithText("Alpha").assertDoesNotExist()
        rule.onNodeWithContentDescription("Effacer").performClick()
        rule.onNodeWithText("Alpha").assertIsDisplayed()
    }

    @Test fun multiSelectionKeepsNetworkAndAudioControls() {
        rule.onNodeWithContentDescription("Sélectionner plusieurs").performClick()
        rule.onNodeWithContentDescription("Tout sélectionner").performClick()
        rule.onNodeWithText("Couper Internet").performClick()
        rule.waitForIdle()
        assertEquals(true, store.load().filterNot { it.isLink }.all { it.blockNet })
        assertEquals(false, store.load().first { it.isLink }.blockNet)
        rule.onNodeWithText("Couper le son").performClick()
        rule.waitForIdle()
        assertEquals(true, store.load().all { it.mute })
        rule.onNodeWithText("Rétablir Internet").performClick()
        rule.waitForIdle()
        assertEquals(true, store.load().none { it.blockNet })
        rule.onNodeWithText("Remettre le son").performClick()
        rule.waitForIdle()
        assertEquals(true, store.load().none { it.mute })
    }

    @Test fun tapLaunchesApp() {
        rule.onNodeWithText("Bravo").performTouchInput { click() }
        // Pas d'appli réelle dans Robolectric : le lancement échoue et affiche ce message.
        rule.waitUntil(5000) { rule.onAllNodesWithText("Impossible de lancer Bravo").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun linkIsStoredAndLaunchable() {
        val link = Store(ctx).load().first { it.isLink }
        assertEquals("https://zulu.example/play?a=1|b=2", link.url)
        assertEquals(BRAVE, link.browser)
        assertEquals(BRAVE, link.target)
        // Aucun navigateur dans Robolectric : l'ouverture échoue proprement.
        rule.onNodeWithText("Zulu site").performTouchInput { click() }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Impossible de lancer Zulu site").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun normalizesUrls() {
        assertEquals("https://poki.com", normalizeUrl(" poki.com "))
        assertEquals("http://a.b", normalizeUrl("http://a.b"))
        assertEquals("poki.com", defaultLinkName("https://www.poki.com/fr"))
    }

    @Test fun longPressOpensSettings() {
        rule.onNodeWithText("Charlie").performTouchInput { longClick() }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Garder ma musique").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Impossible de lancer Charlie").assertCountEquals(0)
    }

    @Test fun longPressDragReorders() {
        val from = rule.onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center
        val to = rule.onNodeWithText("Delta").fetchSemanticsNode().boundsInRoot.center
        val node = rule.onNodeWithText("Alpha")
        node.performTouchInput { down(center); advanceEventTime(800); moveBy(Offset(1f, 0f)) }
        // Un mouvement par « frame », comme sur un vrai écran.
        val steps = 30
        repeat(steps) {
            node.performTouchInput { moveBy(Offset((to.x - from.x - 1f) / steps, (to.y - from.y) / steps)) }
        }
        node.performTouchInput { up() }
        rule.waitForIdle()
        val order = Store(ctx).load().map { it.label }
        assertEquals(listOf("Bravo", "Charlie", "Delta", "Alpha", "Echo", "Zulu site"), order)
        rule.onAllNodesWithText("Garder ma musique").assertCountEquals(0)
        rule.onAllNodesWithText("Impossible de lancer Alpha").assertCountEquals(0)
    }
}
