package com.example.gamehub

import android.content.Context

data class AppConfig(
    val pkg: String,
    val label: String,
    val mute: Boolean = false,            // coupe le son de l'appli (AppOp PLAY_AUDIO)
    val noAudioFocus: Boolean = true,     // l'appli ne peut plus voler le focus audio (Spotify continue)
    val blockMic: Boolean = false,        // refuse le micro
    val restrictBackground: Boolean = false, // interdit l'exécution en arrière-plan
    val dnd: Boolean = false,             // ne pas déranger pendant le jeu
    val gameMode: String = "standard",    // standard | performance | battery
)

/** Stockage simple dans SharedPreferences (une ligne par appli, champs séparés par '|'). */
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("apps", Context.MODE_PRIVATE)
    private val orderSp = ctx.getSharedPreferences("order", Context.MODE_PRIVATE)

    fun load(): List<AppConfig> = sp.all.values.mapNotNull { v ->
        val f = (v as? String)?.split("|") ?: return@mapNotNull null
        if (f.size < 8) null else AppConfig(f[0], f[1], f[2].toBoolean(), f[3].toBoolean(),
            f[4].toBoolean(), f[5].toBoolean(), f[6].toBoolean(), f[7])
    }.let { list ->
        // Ordre choisi par glisser-déposer ; les applis sans position vont à la fin, par nom.
        val idx = orderSp.getString("order", "")!!.split(",").withIndex().associate { it.value to it.index }
        list.sortedWith(compareBy<AppConfig>({ idx[it.pkg] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
    }

    fun saveOrder(pkgs: List<String>) = orderSp.edit().putString("order", pkgs.joinToString(",")).apply()

    fun save(c: AppConfig) = sp.edit().putString(c.pkg,
        listOf(c.pkg, c.label.replace("|", " "), c.mute, c.noAudioFocus, c.blockMic,
            c.restrictBackground, c.dnd, c.gameMode).joinToString("|")).apply()

    fun remove(pkg: String) = sp.edit().remove(pkg).apply()
}
