package com.example.gamehub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Chaque thème est réellement dessiné ; les images sont écrites dans build/themes. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h800dp-xhdpi", sdk = [34])
class ThemeTest(private val theme: GameTheme) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun themes() = GameTheme.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val splashOnly = org.junit.rules.TestName()
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var store: Store

    @Before fun setUp() {
        listOf("apps", "order").forEach { ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        store = Store(ctx)
        store.theme = theme
        listOf("FC Mobile", "Clash Royale", "Brawl Stars", "Spotify", "Asphalt Legends", "Chess", "Among Us", "Minecraft").forEachIndexed { i, label ->
            val pkg = "pkg.$i"
            shadowOf(ctx.packageManager).installPackage(android.content.pm.PackageInfo().apply {
                packageName = pkg; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
            })
            shadowOf(ctx.packageManager).setApplicationIcon(pkg, ColorDrawable(android.graphics.Color.HSVToColor(floatArrayOf(i * 45f, 0.7f, 0.85f))))
            store.save(AppConfig(pkg, label, mute = i == 1, blockNet = i == 2, noAudioFocus = i == 0))
        }
        store.save(AppConfig("link:1", "Zulu site", url = "https://zulu.example/", browser = BRAVE))
        if (splashOnly.methodName.startsWith("splash")) return
        rule.setContent {
            var t by remember { mutableStateOf(store.theme) }
            GameHubTheme(t) { HomeScreen(store, pollShizuku = false, theme = t, onTheme = { store.theme = it; t = it }) }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(3000)  // fin de l'animation d'entrée des icônes
        rule.waitForIdle()
    }

    private fun shoot(name: String, view: View = rule.activity.window.decorView) {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File("build/themes").apply { mkdirs() }.resolve("${theme.name}-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertOneLine(text: String): Rect {
        val node = rule.onNodeWithText(text).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        assertEquals("$text sur plusieurs lignes", 1, layouts.single().lineCount)
        assertFalse("$text tronqué", layouts.single().isLineEllipsized(0))
        return node.boundsInRoot
    }

    private fun t(text: String) = if (theme.style.uppercase) text.uppercase() else text

    private fun checkHome() {
        val title = assertOneLine(t("GameHub"))
        val badge = assertOneLine(t("Shizuku"))
        assertEquals(title.center.y, badge.center.y, 8f)
        assertTrue(title.right <= rule.onNodeWithContentDescription("Sélectionner plusieurs").fetchSemanticsNode().boundsInRoot.left)
        listOf("Mettre à jour", "Thème", "Trier", "Ma bibliothèque").forEach { assertOneLine(t(it)) }
    }

    @Test fun homeFits() { shoot("accueil"); checkHome() }

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi", sdk = [34], fontScale = 1.15f)
    fun homeFitsOnSmallScreenWithLargeText() { shoot("petit"); checkHome() }

    @Test fun splashIsDrawn() {
        rule.mainClock.autoAdvance = false
        rule.setContent { GameHubTheme(theme) { SplashOverlay {} } }
        rule.mainClock.advanceTimeBy(1600)
        shoot("demarrage")
    }

    @Test fun gameSheetIsDrawn() {
        rule.onNodeWithText(t("FC Mobile")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText(t("Jouer")).assertExists()
        shoot("fiche", ShadowDialog.getLatestDialog().window!!.decorView)
    }

    @Test fun pickerIsDrawn() {
        rule.onNodeWithContentDescription("Ajouter").performClick()
        rule.waitForIdle()
        shoot("ajout", ShadowDialog.getLatestDialog().window!!.decorView)
    }

    @Test fun themeCanBeChangedAndIsRemembered() {
        val other = GameTheme.entries.first { it != theme && !it.style.uppercase }
        rule.onNodeWithText(t("Thème")).performClick()
        rule.waitForIdle()
        shoot("choix", ShadowDialog.getLatestDialog().window!!.decorView)
        rule.onNodeWithText(other.label).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(other, Store(ctx).theme)
        rule.onNodeWithText("GameHub").assertExists()
    }

    @Test fun systemIconsFollowTheme() {
        val w = rule.activity.window
        assertEquals(theme.style.light, WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars)
    }

    @Test fun textIsReadable() {
        val s = theme.style; val c = s.scheme
        fun check(name: String, fg: Color, bg: Color, min: Float) {
            val a = fg.compositeOver(bg).luminance() + 0.05f; val b = bg.luminance() + 0.05f
            val ratio = maxOf(a, b) / minOf(a, b)
            assertTrue("${theme.label} : $name, contraste %.2f < $min".format(ratio), ratio >= min)
        }
        check("texte / fond", c.onBackground, c.background, 7f)
        check("texte / carte", c.onSurface, c.surface, 7f)
        check("texte secondaire / fond", c.onSurfaceVariant, c.background, 4.5f)
        check("texte secondaire / carte", c.onSurfaceVariant, c.surface, 4.5f)
        check("badge actif", s.readyFg, s.readyBg, 4.5f)
        check("badge à autoriser", s.warnFg, s.warnBg, 4.5f)
        check("badge arrêté", c.onErrorContainer, c.errorContainer, 4.5f)
        check("Ajouter", s.onFab, s.fab, 3f)
        check("Jouer", c.onPrimary, c.primary, 3f)
        check("Désinstaller", c.onError, c.error, 3f)
        check("accent / carte", c.primary, c.surface, 3f)
        check("erreur / carte", c.error, c.surface, 3f)
    }
}
