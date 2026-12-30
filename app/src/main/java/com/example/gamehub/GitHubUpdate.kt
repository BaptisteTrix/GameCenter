package com.example.gamehub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val REPO = "BaptisteTrix/GameCenter"
private const val MAX_APK_SIZE = 200L * 1024 * 1024

// Le nom d'asset publié par le workflow contient le versionCode Android,
// qui est monotone. Le tag sert uniquement à l'affichage.
internal fun releaseAssetVersion(name: String): Long? =
    Regex("""GameHub-([1-9][0-9]*)\.apk""").matchEntire(name)
        ?.groupValues?.get(1)?.toLongOrNull()

private data class GameHubRelease(
    val tag: String,
    val versionCode: Long,
    val url: String,
    val size: Long,
    val digest: String,
)

private fun openConnection(url: URL): HttpURLConnection =
    (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        requestMethod = "GET"
        setRequestProperty("User-Agent", "GameHub-Android")
    }

private fun isReleaseUrl(value: String): Boolean = try {
    val url = URL(value)
    url.protocol == "https" && url.host.equals("github.com", ignoreCase = true) &&
        url.path.startsWith("/$REPO/releases/download/") && url.userInfo == null
} catch (_: Exception) {
    false
}

private fun fetchLatestRelease(): GameHubRelease? {
    val connection = openConnection(URL("https://api.github.com/repos/$REPO/releases/latest"))
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
    try {
        when (val status = connection.responseCode) {
            404 -> return null
            403, 429 -> throw IOException("GitHub limite temporairement les requêtes. Réessaie plus tard.")
            200 -> Unit
            else -> throw IOException("GitHub est indisponible (HTTP $status).")
        }
        val release = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val assets = release.getJSONArray("assets")
        val tag = release.optString("tag_name")
        val candidates = (0 until assets.length()).mapNotNull { i ->
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name")
            val code = releaseAssetVersion(name) ?: return@mapNotNull null
            val url = asset.optString("browser_download_url")
            val size = asset.optLong("size")
            if (!isReleaseUrl(url) || size !in 1..MAX_APK_SIZE) return@mapNotNull null
            GameHubRelease(tag, code, url, size, asset.optString("digest"))
        }
        return candidates.maxByOrNull { it.versionCode }
            ?: throw IOException("Aucun APK GameHub compatible n'est publié dans la dernière version GitHub.")
    } finally {
        connection.disconnect()
    }
}

@Suppress("DEPRECATION")
private fun checkApk(ctx: Context, file: File, release: GameHubRelease) {
    val pm = ctx.packageManager
    val current = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val downloaded = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        ?: throw IOException("Le fichier téléchargé n'est pas un APK valide.")
    if (downloaded.packageName != ctx.packageName || downloaded.longVersionCode != release.versionCode ||
        downloaded.longVersionCode <= current.longVersionCode
    ) throw IOException("Cet APK n'est pas une nouvelle version compatible de GameHub.")
    val currentSigners = current.signingInfo?.apkContentsSigners?.toSet().orEmpty()
    val newSigners = downloaded.signingInfo?.apkContentsSigners?.toSet().orEmpty()
    if (currentSigners.isEmpty() || currentSigners != newSigners) {
        throw IOException("La signature de l'APK est différente de celle de GameHub installé. Installation bloquée pour protéger tes données.")
    }
}

private suspend fun downloadUpdate(ctx: Context, release: GameHubRelease): File = withContext(Dispatchers.IO) {
    val folder = File(ctx.cacheDir, "updates").apply { mkdirs() }
    val temporary = File.createTempFile("update-", ".apk", folder)
    val target = File(folder, "GameHub-${release.versionCode}.apk")
    val connection = openConnection(URL(release.url))
    try {
        if (connection.responseCode != 200 || connection.url.protocol != "https") {
            throw IOException("Le téléchargement GitHub a échoué.")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        connection.inputStream.use { input ->
            temporary.outputStream().buffered().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val length = input.read(buffer)
                    if (length == -1) break
                    count += length
                    if (count > release.size || count > MAX_APK_SIZE) throw IOException("Taille de téléchargement incorrecte.")
                    output.write(buffer, 0, length)
                    digest.update(buffer, 0, length)
                }
            }
        }
        if (count != release.size) throw IOException("Le téléchargement est incomplet.")
        val actualDigest = "sha256:" + digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (release.digest.startsWith("sha256:") && !release.digest.equals(actualDigest, ignoreCase = true)) {
            throw IOException("Le fichier téléchargé ne correspond pas à l'empreinte GitHub.")
        }
        // Vérifier l'archive et son certificat AVANT de l'offrir à l'installateur Android.
        checkApk(ctx, temporary, release)
        if (target.exists()) target.delete()
        if (!temporary.renameTo(target)) throw IOException("Impossible de préparer l'APK.")
        target
    } finally {
        connection.disconnect()
        temporary.delete()
    }
}

@Suppress("DEPRECATION")
@Composable
fun UpdateDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }
    var release by remember { mutableStateOf<GameHubRelease?>(null) }
    var apk by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Recherche de la dernière version sur GitHub…") }

    LaunchedEffect(Unit) {
        try {
            val latest = withContext(Dispatchers.IO) { fetchLatestRelease() }
            status = when {
                latest == null -> "Aucune version n'est encore publiée sur GitHub."
                latest.versionCode <= current.longVersionCode -> "GameHub est déjà à jour."
                else -> {
                    release = latest
                    "La version ${latest.tag} est disponible. Télécharge-la depuis GitHub."
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = e.message ?: "Impossible de vérifier les mises à jour."
        } finally {
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Mettre à jour GameHub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Version installée : ${current.versionName ?: current.longVersionCode}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(status, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            val file = apk
            val available = release
            when {
                busy -> Unit
                file != null -> GameButton(onClick = {
                    try {
                        if (!ctx.packageManager.canRequestPackageInstalls()) {
                            status = "Autorise GameHub à installer des applications dans les réglages Android, puis reviens ici et appuie sur Installer."
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                        } else {
                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                            onDismiss()
                        }
                    } catch (e: Exception) {
                        status = e.message ?: "Impossible d'ouvrir l'installateur Android."
                    }
                }) { Text("Installer") }
                available != null -> GameButton(onClick = {
                    busy = true
                    status = "Téléchargement depuis GitHub…"
                    scope.launch {
                        try {
                            apk = downloadUpdate(ctx, available)
                            status = "APK vérifié. Confirme son installation avec Android pour mettre à jour GameHub."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            status = e.message ?: "Le téléchargement a échoué."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Télécharger") }
                else -> TextButton(onClick = onDismiss) { Text("Fermer") }
            }
        },
        dismissButton = {
            if (busy || release != null || apk != null) TextButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}
