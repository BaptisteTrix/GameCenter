package com.example.gamehub

import android.content.Context
import android.net.Uri
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Collator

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
    val addedAt: Long = 0,                // date d'ajout à GameHub (0 = inconnue, ajoutée avant la v0.3)
) {
    val isLink: Boolean get() = url.isNotEmpty()
    /** Même élément, sans aucun réglage qui modifie Android (après une réparation). */
    fun withoutRestrictions() = copy(mute = false, noAudioFocus = false, blockMic = false,
        restrictBackground = false, gameMode = "standard", blockNet = false)
    /** Paquet sur lequel appliquer les réglages : le navigateur pour un lien. */
    val target: String get() = if (isLink) browser else pkg
}

/** Ordre d'affichage de la bibliothèque. */
enum class SortMode(val label: String) {
    CUSTOM("Personnalisé"),
    NAME_ASC("Nom (A → Z)"),
    NAME_DESC("Nom (Z → A)"),
    DATE_DESC("Ajout (plus récent d'abord)"),
    DATE_ASC("Ajout (plus ancien d'abord)"),
}

/** Trie la liste ; [SortMode.CUSTOM] garde l'ordre de [Store.load], choisi par glisser-déposer. */
fun List<AppConfig>.sortedFor(mode: SortMode): List<AppConfig> {
    val collator = Collator.getInstance()  // « É » se range avec « E »
    val byName = Comparator<AppConfig> { a, b -> collator.compare(a.label, b.label) }
    return when (mode) {
        SortMode.CUSTOM -> this
        SortMode.NAME_ASC -> sortedWith(byName)
        SortMode.NAME_DESC -> sortedWith(byName.reversed())
        // Même date (« Tout ajouter ») ou date inconnue : par nom.
        SortMode.DATE_DESC -> sortedWith(compareByDescending<AppConfig> { it.addedAt }.then(byName))
        SortMode.DATE_ASC -> sortedWith(compareBy<AppConfig> { it.addedAt }.then(byName))
    }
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
            blockNet = f.getOrNull(10)?.toBoolean() ?: false,
            // L'identifiant d'un lien contient déjà sa date de création.
            addedAt = f.getOrNull(11)?.toLongOrNull()?.takeIf { it > 0 }
                ?: f[0].removePrefix("link:").toLongOrNull() ?: 0)
    }.let { list ->
        // Ordre choisi par glisser-déposer ; les applis sans position vont à la fin, par nom.
        val idx = orderSp.getString("order", "")!!.split(",").withIndex().associate { it.value to it.index }
        list.sortedWith(compareBy<AppConfig>({ idx[it.pkg] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
    }

    fun saveOrder(pkgs: List<String>) = orderSp.edit().putString("order", pkgs.joinToString(",")).apply()

    var theme: GameTheme
        get() = GameTheme.entries.firstOrNull { it.name == orderSp.getString("theme", null) } ?: GameTheme.ARCADE
        set(t) = orderSp.edit().putString("theme", t.name).apply()

    var sortMode: SortMode
        get() = SortMode.entries.firstOrNull { it.name == orderSp.getString("sort", null) } ?: SortMode.CUSTOM
        set(m) = orderSp.edit().putString("sort", m.name).apply()

    fun save(c: AppConfig) = sp.edit().putString(c.pkg,
        listOf(c.pkg, c.label.replace("|", " "), c.mute, c.noAudioFocus, c.blockMic,
            c.restrictBackground, c.dnd, c.gameMode, URLEncoder.encode(c.url, "UTF-8"), c.browser, c.blockNet, c.addedAt)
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
