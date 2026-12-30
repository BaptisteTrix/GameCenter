package com.example.gamehub

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val pkg: String, val label: String, val isGame: Boolean)

internal fun filterInstalledApps(apps: List<InstalledApp>, query: String, gamesOnly: Boolean): List<InstalledApp> =
    apps.filter { (!gamesOnly || it.isGame) && (query.isBlank() || it.label.contains(query, ignoreCase = true)) }

internal fun unselectedApps(shown: List<InstalledApp>, added: Set<String>): List<InstalledApp> =
    shown.filterNot { it.pkg in added }

@Suppress("DEPRECATION")
fun loadInstalledApps(ctx: Context): List<InstalledApp> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != ctx.packageName }
        .map { ai ->
            InstalledApp(
                pkg = ai.packageName,
                label = pm.getApplicationLabel(ai).toString(),
                isGame = ai.category == ApplicationInfo.CATEGORY_GAME ||
                    (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0,
            )
        }
        .sortedBy { it.label.lowercase() }
}

data class Browser(val pkg: String, val label: String)

/** Navigateurs installés (Brave en premier s'il est là). */
fun loadBrowsers(ctx: Context): List<Browser> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
    return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }
        .distinct()
        .map { Browser(it, try { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() } catch (e: Exception) { it }) }
        .sortedWith(compareBy<Browser>({ it.pkg != BRAVE }, { it.label.lowercase() }))
}

/** Fenêtre de création / modification d'un lien web. */
@Composable
fun LinkDialog(draft: LinkDraft, onSave: (name: String, url: String, browser: String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val browsers by produceState<List<Browser>?>(null) {
        value = withContext(Dispatchers.IO) { loadBrowsers(ctx) }
    }
    var name by remember { mutableStateOf(draft.name) }
    var url by remember { mutableStateOf(draft.url) }
    var browser by remember { mutableStateOf(draft.existing?.browser ?: "") }
    // Par défaut : Brave s'il est installé, sinon le premier navigateur trouvé.
    LaunchedEffect(browsers) {
        val list = browsers
        if (browser.isEmpty() && !list.isNullOrEmpty()) browser = list.first().pkg
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
        title = { Text(if (draft.existing == null) "Ajouter un lien" else "Modifier le lien") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Adresse") }, placeholder = { Text("exemple.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Nom") },
                    placeholder = { Text(defaultLinkName(normalizeUrl(url)).ifEmpty { "Mon site" }) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Text("Ouvrir avec", style = MaterialTheme.typography.labelLarge)
                val list = browsers
                when {
                    list == null -> CircularProgressIndicator(Modifier.padding(8.dp))
                    list.isEmpty() -> Text("Aucun navigateur trouvé : le lien s'ouvrira avec celui par défaut.",
                        style = MaterialTheme.typography.bodySmall)
                    else -> list.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = browser == b.pkg, role = Role.RadioButton, onClick = { browser = b.pkg })
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = browser == b.pkg, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            AppIcon(b.pkg, 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(b.label)
                        }
                    }
                }
                if (list != null && list.none { it.pkg == BRAVE }) Text(
                    "Brave n'est pas installé.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = {
                    val u = normalizeUrl(url)
                    onSave(name.trim().ifEmpty { defaultLinkName(u) }, u, browser)
                },
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Sélecteur plein écran : recherche, filtre « Jeux », ajout/retrait en un tap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerDialog(
    added: Set<String>,
    onToggle: (InstalledApp) -> Unit,
    onAddLink: () -> Unit,
    onDismiss: () -> Unit,
    title: String = "Ajouter des applis",
    showLink: Boolean = true,
    onAddAll: ((List<InstalledApp>) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val installed by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { loadInstalledApps(ctx) }
    }
    var query by remember { mutableStateOf("") }
    var gamesOnly by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopAppBar(
                    title = { Text(title, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Fermer") }
                    },
                    actions = { TextButton(onClick = onDismiss) { Text("Terminé", color = MaterialTheme.colorScheme.primary) } },
                )
                if (showLink) ListItem(
                    headlineContent = { Text("Ajouter un lien web") },
                    supportingContent = { Text("Un site ou un jeu en ligne, ouvert dans Brave") },
                    leadingContent = {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        }
                    },
                    trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onAddLink),
                )
                SearchField(query, { query = it }, "Rechercher une appli", Modifier.padding(horizontal = 16.dp))
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !gamesOnly, onClick = { gamesOnly = false }, label = { Text("Toutes") },
                        leadingIcon = { Icon(Icons.Rounded.Apps, null, Modifier.size(18.dp)) })
                    FilterChip(selected = gamesOnly, onClick = { gamesOnly = true }, label = { Text("Jeux") },
                        leadingIcon = { Icon(Icons.Rounded.SportsEsports, null, Modifier.size(18.dp)) })
                }
                val list = installed
                if (list == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val shown = filterInstalledApps(list, query, gamesOnly)
                    if (onAddAll != null) {
                        val missing = unselectedApps(shown, added)
                        FilledTonalButton(
                            onClick = { onAddAll(missing) },
                            enabled = missing.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Rounded.DoneAll, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (shown.isNotEmpty() && missing.isEmpty()) "Tout est sélectionné"
                                else if (missing.isEmpty()) "Tout sélectionner"
                                else "Tout sélectionner (${missing.size})",
                            )
                        }
                    }
                    if (shown.isEmpty()) {
                        Text(
                            if (gamesOnly) "Aucun jeu détecté. Essaie « Toutes »." else "Aucun résultat",
                            Modifier.padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(shown, key = { it.pkg }) { app ->
                            val isAdded = app.pkg in added
                            val sub: (@Composable () -> Unit)? = if (app.isGame) { { Text("Jeu") } } else null
                            ListItem(
                                headlineContent = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
                                supportingContent = sub,
                                leadingContent = { AppIcon(app.pkg, 44.dp) },
                                trailingContent = {
                                    if (isAdded) Icon(Icons.Rounded.CheckCircle, "Ajoutée", tint = MaterialTheme.colorScheme.primary)
                                    else Icon(Icons.Rounded.AddCircleOutline, "Ajouter", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                colors = ListItemDefaults.colors(
                                    containerColor = if (isAdded) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                    .border(
                                        1.dp,
                                        if (isAdded) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable { onToggle(app) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Assistant « Appliquer et sécuriser » : options dev ON → Shizuku → réglages → options dev OFF. */
@Composable
fun SecureDialog(title: String, status: String?, running: Boolean, onStart: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(title) },
        text = {
            Column {
                if (status == null) {
                    Text("En un tap, GameHub :")
                    Spacer(Modifier.height(8.dp))
                    Text("1. active les options développeur")
                    Text("2. attend que Shizuku démarre")
                    Text("3. applique les réglages de toutes tes applis")
                    Text("4. coupe les options développeur")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Ensuite, ton appli bancaire peut s'ouvrir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        if (running) Spacer(Modifier.width(12.dp))
                        Text(status)
                    }
                }
            }
        },
        confirmButton = {
            if (!running) Button(onClick = onStart) { Text(if (status == null) "Lancer" else "Relancer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !running) { Text("Fermer") }
        },
    )
}

/** Feuille de réglages d'une appli. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    c: AppConfig,
    shizukuReady: Boolean,
    onChange: (AppConfig) -> Unit,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onRemove: () -> Unit,
    onUninstall: () -> Unit,
    onRepair: () -> Unit,
    onEditLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF20344C), Color(0xFF292043))))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ItemIcon(c, 60.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (c.isLink) c.url else c.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPlay, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Jouer")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Arrêter")
                }
            }
            if (c.isLink) {
                OutlinedButton(onClick = onEditLink, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Modifier le lien")
                }
                Text(
                    "Les réglages ci-dessous s'appliquent à tout le navigateur, pas seulement à ce lien.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                )
            }
            if (!shizukuReady) Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Shizuku n'est pas actif : tes changements sont enregistrés, mais pas appliqués. " +
                        "Démarre Shizuku, puis lance l'appli avec « Jouer ».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

            SectionTitle("Audio")
            SettingRow(Icons.Rounded.MusicNote, "Garder ma musique",
                "Le jeu ne coupe plus Spotify ou ton lecteur", c.noAudioFocus) { onChange(c.copy(noAudioFocus = it)) }
            SettingRow(Icons.Rounded.VolumeOff, "Couper le son du jeu",
                "Aucun son ne sort de cette appli", c.mute) { onChange(c.copy(mute = it)) }

            SectionTitle("Confidentialité et système")
            SettingRow(Icons.Rounded.MicOff, "Bloquer le micro",
                "Refuse l'accès au micro (chat vocal…)", c.blockMic) { onChange(c.copy(blockMic = it)) }
            SettingRow(Icons.Rounded.Block, "Interdire l'arrière-plan",
                "Économise la batterie quand l'appli est fermée", c.restrictBackground) { onChange(c.copy(restrictBackground = it)) }
            SettingRow(Icons.Rounded.DoNotDisturbOn, "Ne pas déranger",
                "Activé au lancement, désactivé avec « Arrêter »", c.dnd) { onChange(c.copy(dnd = it)) }

            if (!c.isLink) {
                SectionTitle("Réseau")
                SettingRow(Icons.Rounded.WifiOff, "Couper Internet (plus de pubs)",
                    "Bloque le Wi-Fi et les données de cette appli. Les jeux en ligne ne marcheront plus.", c.blockNet) { onChange(c.copy(blockNet = it)) }
            }

            SectionTitle("Mode jeu")
            val modes = listOf("standard" to "Standard", "performance" to "Perf.", "battery" to "Batterie")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                modes.forEachIndexed { i, (key, label) ->
                    SegmentedButton(
                        selected = c.gameMode == key,
                        onClick = { onChange(c.copy(gameMode = key)) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(label) }
                }
            }
            Text(
                "Selon ton téléphone, ce réglage peut ne pas avoir d'effet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )

            SectionTitle("Dépannage")
            OutlinedButton(
                onClick = onRepair,
                enabled = shizukuReady && c.target.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.Build, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Réparer cette appli")
            }
            Text(
                if (shizukuReady) "Plus de son, micro ou Internet bloqué ? Remet tous les réglages de l'appli par défaut."
                else "Démarre Shizuku pour pouvoir réparer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )

            SectionTitle("Supprimer")
            OutlinedButton(
                onClick = onRemove,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.RemoveCircleOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Retirer de la bibliothèque")
            }
            // Un lien web n'est pas une appli installée : rien à désinstaller.
            if (!c.isLink) {
                val ctx = LocalContext.current
                val canUninstall = remember(c.pkg) { Controller.canUninstall(ctx, c.pkg) }
                Button(
                    onClick = onUninstall,
                    enabled = canUninstall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Désinstaller du téléphone")
                }
                if (!canUninstall) Text(
                    "Appli système ou déjà désinstallée : seul le retrait de la bibliothèque est possible.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
        }
    }
}
