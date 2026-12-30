package com.example.gamehub

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings

/** Applique la config d'une appli au système (nécessite Shizuku). */
object Controller {
    /**
     * Pour débloquer, il faut « allow », la valeur d'origine de ces réglages. Surtout pas « default » : malgré son nom,
     * c'est une valeur à part, qu'Android traite comme un refus pour le son et la priorité audio (appli muette).
     */
    private fun op(pkg: String, op: String, deny: Boolean) =
        Shell.run("appops", "set", pkg, op, if (deny) "deny" else "allow")

    /**
     * Répare les applis restées sur « default » (muettes) à cause des versions 0.5 et antérieures de GameHub, qu'elles
     * soient encore dans la bibliothèque ou non. Renvoie les paquets réparés.
     */
    @Synchronized
    fun healDefaults(): Set<String> {
        if (!Shell.available()) return emptySet()
        val healed = mutableSetOf<String>()
        for (name in OPS) Shell.run("appops", "query-op", name, "default").lines().map { it.trim() }
            .filter { it.matches(Regex("""[A-Za-z]\w*(\.\w+)+""")) }
            .forEach { pkg -> op(pkg, name, false); healed += pkg }
        return healed
    }

    /** UID Android d'un paquet (pour la règle réseau de secours). */
    private fun uidOf(pkg: String): String? =
        Regex("""uid:(\d+)""").find(Shell.run("cmd", "package", "list", "packages", "-U", pkg))?.groupValues?.get(1)

    /** État réseau de l'appli tel que le système le rapporte (pour vérifier que le blocage est réel). */
    fun networkState(pkg: String): String {
        val sb = StringBuilder()
        if (android.os.Build.VERSION.SDK_INT >= 33)
            sb.append("Pare-feu : ").append(Shell.run("cmd", "connectivity", "get-package-networking-enabled", pkg).trim().take(120)).append('\n')
        val uid = uidOf(pkg)
        sb.append("UID : ").append(uid ?: "?").append('\n')
        if (uid != null) sb.append("Liste noire données : ")
            .append(if (Shell.run("cmd", "netpolicy", "list", "restrict-background-blacklist").contains(uid)) "oui" else "non")
        return sb.toString().trim()
    }

    /** Vrai si le pare-feu système indique que le réseau de l'appli est bien coupé. */
    private fun firewallBlocked(pkg: String): Boolean =
        Shell.run("cmd", "connectivity", "get-package-networking-enabled", pkg).contains(":deny", true)

    /**
     * Coupe / rétablit tout accès réseau d'une appli. Android 13+ : pare-feu système, puis on VÉRIFIE ;
     * si le système n'a pas pris la règle (ou avant Android 13), liste noire « économiseur de données »
     * (données mobiles seulement, pas le Wi-Fi). Renvoie vrai si le pare-feu complet est actif.
     */
    private fun setNetworkBlocked(pkg: String, block: Boolean): Boolean {
        var firewall = false
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Shell.run("cmd", "connectivity", "set-package-networking-enabled", (!block).toString(), pkg)
            firewall = firewallBlocked(pkg) == block  // sortie du type « pkg:deny » ou « pkg:allow »
        }
        // Si le pare-feu n'a pas fonctionné, ou pour rétablir : on s'occupe aussi de la liste noire.
        if (!firewall || !block) uidOf(pkg)?.let { uid ->
            Shell.run("cmd", "netpolicy", if (block) "add" else "remove", "restrict-background-blacklist", uid)
        }
        return firewall
    }

    private val OPS = listOf("PLAY_AUDIO", "TAKE_AUDIO_FOCUS", "RECORD_AUDIO", "RUN_IN_BACKGROUND")

    /**
     * Blocages audio encore présents dans Android, lus dans la sortie de « appops get ». Sert à retrouver ceux d'un
     * ancien GameHub, dont le suivi a disparu avec lui. Seulement « deny » et « default », les valeurs que GameHub
     * a utilisées, et seulement l'audio : on ne rouvre pas le micro sans que l'utilisateur l'ait demandé.
     */
    internal fun audioBlocks(appops: String): Set<String> = listOf("PLAY_AUDIO", "TAKE_AUDIO_FOCUS")
        .filter { Regex("""^\s*$it: (deny|default)\b""", RegexOption.MULTILINE).containsMatchIn(appops) }.toSet()

    private fun wants(c: AppConfig, op: String) = when (op) {
        "PLAY_AUDIO" -> c.mute
        "TAKE_AUDIO_FOCUS" -> c.noAudioFocus
        "RECORD_AUDIO" -> c.blockMic
        else -> c.restrictBackground
    }

    /**
     * Applique la config. Réversible : GameHub ne touche à un réglage que s'il est activé, retient ce qu'il a
     * modifié, et ne remet « par défaut » que ce qu'il avait lui-même modifié (y compris les blocages audio
     * laissés par un ancien GameHub, voir [audioBlocks]). À appeler hors du thread UI.
     */
    @Synchronized
    fun apply(store: Store, c: AppConfig) {
        val pkg = c.target  // pour un lien : le navigateur
        if (pkg.isEmpty() || !Shell.available()) return
        // Plusieurs éléments peuvent partager un paquet (liens → Brave) : un réglage reste actif si l'un d'eux le veut.
        val users = store.load().filter { it.target == pkg }.ifEmpty { listOf(c) }
        val applied = (store.appliedOps(pkg) + audioBlocks(Shell.run("appops", "get", pkg))).toMutableSet()
        try {
            // Noté avant d'activer, effacé après avoir défait : si Shizuku s'arrête au milieu, on saura quoi défaire.
            for (name in OPS) {
                if (users.any { wants(it, name) }) { applied += name; op(pkg, name, true) }
                else if (name in applied) { op(pkg, name, false); applied -= name }
            }
            // Mode jeu : seulement s'il n'est pas « standard » (Best-effort, dépend du constructeur).
            val mode = users.map { it.gameMode }.firstOrNull { it != "standard" }
            if (mode != null) { applied += "GAME"; Shell.run("cmd", "game", "mode", mode, pkg) }
            else if ("GAME" in applied) { Shell.run("cmd", "game", "reset", pkg); applied -= "GAME" }
            // Réseau : un lien ne le coupe jamais, mais ne le rétablit pas non plus si l'appli elle-même le coupe.
            val blockNet = users.any { it.blockNet && !it.isLink }
            if (blockNet) { applied += "NET"; setNetworkBlocked(pkg, true) }
            else if ("NET" in applied) { setNetworkBlocked(pkg, false); applied -= "NET" }
        } finally {
            if (applied.isEmpty()) store.clearApplied(pkg) else store.setApplied(pkg, applied)
        }
    }

    /** Défait uniquement ce que GameHub avait modifié (quand on retire l'appli). */
    @Synchronized
    fun reset(store: Store, pkg: String) {
        if (pkg.isEmpty() || !Shell.available()) return
        if (store.hasAppliedRecord(pkg)) {
            val applied = store.appliedOps(pkg) + audioBlocks(Shell.run("appops", "get", pkg))
            OPS.filter { it in applied }.forEach { op(pkg, it, false) }
            if ("GAME" in applied) Shell.run("cmd", "game", "reset", pkg)
            if ("NET" in applied) setNetworkBlocked(pkg, false)
        } else {
            // Ancienne version de GameHub (sans suivi) : on remet ses 4 réglages par défaut.
            OPS.forEach { op(pkg, it, false) }
        }
        store.clearApplied(pkg)
    }

    /** Réparation manuelle : remet TOUS les AppOps de l'appli par défaut, quoi qu'il s'y trouve. */
    @Synchronized
    fun forceReset(store: Store, pkg: String) {
        if (pkg.isEmpty() || !Shell.available()) return
        Shell.run("appops", "reset", pkg)
        OPS.forEach { op(pkg, it, false) }
        Shell.run("cmd", "game", "reset", pkg)
        setNetworkBlocked(pkg, false)
        store.clearApplied(pkg)
    }

    /** État réel des AppOps qui nous concernent + ce que le système audio sait de l'appli. */
    fun diagnose(pkg: String): String {
        if (!Shell.available()) return "Shizuku non disponible"
        val keys = listOf("AUDIO", "TAKE_MEDIA_BUTTONS", "RUN_IN_BACKGROUND")
        val ops = Shell.run("appops", "get", pkg).lines().filter { l -> keys.any { l.contains(it) } }
            .joinToString("\n") { it.trim() }.ifEmpty { "Tout est par défaut (aucun réglage modifié)" }
        // Lecteurs audio de l'appli (« u/pid:<uid>/ ») et mentions du paquet ; « AudioHardening » n'est qu'un historique.
        val uid = uidOf(pkg)
        val audio = Shell.run("dumpsys", "audio").lines()
            .filter { (it.contains(pkg, ignoreCase = true) || uid != null && it.contains("u/pid:$uid/")) && "AudioHardening" !in it }
            .takeLast(12).joinToString("\n") { it.trim().take(300) }
            .ifEmpty { "(rien sur cette appli dans l'état audio du système)" }
        return "$ops\n\nRéseau :\n${networkState(pkg)}\n\nÉtat audio du système :\n$audio"
    }

    /** Réglages du téléphone qui peuvent couper le son d'un jeu sans que GameHub y soit pour rien. */
    fun phoneAudio(ctx: Context): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val ringer = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silencieux"
            AudioManager.RINGER_MODE_VIBRATE -> "vibreur"
            else -> "sonnerie"
        }
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map {
            when (it.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> "écouteurs filaires"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "haut-parleur"
                else -> null
            }
        }.filterNotNull().distinct()
        val dnd = Settings.Global.getInt(ctx.contentResolver, "zen_mode", 0) != 0
        return "Mode : $ringer\n" +
            "Volume média : ${am.getStreamVolume(AudioManager.STREAM_MUSIC)}/${am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}" +
            (if (am.isStreamMute(AudioManager.STREAM_MUSIC)) " (coupé)" else "") + "\n" +
            "Sorties : ${outputs.joinToString().ifEmpty { "?" }}\n" +
            "Ne pas déranger : ${if (dnd) "oui" else "non"}"
    }

    /** Préparation avant lancement (hors thread UI). */
    fun prepare(store: Store, c: AppConfig) {
        apply(store, c)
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

    /** Vrai si l'appli est installée et n'est pas une appli système (celles-ci ne se désinstallent pas). */
    fun canUninstall(ctx: Context, pkg: String): Boolean = try {
        (ctx.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) == 0
    } catch (e: PackageManager.NameNotFoundException) { false }

    /** Écran de désinstallation d'Android : il demande confirmation, puis rend la main une fois terminé. */
    @Suppress("DEPRECATION")
    fun uninstallIntent(pkg: String): Intent =
        Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.fromParts("package", pkg, null))
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)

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
