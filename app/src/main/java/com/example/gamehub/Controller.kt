package com.example.gamehub

import android.content.Context

/** Applique la config d'une appli au système (nécessite Shizuku). */
object Controller {
    private fun op(pkg: String, op: String, deny: Boolean) =
        Shell.run("appops", "set", pkg, op, if (deny) "deny" else "default")

    fun apply(c: AppConfig) {
        if (!Shell.available()) return
        op(c.pkg, "PLAY_AUDIO", c.mute)
        op(c.pkg, "TAKE_AUDIO_FOCUS", c.noAudioFocus)
        op(c.pkg, "RECORD_AUDIO", c.blockMic)
        op(c.pkg, "RUN_IN_BACKGROUND", c.restrictBackground)
        // Best-effort : dépend de la version d'Android / du constructeur.
        val mode = when (c.gameMode) { "performance" -> "performance"; "battery" -> "battery"; else -> "standard" }
        Shell.run("cmd", "game", "mode", mode, c.pkg)
    }

    fun launch(ctx: Context, c: AppConfig) {
        apply(c)
        if (c.dnd && Shell.available()) Shell.run("cmd", "notification", "set_dnd", "priority")
        ctx.packageManager.getLaunchIntentForPackage(c.pkg)?.let {
            it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(it)
        }
    }

    fun stop(c: AppConfig) {
        if (!Shell.available()) return
        Shell.run("am", "force-stop", c.pkg)
        if (c.dnd) Shell.run("cmd", "notification", "set_dnd", "off")
    }
}
