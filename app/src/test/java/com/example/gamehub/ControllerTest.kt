package com.example.gamehub

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Vérifie les commandes envoyées à Android, avec un faux « appops » qui retient les valeurs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ControllerTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var store: Store
    private val modes = mutableMapOf<Pair<String, String>, String>()  // (paquet, réglage) → valeur
    private val game = "com.ea.gp.fifamobile"

    @Before fun setUp() {
        listOf("apps", "order", "applied", "pending_reset").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        store = Store(ctx)
        Shell.fake = { cmd ->
            when (cmd.take(2)) {
                listOf("appops", "set") -> { modes[cmd[2] to cmd[3]] = cmd[4]; "" }
                listOf("appops", "get") -> modes.filterKeys { it.first == cmd[2] }.map { "${it.key.second}: ${it.value}" }.joinToString("\n")
                listOf("appops", "query-op") -> modes.filter { it.key.second == cmd[2] && it.value == cmd[3] }
                    .keys.joinToString("\n") { it.first }.ifEmpty { "No operations." }
                else -> ""
            }
        }
    }

    @After fun tearDown() { Shell.fake = null }

    private fun mode(op: String, pkg: String = game) = modes[pkg to op]

    private fun apply(c: AppConfig) { store.save(c); Controller.apply(store, c) }

    @Test fun unmutingReallyAllowsSound() {
        val c = AppConfig(game, "FC Mobile", mute = true, noAudioFocus = true)
        apply(c)
        assertEquals("deny", mode("PLAY_AUDIO"))
        assertEquals("deny", mode("TAKE_AUDIO_FOCUS"))
        apply(c.copy(mute = false, noAudioFocus = false))
        assertEquals("allow", mode("PLAY_AUDIO"))
        assertEquals("allow", mode("TAKE_AUDIO_FOCUS"))
    }

    @Test fun launchFixesStateSeenOnPhone() {
        modes[game to "PLAY_AUDIO"] = "default"
        modes[game to "TAKE_AUDIO_FOCUS"] = "default"
        apply(AppConfig(game, "FC Mobile", noAudioFocus = true))
        assertEquals("allow", mode("PLAY_AUDIO"))
        assertEquals("deny", mode("TAKE_AUDIO_FOCUS"))  // « Garder ma musique » reste respecté
    }

    @Test fun removeAndRepairNeverLeaveDefault() {
        apply(AppConfig(game, "FC Mobile", mute = true))
        Controller.reset(store, game)
        assertEquals("allow", mode("PLAY_AUDIO"))
        modes[game to "PLAY_AUDIO"] = "deny"
        Controller.forceReset(store, game)
        assertEquals(emptyList<String>(), modes.values.filter { it != "allow" })
    }

    @Test fun healFixesEveryAppButKeepsWantedBlocks() {
        modes["com.brave.browser" to "PLAY_AUDIO"] = "default"
        modes[game to "TAKE_AUDIO_FOCUS"] = "default"
        modes["com.muted.game" to "PLAY_AUDIO"] = "deny"
        assertEquals(setOf("com.brave.browser", game), Controller.healDefaults())
        assertEquals("allow", mode("PLAY_AUDIO", "com.brave.browser"))
        assertEquals("allow", mode("TAKE_AUDIO_FOCUS"))
        assertEquals("deny", mode("PLAY_AUDIO", "com.muted.game"))
        assertEquals(emptySet<String>(), Controller.healDefaults())
    }
}
