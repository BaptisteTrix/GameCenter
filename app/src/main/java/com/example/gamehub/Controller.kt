package com.example.gamehub

import android.content.Context
import android.content.Intent

/** Applique la config d'une appli au système (nécessite Shizuku). */
object Controller {
    private fun op(pkg: String, op: String, deny: Boolean) =
        Shell.run("appops", "set", pkg, op, if (deny) "deny" else "default")

    /** Applique les AppOps et le mode jeu. À appeler hors du thread UI. */
    fun apply(c: AppConfig) {
        if (!Shell.available()) return
        op(c.pkg, "PLAY_AUDIO", c.mute)
        op(c.pkg, "TAKE_AUDIO_FOCUS", c.noAudioFocus)
        op(c.pkg, "RECORD_AUDIO", c.blockMic)
        op(c.pkg, "RUN_IN_BACKGROUND", c.restrictBackground)
        // Best-effort : dépend de la version d'Android / du constructeur.
        Shell.run("cmd", "game", "mode", c.gameMode, c.pkg)
    }

    /** Préparation avant lancement (hors thread UI). */
    fun prepare(c: AppConfig) {
        apply(c)
        if (c.dnd && Shell.available()) Shell.run("cmd", "notification", "set_dnd", "priority")
    }

    /** Ouvre l'appli (thread UI). */
    fun open(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    }

    /** Force l'arrêt et désactive le Ne pas déranger (hors thread UI). */
    fun stop(c: AppConfig) {
        if (!Shell.available()) return
        Shell.run("am", "force-stop", c.pkg)
        if (c.dnd) Shell.run("cmd", "notification", "set_dnd", "off")
    }
}
