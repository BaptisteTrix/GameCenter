package com.example.gamehub

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

enum class ShizukuState { NOT_RUNNING, NO_PERMISSION, READY }

/** Exécute des commandes shell via Shizuku (droits ADB). */
object Shell {
    fun state(): ShizukuState = try {
        when {
            !Shizuku.pingBinder() -> ShizukuState.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.READY
            else -> ShizukuState.NO_PERMISSION
        }
    } catch (e: Throwable) { ShizukuState.NOT_RUNNING }

    fun available(): Boolean = state() == ShizukuState.READY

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
