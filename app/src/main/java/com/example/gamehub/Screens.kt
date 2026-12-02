package com.example.gamehub

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val pkg: String, val label: String, val isGame: Boolean)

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

/** Sélecteur plein écran : recherche, filtre « Jeux », ajout/retrait en un tap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerDialog(added: Set<String>, onToggle: (InstalledApp) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val installed by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { loadInstalledApps(ctx) }
    }
    var query by remember { mutableStateOf("") }
    var gamesOnly by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopAppBar(
                    title = { Text("Ajouter des applis") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Fermer") }
                    },
                    actions = { TextButton(onClick = onDismiss) { Text("Terminé") } },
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
                    val shown = list.filter {
                        (!gamesOnly || it.isGame) && (query.isBlank() || it.label.contains(query, ignoreCase = true))
                    }
                    if (shown.isEmpty()) {
                        Text(
                            if (gamesOnly) "Aucun jeu détecté. Essaie « Toutes »." else "Aucun résultat",
                            Modifier.padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(shown, key = { it.pkg }) { app ->
                            val isAdded = app.pkg in added
                            val sub: (@Composable () -> Unit)? = if (app.isGame) { { Text("Jeu") } } else null
                            ListItem(
                                headlineContent = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = sub,
                                leadingContent = { AppIcon(app.pkg, 44.dp) },
                                trailingContent = {
                                    if (isAdded) Icon(Icons.Rounded.CheckCircle, "Ajoutée", tint = MaterialTheme.colorScheme.primary)
                                    else Icon(Icons.Rounded.AddCircleOutline, "Ajouter", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                modifier = Modifier.clickable { onToggle(app) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Feuille de réglages d'une appli. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    c: AppConfig,
    onChange: (AppConfig) -> Unit,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(c.pkg, 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(c.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Jouer")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Arrêter")
                }
            }
            HorizontalDivider()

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

            TextButton(
                onClick = onRemove,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Retirer de GameHub")
            }
        }
    }
}
