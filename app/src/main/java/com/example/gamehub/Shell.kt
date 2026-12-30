package com.example.gamehub

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

class ShellException(cause: Throwable) : Exception("Shizuku s'est interrompu", cause)

enum class ShizukuState { NOT_RUNNING, NO_PERMISSION, READY }

/** Exécute des commandes shell via Shizuku (droits ADB). */
object Shell {
    /** Tests : remplace Shizuku par un faux terminal. */
    internal var fake: ((List<String>) -> String)? = null

    fun state(): ShizukuState = if (fake != null) ShizukuState.READY else try {
        when {
            !Shizuku.pingBinder() -> ShizukuState.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.READY
            else -> ShizukuState.NO_PERMISSION
        }
    } catch (e: Throwable) { ShizukuState.NOT_RUNNING }

    fun available(): Boolean = state() == ShizukuState.READY

    /** Lève [ShellException] si Shizuku s'arrête pendant la commande. */
    fun run(vararg cmd: String): String = try { fake?.invoke(cmd.toList()) ?: exec(cmd) } catch (e: Exception) {
        throw ShellException(e)
    }

    private fun exec(cmd: Array<out String>): String {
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
