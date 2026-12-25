package com.example.gamehub

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.material.icons.rounded.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    // Lien reçu via « Partager » depuis Brave (ou une autre appli).
    private var shared by mutableStateOf<LinkDraft?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val store = Store(this)
        if (savedInstanceState == null) shared = parseShare(intent)
        setContent {
            GameHubTheme {
                var splash by rememberSaveable { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(store, sharedLink = shared, onSharedConsumed = { shared = null })
                    if (splash) SplashOverlay(onFinished = { splash = false })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        parseShare(intent)?.let { shared = it }
    }

    private fun parseShare(i: Intent?): LinkDraft? {
        if (i?.action != Intent.ACTION_SEND) return null
        val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return null
        val url = Regex("""https?://\S+""").find(text)?.value ?: return null
        return LinkDraft(existing = null, name = i.getStringExtra(Intent.EXTRA_SUBJECT) ?: "", url = url)
    }
}


/** Remet par défaut les applis retirées, sauf si une appli ou un lien de la liste utilise encore ce paquet. */
fun flushResets(store: Store) {
    if (!Shell.available()) return
    val inUse = store.load().map { it.target }.toSet()
    store.pendingResets().forEach { pkg ->
        if (pkg !in inUse) Controller.reset(store, pkg)
        // Paquet encore utilisé (ex. Brave) : on ne garde que les réglages voulus par les éléments restants.
        else store.load().firstOrNull { it.target == pkg }?.let { Controller.apply(store, it) }
        store.clearPendingReset(pkg)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    store: Store,
    pollShizuku: Boolean = true,
    sharedLink: LinkDraft? = null,
    onSharedConsumed: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val snackbar = remember { SnackbarHostState() }
    var apps by remember { mutableStateOf(store.load()) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var updateOpen by remember { mutableStateOf(false) }
    var showShizuku by remember { mutableStateOf(false) }
    var secureOpen by remember { mutableStateOf(false) }
    var repairPicking by remember { mutableStateOf(false) }
    var repairResult by remember { mutableStateOf<String?>(null) }
    var secureStatus by remember { mutableStateOf<String?>(null) }
    var secureRunning by remember { mutableStateOf(false) }
    var secureTitle by remember { mutableStateOf("Appliquer et sécuriser") }
    var secureCleanup by remember { mutableStateOf(false) }
    var linkEdit by remember { mutableStateOf<LinkDraft?>(null) }
    LaunchedEffect(sharedLink) {
        if (sharedLink != null) { linkEdit = sharedLink; onSharedConsumed() }
    }
    var shizuku by remember { mutableStateOf(Shell.state()) }
    // Animation d'entrée des icônes : seulement pendant les premières secondes.
    var intro by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(2500); intro = false }

    // Glisser-déposer
    val gridState = rememberLazyGridState()
    var dragKey by remember { mutableStateOf<String?>(null) }
    var pressedKey by remember { mutableStateOf<String?>(null) }
    // Mode sélection multiple (couper le son / Internet en lot).
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    BackHandler(enabled = selecting) { selecting = false; selected = emptySet() }
    // Position réelle de chaque icône à l'écran (coordonnées racine), mesurée au placement.
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }
    fun appAt(rootPoint: Offset): String? =
        bounds.entries.firstOrNull { (k, r) -> k != dragKey && r.contains(rootPoint) }?.key
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var autoScroll by remember { mutableFloatStateOf(0f) }
    val edge = with(LocalDensity.current) { 72.dp.toPx() }

    // Suivi de l'état de Shizuku (démarrage / autorisation).
    LaunchedEffect(Unit) {
        while (pollShizuku) {
            shizuku = Shell.state()
            if (shizuku == ShizukuState.READY) flushResets(store)
            delay(2000)
        }
    }
    // Défilement automatique quand on glisse une icône vers le haut ou le bas.
    LaunchedEffect(dragKey) {
        while (dragKey != null) {
            if (autoScroll != 0f) gridState.scrollBy(autoScroll)
            delay(16)
        }
    }

    fun refresh() { apps = store.load() }
    /** Applique un réglage à toutes les applis sélectionnées : tout activer, ou tout désactiver si déjà actif partout. */
    fun bulk(netOnly: Boolean) {
        val targets = apps.filter { it.pkg in selected && !(netOnly && it.isLink) }
        if (targets.isEmpty()) return
        val enable = targets.any { if (netOnly) !it.blockNet else !it.mute }
        val updated = targets.map { if (netOnly) it.copy(blockNet = enable) else it.copy(mute = enable) }
        updated.forEach { store.save(it) }
        refresh()
        scope.launch(Dispatchers.IO) { updated.forEach { Controller.apply(store, it) } }
        scope.launch {
            val what = if (netOnly) (if (enable) "Internet coupé" else "Internet rétabli") else (if (enable) "Son coupé" else "Son rétabli")
            snackbar.showSnackbar("$what pour ${updated.size} élément${if (updated.size > 1) "s" else ""}")
        }
    }
    /** Retire une appli et remet ses réglages système par défaut (tout de suite, ou dès que Shizuku tourne). */
    fun forget(c: AppConfig) {
        store.remove(c.pkg); refresh()
        store.addPendingReset(c.target)
    }
    fun save(c: AppConfig) {
        store.save(c); refresh()
        scope.launch(Dispatchers.IO) { Controller.apply(store, c) }
    }
    fun play(c: AppConfig) {
        scope.launch {
            withContext(Dispatchers.IO) { Controller.prepare(store, c) }
            if (!Controller.open(ctx, c)) snackbar.showSnackbar("Impossible de lancer ${c.label}")
        }
    }
    fun isApp(key: Any): Boolean = key is String && apps.any { it.pkg == key }

    /**
     * cleanup = false : « Appliquer et sécuriser » (réapplique tout, coupe toujours les options dev).
     * cleanup = true  : après retrait d'une appli — remet seulement celle-ci par défaut, ne touche pas aux autres,
     *                   et ne coupe les options dev que si c'est GameHub qui les a allumées.
     */
    fun runSecure(cleanup: Boolean = false) {
        if (secureRunning) return
        secureRunning = true
        secureCleanup = cleanup
        scope.launch {
            var enabledByUs = false
            try {
                // 1. Autorisation unique (nécessite Shizuku une première fois).
                if (!DevMode.hasPermission(ctx)) {
                    if (Shell.available()) withContext(Dispatchers.IO) { DevMode.grantPermission(ctx) }
                    if (!DevMode.hasPermission(ctx)) {
                        secureStatus = "Configuration unique : démarre Shizuku, autorise GameHub, puis relance."
                        return@launch
                    }
                }
                // 2. Options développeur ON, puis attente de Shizuku.
                if (!Shell.available()) {
                    secureStatus = "Activation des options développeur…"
                    DevMode.set(ctx, true)
                    enabledByUs = true
                    delay(1500)
                    if (Shell.state() == ShizukuState.NO_PERMISSION) {
                        try { Shizuku.requestPermission(1) } catch (_: Throwable) {}
                    } else if (Shell.state() == ShizukuState.NOT_RUNNING) {
                        secureStatus = "Ouvre Shizuku et appuie sur Start (j'attends jusqu'à 90 s)…"
                        Controller.open(ctx, "moe.shizuku.privileged.api")
                    }
                    var waited = 0
                    while (!Shell.available() && waited < 90) { delay(1000); waited++ }
                    if (!Shell.available()) {
                        secureStatus = "Shizuku n'a pas démarré. Les options développeur sont restées activées : " +
                            "réessaie, ou coupe-les à la main."
                        return@launch
                    }
                    // Revient sur GameHub.
                    ctx.startActivity(
                        android.content.Intent(ctx, MainActivity::class.java)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                }
                // 3. Travail avec Shizuku.
                if (cleanup) {
                    secureStatus = "Remise à zéro de l'appli retirée…"
                    withContext(Dispatchers.IO) { flushResets(store) }  // les autres applis ne sont pas touchées
                } else {
                    secureStatus = "Application des réglages (${apps.size})…"
                    withContext(Dispatchers.IO) { flushResets(store); apps.forEach { Controller.apply(store, it) } }
                }
                // 4. Options développeur OFF.
                if (!cleanup || enabledByUs) {
                    secureStatus = "Désactivation des options développeur…"
                    delay(500)
                    DevMode.set(ctx, false)
                }
                secureStatus = if (cleanup) "Terminé ✓ L'appli retirée est remise à zéro, les autres sont inchangées."
                    else "Terminé ✓ Réglages appliqués, options développeur coupées. Tu peux ouvrir ta banque."
            } catch (e: Throwable) {
                secureStatus = "Erreur : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                secureRunning = false
            }
        }
    }

    /** Retire une appli : remise à zéro immédiate si Shizuku tourne, sinon assistant automatique, sinon différée. */
    fun removeApp(c: AppConfig, withUndo: Boolean) {
        forget(c)
        when {
            Shell.available() -> {
                scope.launch(Dispatchers.IO) { flushResets(store) }
                if (withUndo) scope.launch {
                    val r = snackbar.showSnackbar("${c.label} retiré, réglages remis par défaut",
                        actionLabel = "Annuler", duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) save(c)
                }
            }
            DevMode.hasPermission(ctx) -> {
                secureTitle = "Nettoyage de ${c.label}"
                secureStatus = "Démarrage…"
                secureOpen = true
                runSecure(cleanup = true)
            }
            else -> scope.launch {
                snackbar.showSnackbar("${c.label} retiré. Réglages remis par défaut au prochain démarrage de Shizuku.")
            }
        }
    }

    // Désinstallation : on ne retire l'appli de la bibliothèque que si elle a vraiment disparu (l'utilisateur peut annuler).
    var uninstalling by rememberSaveable { mutableStateOf<String?>(null) }
    val uninstaller = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val pkg = uninstalling
        uninstalling = null
        if (pkg != null && !Controller.isInstalled(ctx, pkg)) {
            val label = apps.find { it.pkg == pkg }?.label ?: pkg
            store.forgetUninstalled(pkg); refresh()
            scope.launch { snackbar.showSnackbar("$label désinstallé") }
        }
    }
    fun uninstall(c: AppConfig) {
        uninstalling = c.pkg
        try { uninstaller.launch(Controller.uninstallIntent(c.pkg)) } catch (e: Exception) {
            uninstalling = null
            scope.launch { snackbar.showSnackbar("Impossible de désinstaller ${c.label}") }
        }
    }

    val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(if (selecting) "${selected.size} sélectionnée${if (selected.size > 1) "s" else ""}" else "GameHub",
                        fontWeight = FontWeight.ExtraBold, maxLines = 1)
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.primary,
                ),
                actions = {
                    if (selecting) {
                        IconButton(onClick = { selected = shown.map { it.pkg }.toSet() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Tout sélectionner")
                        }
                        IconButton(onClick = { selecting = false; selected = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Quitter la sélection")
                        }
                    } else {
                        IconButton(onClick = { selecting = true; selected = emptySet() }) {
                            Icon(Icons.Rounded.Checklist, contentDescription = "Sélectionner plusieurs")
                        }
                        IconButton(onClick = { secureTitle = "Appliquer et sécuriser"; secureCleanup = false; secureOpen = true }) {
                            Icon(Icons.Rounded.Shield, contentDescription = "Appliquer et sécuriser")
                        }
                        ShizukuBadge(shizuku, onClick = { showShizuku = true })
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            if (selecting) Surface(tonalElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                val sel = apps.filter { it.pkg in selected }
                val allMuted = sel.isNotEmpty() && sel.all { it.mute }
                val netSel = sel.filter { !it.isLink }
                val allNet = netSel.isNotEmpty() && netSel.all { it.blockNet }
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(onClick = { bulk(netOnly = false) }, enabled = sel.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(if (allMuted) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(if (allMuted) "Remettre le son" else "Couper le son")
                    }
                    Button(onClick = { bulk(netOnly = true) }, enabled = netSel.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(if (allNet) Icons.Rounded.Wifi else Icons.Rounded.WifiOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(if (allNet) "Rétablir Internet" else "Couper Internet")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selecting) ExtendedFloatingActionButton(
                onClick = { picking = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Ajouter") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(80.dp),
            contentPadding = PaddingValues(
                start = 14.dp, end = 14.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .arenaBackdrop()
                .onGloballyPositioned { gridOrigin = it.positionInRoot() }
                .pointerInput(Unit) {
                // Tout est géré ici, en passe Initial (avant le défilement de la grille) :
                // toucher = jouer, appui long = réglages, appui long + glisser = déplacer.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val key = appAt(gridOrigin + down.position) ?: return@awaitEachGesture
                    if (!isApp(key)) return@awaitEachGesture

                    pressedKey = key
                    var tapped = false
                    var cancelled = false
                    val waited = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null || ch.isConsumed) { cancelled = true; break }
                            if (!ch.pressed) { ch.consume(); tapped = true; break }
                            // Le doigt bouge : c'est un défilement, on laisse la grille le gérer.
                            if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                cancelled = true; break
                            }
                        }
                    }
                    pressedKey = null
                    if (tapped) {
                        if (selecting) selected = if (key in selected) selected - key else selected + key
                        else apps.find { it.pkg == key }?.let { play(it) }
                        return@awaitEachGesture
                    }
                    // En mode sélection : un appui long coche l'élément, sans réglages ni déplacement.
                    if (!cancelled && waited == null && selecting) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        selected = selected + key
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            if (!ch.pressed) break
                        }
                        return@awaitEachGesture
                    }
                    if (cancelled || waited != null) return@awaitEachGesture

                    // Appui long atteint.
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    dragKey = key
                    dragStart = bounds[key]?.topLeft ?: return@awaitEachGesture
                    dragDelta = Offset.Zero
                    var moved = false
                    val slop = 12.dp.toPx()
                    var waitLayout: Rect? = null  // position avant le dernier échange

                    while (true) {
                        // Passe Initial : on consomme avant l'icône, pour qu'elle ne lance pas l'appli au relâchement.
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) { ch.consume(); break }
                        dragDelta += ch.positionChange()
                        ch.consume()
                        if (dragDelta.getDistance() > slop) moved = true
                        autoScroll = when {
                            ch.position.y < edge -> -14f
                            ch.position.y > size.height - edge -> 14f
                            else -> 0f
                        }
                        if (!moved) continue
                        val cur = bounds[key] ?: continue
                        // Après un échange, on attend que la grille ait replacé l'icône avant d'en chercher un autre.
                        if (cur == waitLayout) continue
                        waitLayout = null
                        val center = dragStart + dragDelta + Offset(cur.width / 2f, cur.height / 2f)
                        val target = appAt(center) ?: continue
                        val list = apps.toMutableList()
                        val from = list.indexOfFirst { it.pkg == key }
                        val to = list.indexOfFirst { it.pkg == target }
                        if (from >= 0 && to >= 0) { list.add(to, list.removeAt(from)); apps = list; waitLayout = cur }
                    }

                    autoScroll = 0f
                    dragKey = null
                    if (moved) store.saveOrder(apps.map { it.pkg }) else editing = key
                }
            },
        ) {
            item(key = "__overview", span = full) {
                LibraryOverview(apps, onUpdate = { updateOpen = true })
            }
            if (apps.isNotEmpty()) {
                item(key = "__search", span = full) {
                    SearchField(query, { query = it }, "Rechercher dans mes applis")
                }
                item(key = "__hint", span = full) {
                    Text(
                        "Touche pour jouer · appui long pour régler · maintiens et glisse pour déplacer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (apps.isEmpty()) item(key = "__empty", span = full) { EmptyState() }
            else if (shown.isEmpty()) item(key = "__none", span = full) {
                Text("Aucun résultat pour « $query »", Modifier.fillMaxWidth().padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            itemsIndexed(shown, key = { _, c -> c.pkg }) { index, c ->
                val dragging = dragKey == c.pkg
                DisposableEffect(c.pkg) { onDispose { bounds.remove(c.pkg) } }
                val measure = Modifier.onGloballyPositioned {
                    bounds[c.pkg] = Rect(it.positionInRoot(), it.size.toSize())
                }
                LauncherIcon(
                    c,
                    pressed = pressedKey == c.pkg,
                    selecting = selecting, selected = c.pkg in selected,
                    enterIndex = if (intro) index else -1,
                    modifier = if (dragging) Modifier
                        .zIndex(1f)
                        .then(measure)
                        .graphicsLayer {
                            val base = bounds[c.pkg]?.topLeft ?: dragStart
                            val t = dragStart + dragDelta - base
                            translationX = t.x
                            translationY = t.y
                            scaleX = 1.15f
                            scaleY = 1.15f
                            alpha = 0.9f
                        }
                    // Pas d'animation pendant le glisser : les positions mesurées restent exactes.
                    else (if (dragKey == null) Modifier.animateItem() else Modifier).then(measure),
                )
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
                removeApp(c, withUndo = true)
            },
            onUninstall = { editing = null; uninstall(c) },
            onEditLink = { editing = null; linkEdit = LinkDraft(c, c.label, c.url) },
            onDismiss = { editing = null },
        )
    }

    if (secureOpen) {
        SecureDialog(
            title = secureTitle,
            status = secureStatus,
            running = secureRunning,
            onStart = { runSecure(secureCleanup) },
            onDismiss = { secureOpen = false; secureStatus = null; secureTitle = "Appliquer et sécuriser"; secureCleanup = false },
        )
    }

    if (showShizuku) {
        ShizukuSheet(
            state = shizuku,
            onAuthorize = { try { Shizuku.requestPermission(1) } catch (_: Throwable) {} },
            onOpenShizuku = {
                if (!Controller.open(ctx, "moe.shizuku.privileged.api"))
                    scope.launch { snackbar.showSnackbar("Shizuku n'est pas installé") }
            },
            onRepair = { showShizuku = false; repairPicking = true },
            onDismiss = { showShizuku = false },
        )
    }

    linkEdit?.let { draft ->
        LinkDialog(
            draft = draft,
            onSave = { name, url, browser ->
                val base = draft.existing ?: AppConfig("link:${System.currentTimeMillis()}", name)
                save(base.copy(label = name, url = url, browser = browser))
                linkEdit = null
            },
            onDismiss = { linkEdit = null },
        )
    }

    if (repairPicking) {
        PickerDialog(
            added = emptySet(),
            title = "Réparer quelle appli ?",
            showLink = false,
            onAddLink = {},
            onToggle = { app ->
                repairPicking = false
                scope.launch {
                    val text = withContext(Dispatchers.IO) {
                        val before = Controller.diagnose(app.pkg)
                        Controller.forceReset(store, app.pkg)
                        Shell.run("am", "force-stop", app.pkg)
                        "${app.label}\n\nAvant :\n$before\n\nAprès :\n${Controller.diagnose(app.pkg)}"
                    }
                    repairResult = text
                }
            },
            onDismiss = { repairPicking = false },
        )
    }

    repairResult?.let { text ->
        AlertDialog(
            onDismissRequest = { repairResult = null },
            title = { Text("Réparation terminée") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    Spacer(Modifier.height(8.dp))
                    Text("L'appli a été fermée. Relance-la et vérifie le son.", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = { repairResult = null }) { Text("OK") } },
        )
    }

    if (updateOpen) UpdateDialog(onDismiss = { updateOpen = false })

    if (picking) {
        PickerDialog(
            added = apps.map { it.pkg }.toSet(),
            onToggle = { app ->
                val existing = apps.firstOrNull { it.pkg == app.pkg }
                if (existing != null) removeApp(existing, withUndo = false)
                else save(AppConfig(app.pkg, app.label, noAudioFocus = app.isGame))
            },
            onAddAll = { selected ->
                val newConfigs = unselectedApps(selected, apps.map { it.pkg }.toSet()).map {
                    AppConfig(it.pkg, it.label, noAudioFocus = it.isGame)
                }
                newConfigs.forEach { store.save(it) }
                refresh()
                scope.launch(Dispatchers.IO) {
                    // Les réglages sont appliqués en série, comme pour un ajout individuel.
                    newConfigs.forEach { config ->
                        store.load().firstOrNull { it.pkg == config.pkg }?.let { Controller.apply(store, it) }
                    }
                }
            },
            onAddLink = { picking = false; linkEdit = LinkDraft(null, "", "") },
            onDismiss = { picking = false },
        )
    }
}
