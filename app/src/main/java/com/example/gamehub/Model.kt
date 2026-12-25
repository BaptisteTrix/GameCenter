package com.example.gamehub

import android.content.Context
import android.net.Uri
import java.net.URLDecoder
import java.net.URLEncoder

const val BRAVE = "com.brave.browser"

data class AppConfig(
    val pkg: String,                      // nom du paquet, ou identifiant "link:…" pour un lien web
    val label: String,
    val mute: Boolean = false,            // coupe le son de l'appli (AppOp PLAY_AUDIO)
    val noAudioFocus: Boolean = true,     // l'appli ne peut plus voler le focus audio (Spotify continue)
    val blockMic: Boolean = false,        // refuse le micro
    val restrictBackground: Boolean = false, // interdit l'exécution en arrière-plan
    val dnd: Boolean = false,             // ne pas déranger pendant le jeu
    val gameMode: String = "standard",    // standard | performance | battery
    val url: String = "",                 // lien web (vide pour une appli)
    val browser: String = "",             // navigateur qui ouvre le lien
    val blockNet: Boolean = false,        // coupe l'accès à Internet de l'appli (plus de pubs)
) {
    val isLink: Boolean get() = url.isNotEmpty()
    /** Paquet sur lequel appliquer les réglages : le navigateur pour un lien. */
    val target: String get() = if (isLink) browser else pkg
}

/** Brouillon de lien à créer ou modifier. */
data class LinkDraft(val existing: AppConfig?, val name: String, val url: String)

fun normalizeUrl(input: String): String {
    val s = input.trim()
    return if (s.isEmpty() || s.contains("://")) s else "https://$s"
}

fun defaultLinkName(url: String): String =
    Uri.parse(url).host?.removePrefix("www.")?.takeIf { it.isNotEmpty() } ?: url

/** Stockage simple dans SharedPreferences (une ligne par appli, champs séparés par '|'). */
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("apps", Context.MODE_PRIVATE)
    private val orderSp = ctx.getSharedPreferences("order", Context.MODE_PRIVATE)

    fun load(): List<AppConfig> = sp.all.values.mapNotNull { v ->
        val f = (v as? String)?.split("|") ?: return@mapNotNull null
        if (f.size < 8) null else AppConfig(f[0], f[1], f[2].toBoolean(), f[3].toBoolean(),
            f[4].toBoolean(), f[5].toBoolean(), f[6].toBoolean(), f[7],
            url = f.getOrNull(8)?.let { URLDecoder.decode(it, "UTF-8") } ?: "",
            browser = f.getOrNull(9) ?: "",
            blockNet = f.getOrNull(10)?.toBoolean() ?: false)
    }.let { list ->
        // Ordre choisi par glisser-déposer ; les applis sans position vont à la fin, par nom.
        val idx = orderSp.getString("order", "")!!.split(",").withIndex().associate { it.value to it.index }
        list.sortedWith(compareBy<AppConfig>({ idx[it.pkg] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
    }

    fun saveOrder(pkgs: List<String>) = orderSp.edit().putString("order", pkgs.joinToString(",")).apply()

    fun save(c: AppConfig) = sp.edit().putString(c.pkg,
        listOf(c.pkg, c.label.replace("|", " "), c.mute, c.noAudioFocus, c.blockMic,
            c.restrictBackground, c.dnd, c.gameMode, URLEncoder.encode(c.url, "UTF-8"), c.browser, c.blockNet)
            .joinToString("|")).apply()

    fun remove(pkg: String) = sp.edit().remove(pkg).apply()

    // Ce que GameHub a modifié, par paquet (ex. "PLAY_AUDIO", "GAME") : sert à défaire exactement ça, et rien d'autre.
    private val appliedSp = ctx.getSharedPreferences("applied", Context.MODE_PRIVATE)
    fun appliedOps(pkg: String): Set<String> = appliedSp.getStringSet(pkg, null)?.toSet() ?: emptySet()
    fun hasAppliedRecord(pkg: String): Boolean = appliedSp.contains(pkg)
    fun setApplied(pkg: String, ops: Set<String>) = appliedSp.edit().putStringSet(pkg, ops).apply()
    fun clearApplied(pkg: String) = appliedSp.edit().remove(pkg).apply()

    // Applis retirées dont les réglages système doivent encore être remis par défaut (Shizuku requis).
    private val pendingSp = ctx.getSharedPreferences("pending_reset", Context.MODE_PRIVATE)
    fun pendingResets(): Set<String> = pendingSp.getStringSet("pkgs", emptySet())!!.toSet()
    fun addPendingReset(pkg: String) {
        if (pkg.isNotEmpty()) pendingSp.edit().putStringSet("pkgs", pendingResets() + pkg).apply()
    }
    fun clearPendingReset(pkg: String) =
        pendingSp.edit().putStringSet("pkgs", pendingResets() - pkg).apply()

    /** Appli désinstallée : plus rien à remettre par défaut, Android a effacé ses réglages avec elle. */
    fun forgetUninstalled(pkg: String) {
        remove(pkg); clearApplied(pkg); clearPendingReset(pkg)
    }
}
