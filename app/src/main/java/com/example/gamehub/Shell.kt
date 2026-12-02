package com.example.gamehub

import rikka.shizuku.Shizuku

/** Exécute des commandes shell via Shizuku (droits ADB). */
object Shell {
    fun available(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) { false }

    fun run(vararg cmd: String): String {
        // Shizuku.newProcess est privée depuis l'API 13 : appel par réflexion (méthode courante).
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        ).apply { isAccessible = true }
        val p = m.invoke(null, arrayOf(*cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()
        p.waitFor()
        return out
    }
}
