package com.example.gamehub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(this)
        setContent { GameHubTheme { HomeScreen(store) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var apps by remember { mutableStateOf(store.load()) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var shizuku by remember { mutableStateOf(Shell.state()) }

    // Suivi de l'état de Shizuku (démarrage / autorisation).
    LaunchedEffect(Unit) {
        while (true) { shizuku = Shell.state(); delay(2000) }
    }

    fun refresh() { apps = store.load() }
    fun save(c: AppConfig) {
        store.save(c); refresh()
        scope.launch(Dispatchers.IO) { Controller.apply(c) }
    }
    fun play(c: AppConfig) = scope.launch {
        withContext(Dispatchers.IO) { Controller.prepare(c) }
        if (!Controller.open(ctx, c.pkg)) snackbar.showSnackbar("Impossible de lancer ${c.label}")
    }

    val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("GameHub") },
                actions = { ShizukuBadge(shizuku) },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picking = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Ajouter") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 4.dp,
                bottom = pad.calculateBottomPadding() + 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shizuku != ShizukuState.READY) item(span = full) {
                ShizukuCard(
                    state = shizuku,
                    onAuthorize = {
                        try { Shizuku.requestPermission(1) } catch (_: Throwable) {}
                    },
                    onOpenShizuku = {
                        if (!Controller.open(ctx, "moe.shizuku.privileged.api"))
                            scope.launch { snackbar.showSnackbar("Shizuku n'est pas installé") }
                    },
                )
            }
            if (apps.isNotEmpty()) item(span = full) {
                SearchField(query, { query = it }, "Rechercher dans mes applis")
            }
            if (apps.isEmpty()) item(span = full) { EmptyState() }
            else if (shown.isEmpty()) item(span = full) {
                Text("Aucun résultat pour « $query »", Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown, key = { it.pkg }) { c ->
                AppTile(c, onOpen = { editing = c.pkg }, onPlay = { play(c) })
            }
        }
    }

    apps.find { it.pkg == editing }?.let { c ->
        SettingsSheet(
            c = c,
            onChange = ::save,
            onPlay = { editing = null; play(c) },
            onStop = {
                scope.launch(Dispatchers.IO) { Controller.stop(c) }
                scope.launch { snackbar.showSnackbar("${c.label} arrêté") }
            },
            onRemove = {
                editing = null
                store.remove(c.pkg); refresh()
                scope.launch {
                    val r = snackbar.showSnackbar("${c.label} retiré", actionLabel = "Annuler", duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) { store.save(c); refresh() }
                }
            },
            onDismiss = { editing = null },
        )
    }

    if (picking) {
        PickerDialog(
            added = apps.map { it.pkg }.toSet(),
            onToggle = { app ->
                if (apps.any { it.pkg == app.pkg }) { store.remove(app.pkg); refresh() }
                else save(AppConfig(app.pkg, app.label))
            },
            onDismiss = { picking = false },
        )
    }
}
