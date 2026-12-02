package com.example.gamehub

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface { Home(store) } } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Home(store: Store) {
        var apps by remember { mutableStateOf(store.load()) }
        var edit by remember { mutableStateOf<AppConfig?>(null) }
        var picking by remember { mutableStateOf(false) }
        var ready by remember { mutableStateOf(Shell.available()) }

        fun update(c: AppConfig) {
            store.save(c); apps = store.load(); edit = c
            thread { Controller.apply(c) }
        }

        Scaffold(
            topBar = { TopAppBar(title = { Text("GameHub") }) },
            floatingActionButton = { FloatingActionButton({ picking = true }) { Icon(Icons.Default.Add, "Ajouter") } },
        ) { pad ->
            Column(Modifier.padding(pad).padding(16.dp)) {
                if (!ready) {
                    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Shizuku requis pour couper le son / bloquer le focus audio.")
                            Text("1) Installe et démarre Shizuku (débogage sans fil).", style = MaterialTheme.typography.bodySmall)
                            Button({
                                try { Shizuku.requestPermission(1) } catch (_: Throwable) {}
                                ready = Shell.available()
                            }) { Text("Autoriser / revérifier") }
                        }
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(apps, key = { it.pkg }) { c ->
                        Card(Modifier.fillMaxWidth().clickable { edit = c }) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.label, style = MaterialTheme.typography.titleMedium)
                                    Text(buildList {
                                        if (c.mute) add("Muet"); if (c.noAudioFocus) add("Sans focus audio")
                                        if (c.blockMic) add("Micro bloqué"); if (c.dnd) add("NPD")
                                    }.joinToString(" · ").ifEmpty { "Réglages par défaut" },
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton({ thread { Controller.launch(this@MainActivity, c) } }) {
                                    Icon(Icons.Default.PlayArrow, "Lancer")
                                }
                            }
                        }
                    }
                }
            }
        }

        edit?.let { c ->
            ModalBottomSheet({ edit = null }) {
                Column(Modifier.padding(16.dp).padding(bottom = 24.dp)) {
                    Text(c.label, style = MaterialTheme.typography.titleLarge)
                    Toggle("Couper le son de l'appli", c.mute) { update(c.copy(mute = it)) }
                    Toggle("Bloquer le focus audio (Spotify continue)", c.noAudioFocus) { update(c.copy(noAudioFocus = it)) }
                    Toggle("Bloquer le micro", c.blockMic) { update(c.copy(blockMic = it)) }
                    Toggle("Interdire l'arrière-plan", c.restrictBackground) { update(c.copy(restrictBackground = it)) }
                    Toggle("Ne pas déranger au lancement", c.dnd) { update(c.copy(dnd = it)) }
                    Text("Mode jeu", Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("standard", "performance", "battery").forEach { m ->
                            FilterChip(c.gameMode == m, { update(c.copy(gameMode = m)) }, { Text(m) })
                        }
                    }
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ thread { Controller.stop(c) } }) { Text("Forcer l'arrêt") }
                        OutlinedButton({ store.remove(c.pkg); apps = store.load(); edit = null }) { Text("Retirer") }
                    }
                }
            }
        }

        if (picking) {
            val installed = remember {
                packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { packageManager.getLaunchIntentForPackage(it.packageName) != null }
                    .map { it.packageName to packageManager.getApplicationLabel(it).toString() }
                    .sortedBy { it.second.lowercase() }
            }
            AlertDialog(
                onDismissRequest = { picking = false },
                confirmButton = { TextButton({ picking = false }) { Text("Fermer") } },
                title = { Text("Ajouter une appli") },
                text = {
                    LazyColumn {
                        items(installed) { (pkg, label) ->
                            Text(label, Modifier.fillMaxWidth().clickable {
                                store.save(AppConfig(pkg, label)); apps = store.load(); picking = false
                            }.padding(12.dp))
                        }
                    }
                },
            )
        }
    }

    @Composable
    private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f)); Switch(value, onChange)
        }
    }
}
