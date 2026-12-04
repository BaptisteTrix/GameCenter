package com.example.gamehub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Applique la config d'une appli au système (nécessite Shizuku). */
object Controller {
    private fun op(pkg: String, op: String, deny: Boolean) =
        Shell.run("appops", "set", pkg, op, if (deny) "deny" else "default")

    /** Applique les AppOps et le mode jeu. À appeler hors du thread UI. */
    fun apply(c: AppConfig) {
        val pkg = c.target  // pour un lien : le navigateur
        if (pkg.isEmpty() || !Shell.available()) return
        op(pkg, "PLAY_AUDIO", c.mute)
        op(pkg, "TAKE_AUDIO_FOCUS", c.noAudioFocus)
        op(pkg, "RECORD_AUDIO", c.blockMic)
        op(pkg, "RUN_IN_BACKGROUND", c.restrictBackground)
        // Best-effort : dépend de la version d'Android / du constructeur.
        Shell.run("cmd", "game", "mode", c.gameMode, pkg)
    }

    /** Remet tous les réglages d'une appli par défaut (quand on la retire de GameHub). */
    fun reset(pkg: String) {
        if (pkg.isEmpty() || !Shell.available()) return
        Shell.run("appops", "reset", pkg)  // remet TOUS les AppOps de l'appli par défaut
        listOf("PLAY_AUDIO", "TAKE_AUDIO_FOCUS", "RECORD_AUDIO", "RUN_IN_BACKGROUND").forEach { op(pkg, it, false) }
        Shell.run("cmd", "game", "reset", pkg)  // efface aussi tout réglage « mode jeu » posé par GameHub
    }

    /** État réel des AppOps qui nous concernent, tel que le système les voit. */
    fun diagnose(pkg: String): String {
        if (!Shell.available()) return "Shizuku non disponible"
        val keys = listOf("PLAY_AUDIO", "TAKE_AUDIO_FOCUS", "TAKE_MEDIA_BUTTONS", "RECORD_AUDIO", "RUN_IN_BACKGROUND")
        val out = Shell.run("appops", "get", pkg).lines().filter { l -> keys.any { l.contains(it) } }
        return if (out.isEmpty()) "Tout est par défaut (aucun réglage modifié)" else out.joinToString("\n") { it.trim() }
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

    /** Ouvre une appli ou un lien (thread UI). */
    fun open(ctx: Context, c: AppConfig): Boolean =
        if (c.isLink) openUrl(ctx, c.url, c.browser) else open(ctx, c.pkg)

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0); true
    } catch (e: PackageManager.NameNotFoundException) { false }

    fun openUrl(ctx: Context, url: String, browser: String): Boolean {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Navigateur choisi s'il est installé, sinon le navigateur par défaut.
        if (browser.isNotEmpty() && isInstalled(ctx, browser)) i.setPackage(browser)
        if (i.resolveActivity(ctx.packageManager) == null) return false
        ctx.startActivity(i)
        return true
    }

    /** Force l'arrêt et désactive le Ne pas déranger (hors thread UI). */
    fun stop(c: AppConfig) {
        if (!Shell.available()) return
        if (c.target.isNotEmpty()) Shell.run("am", "force-stop", c.target)
        if (c.dnd) Shell.run("cmd", "notification", "set_dnd", "off")
    }
}
