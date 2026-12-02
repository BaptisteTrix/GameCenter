package com.example.gamehub

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/** Active / désactive les options développeur et le débogage (nécessite WRITE_SECURE_SETTINGS). */
object DevMode {
    private const val PERM = "android.permission.WRITE_SECURE_SETTINGS"

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED

    /** Autorisation à donner une seule fois, tant que Shizuku tourne. */
    fun grantPermission(ctx: Context) {
        if (Shell.available()) Shell.run("pm", "grant", ctx.packageName, PERM)
    }

    fun set(ctx: Context, on: Boolean) {
        val r = ctx.contentResolver
        val v = if (on) 1 else 0
        // Ordre : on active du général au particulier, on coupe dans l'ordre inverse.
        val keys = listOf("development_settings_enabled", Settings.Global.ADB_ENABLED, "adb_wifi_enabled")
        (if (on) keys else keys.reversed()).forEach { Settings.Global.putInt(r, it, v) }
    }

    fun isOn(ctx: Context): Boolean =
        Settings.Global.getInt(ctx.contentResolver, "development_settings_enabled", 0) == 1
}
