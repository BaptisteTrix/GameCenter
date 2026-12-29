package com.example.gamehub

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Titre, boutons et badge sur une seule ligne, même sur un petit écran (texte mesuré avec de vraies polices). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp", sdk = [34], fontScale = 1.15f)
class HeaderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun titleAndActionsShareOneLine() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        rule.setContent { GameHubTheme { HomeScreen(Store(ctx), pollShizuku = false) } }
        rule.waitForIdle()
        val title = rule.onNodeWithText("GameHub").fetchSemanticsNode()
        val select = rule.onNodeWithContentDescription("Sélectionner plusieurs").fetchSemanticsNode().boundsInRoot
        val badge = rule.onNodeWithText("Shizuku").fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        println("EN-TETE titre=${title.boundsInRoot} selection=$select badge=$badge ecran=$root")
        assertEquals(title.boundsInRoot.center.y, badge.center.y, 4f)
        assertTrue(title.boundsInRoot.right <= select.left)
        assertTrue(select.right <= badge.left && badge.right <= root.right)
        val layouts = mutableListOf<TextLayoutResult>()
        title.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        assertFalse("Titre tronqué", layouts.single().isLineEllipsized(0))
    }
}
