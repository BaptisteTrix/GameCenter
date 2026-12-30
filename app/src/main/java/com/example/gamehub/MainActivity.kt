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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryAddCheck
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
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
        enableEdgeToEdge()  // la couleur des icônes système suit le thème (voir GameHubTheme)
        val store = Store(this)
        if (savedInstanceState == null) shared = parseShare(intent)
        setContent {
            var theme by remember { mutableStateOf(store.theme) }
            GameHubTheme(theme) {
                var splash by rememberSaveable { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(store, sharedLink = shared, onSharedConsumed = { shared = null },
                        theme = theme, onTheme = { store.theme = it; theme = it })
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


/**
 * Remet par défaut les applis retirées, sauf si une appli ou un lien de la liste utilise encore ce paquet.
 * À appeler hors du thread UI.
 */
fun flushResets(store: Store) {
    if (store.pendingResets().isEmpty() || !Shell.available()) return
    synchronized(Controller) {
        val apps = store.load()
        store.pendingResets().forEach { pkg ->
            // Paquet encore utilisé (ex. Brave) : on ne garde que les réglages voulus par les éléments restants.
            val user = apps.firstOrNull { it.target == pkg }
            if (user == null) Controller.reset(store, pkg) else Controller.apply(store, user)
            store.clearPendingReset(pkg)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    store: Store,
    pollShizuku: Boolean = true,
    sharedLink: LinkDraft? = null,
    onSharedConsumed: () -> Unit = {},
    theme: GameTheme = GameTheme.ARCADE,
    onTheme: (GameTheme) -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    var sort by remember { mutableStateOf(store.sortMode) }
    var apps by remember { mutableStateOf(store.load().sortedFor(sort)) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var themeOpen by remember { mutableStateOf(false) }
    var updateOpen by remember { mutableStateOf(false) }
    var showShizuku by remember { mutableStateOf(false) }
    var repairPicking by remember { mutableStateOf(false) }
    var repairAsk by remember { mutableStateOf<Pair<String, String>?>(null) }  // paquet, nom
    var repairResult by remember { mutableStateOf<String?>(null) }
    val secure = viewModel<SecureRunner>()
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
        var healed = false
        while (pollShizuku) {
            shizuku = Shell.state()
            if (shizuku == ShizukuState.READY) try {
                if (!healed) {
                    val fixed = withContext(Dispatchers.IO) { Controller.healDefaults() }
                    healed = true
                    if (fixed.isNotEmpty()) scope.launch {
                        snackbar.showSnackbar("Son rétabli pour ${fixed.size} appli${if (fixed.size > 1) "s" else ""}. " +
                            "Ferme puis relance celles qui étaient muettes.", duration = SnackbarDuration.Long)
                    }
                }
                withContext(Dispatchers.IO) { flushResets(store) }
            } catch (_: ShellException) {}  // Shizuku vient de s'arrêter : on réessaiera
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

    fun refresh() { apps = store.load().sortedFor(sort) }
    fun changeSort(m: SortMode) { store.sortMode = m; sort = m; refresh() }
    /** Commandes Shizuku hors du thread UI ; si Shizuku s'arrête en route, prévient au lieu de planter. */
    suspend fun shell(block: () -> Unit) {
        try { withContext(Dispatchers.IO) { block() } } catch (_: ShellException) {
            scope.launch { snackbar.showSnackbar("Shizuku s'est interrompu : réglages peut-être incomplets") }
        }
    }
    /** Applique un réglage à toutes les applis sélectionnées : tout activer, ou tout désactiver si déjà actif partout. */
    fun bulk(netOnly: Boolean) {
        val targets = apps.filter { it.pkg in selected && !(netOnly && it.isLink) }
        if (targets.isEmpty()) return
        val enable = targets.any { if (netOnly) !it.blockNet else !it.mute }
        val updated = targets.map { if (netOnly) it.copy(blockNet = enable) else it.copy(mute = enable) }
        updated.forEach { store.save(it) }
        refresh()
        scope.launch { shell { updated.forEach { Controller.apply(store, it) } } }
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
        scope.launch { shell { Controller.apply(store, c) } }
    }
    fun play(c: AppConfig) {
        scope.launch {
            shell { Controller.prepare(store, c) }
            if (!Controller.open(ctx, c)) snackbar.showSnackbar("Impossible de lancer ${c.label}")
        }
    }
    fun isApp(key: Any): Boolean = key is String && apps.any { it.pkg == key }

    /** Retire une appli : remise à zéro immédiate si Shizuku tourne, sinon assistant automatique, sinon différée. */
    fun removeApp(c: AppConfig, withUndo: Boolean) {
        forget(c)
        when {
            Shell.available() -> {
                scope.launch { shell { flushResets(store) } }
                if (withUndo) scope.launch {
                    val r = snackbar.showSnackbar("${c.label} retiré, réglages remis par défaut",
                        actionLabel = "Annuler", duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) save(c)
                }
            }
            DevMode.hasPermission(ctx) -> secure.openCleanup(c.label, store)
            else -> scope.launch {
                snackbar.showSnackbar("${c.label} retiré. Réglages remis par défaut au prochain démarrage de Shizuku.")
            }
        }
    }

    /** Remet l'appli à zéro dans Android ET dans GameHub, sinon le prochain « Jouer » remettrait les blocages. */
    fun repair(pkg: String, label: String) {
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val phone = Controller.phoneAudio(ctx)
                    val before = Controller.diagnose(pkg)
                    store.load().filter { it.target == pkg }.forEach { store.save(it.withoutRestrictions()) }
                    Controller.forceReset(store, pkg)
                    Shell.run("am", "force-stop", pkg)
                    "$label\n\nTéléphone :\n$phone\n\nAvant :\n$before\n\nAprès :\n${Controller.diagnose(pkg)}"
                }
                repairResult = text
            } catch (_: ShellException) { snackbar.showSnackbar("Shizuku s'est interrompu : réparation incomplète") }
            refresh()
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
    val style = LocalGameStyle.current
    val arcade = style.decor == Decor.ARCADE
    val headerLine = MaterialTheme.colorScheme.outlineVariant
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // L'icône du thème n'apparaît que s'il reste de la place à côté des boutons.
                        val roomy = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale >= 380
                        if (roomy && !selecting) style.headerIcon?.let {
                            Icon(it, contentDescription = null, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (selecting) "${selected.size} sélectionnée${if (selected.size > 1) "s" else ""}" else caps("GameHub"),
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = if (arcade) MaterialTheme.colorScheme.surfaceContainerLow
                        else MaterialTheme.colorScheme.background,
                    titleContentColor = style.titleColor,
                    actionIconContentColor = style.headerAction,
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
                            Icon(if (arcade) Icons.Rounded.Checklist else Icons.Outlined.LibraryAddCheck, contentDescription = "Sélectionner plusieurs")
                        }
                        IconButton(onClick = { secure.open() }) {
                            Icon(if (arcade) Icons.Rounded.Shield else Icons.Outlined.Shield, contentDescription = "Appliquer et sécuriser")
                        }
                        ShizukuBadge(shizuku, onClick = { showShizuku = true })
                    }
                },
                scrollBehavior = scrollBehavior,
                modifier = if (!style.headerLine) Modifier else Modifier.drawWithContent {
                    drawContent()
                    val y = size.height - 0.5.dp.toPx()
                    drawLine(headerLine, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                },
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
                    GameButton(onClick = { bulk(netOnly = false) }, enabled = sel.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(if (allMuted) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(if (allMuted) "Remettre le son" else "Couper le son")
                    }
                    GameButton(onClick = { bulk(netOnly = true) }, enabled = netSel.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(if (allNet) Icons.Rounded.Wifi else Icons.Rounded.WifiOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(if (allNet) "Rétablir Internet" else "Couper Internet")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selecting) ExtendedFloatingActionButton(
                onClick = { picking = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = "Ajouter") },
                text = { Text(caps("Ajouter")) },
                containerColor = style.fab,
                contentColor = style.onFab,
                shape = style.fabShape,
                modifier = style.fabBorder?.let { Modifier.border(1.5.dp, it, style.fabShape) } ?: Modifier,
                elevation = if (style.fabBorder != null) FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
                    else FloatingActionButtonDefaults.elevation(),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(style.cellMin),
            contentPadding = PaddingValues(
                start = 14.dp, end = 14.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .gameBackdrop()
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
                    dragStart = bounds[key]?.topLeft ?: return@awaitEachGesture
                    // Déplacer n'a de sens que dans l'ordre personnalisé : les autres tris ne doivent pas l'écraser.
                    val canMove = sort == SortMode.CUSTOM
                    if (canMove) dragKey = key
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
                        if (!moved || !canMove) continue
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
                    when {
                        !moved -> editing = key
                        canMove -> store.saveOrder(apps.map { it.pkg })
                        else -> scope.launch { snackbar.showSnackbar("Choisis le tri « ${SortMode.CUSTOM.label} » pour déplacer tes applis") }
                    }
                }
            },
        ) {
            item(key = "__overview", span = full) {
                LibraryOverview(apps, onUpdate = { updateOpen = true }, onTheme = { themeOpen = true })
            }
            if (apps.isNotEmpty()) {
                item(key = "__search", span = full) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SearchField(query, { query = it }, "Rechercher un jeu…", Modifier.weight(1f))
                        SortMenu(sort, ::changeSort)
                    }
                }
                item(key = "__hint", span = full) {
                    Text(
                        "Touche pour jouer · appui long pour régler" +
                            if (sort == SortMode.CUSTOM) " · maintiens et glisse pour déplacer" else "",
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
            shizukuReady = shizuku == ShizukuState.READY,
            onChange = ::save,
            onPlay = { editing = null; play(c) },
            onStop = {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { Controller.stop(c) }
                        snackbar.showSnackbar("${c.label} arrêté")
                    } catch (_: ShellException) { snackbar.showSnackbar("Shizuku s'est interrompu : ${c.label} n'a peut-être pas été arrêté") }
                }
            },
            onRemove = {
                editing = null
                removeApp(c, withUndo = true)
            },
            onRepair = {
                editing = null
                // Pour un lien, les réglages portent sur le navigateur.
                repairAsk = c.target to if (c.isLink) "le navigateur de ${c.label}" else c.label
            },
            onUninstall = { editing = null; uninstall(c) },
            onEditLink = { editing = null; linkEdit = LinkDraft(c, c.label, c.url) },
            onDismiss = { editing = null },
        )
    }

    if (secure.isOpen) {
        SecureDialog(
            title = secure.title,
            status = secure.status,
            running = secure.running,
            onStart = { secure.start(store) },
            onDismiss = { secure.close() },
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
                val base = draft.existing ?: System.currentTimeMillis().let { AppConfig("link:$it", name, addedAt = it) }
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
                repairAsk = app.pkg to app.label
            },
            onDismiss = { repairPicking = false },
        )
    }

    repairAsk?.let { (pkg, label) ->
        AlertDialog(
            onDismissRequest = { repairAsk = null },
            title = { Text("Réparer $label ?") },
            text = {
                Text("L'appli va être fermée et tous ses réglages remis par défaut, y compris « Garder ma musique », " +
                    "le micro et Internet. Tu pourras les réactiver ensuite.")
            },
            confirmButton = { TextButton(onClick = { repairAsk = null; repair(pkg, label) }) { Text("Réparer") } },
            dismissButton = { TextButton(onClick = { repairAsk = null }) { Text("Annuler") } },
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
            dismissButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copier") } },
        )
    }

    if (themeOpen) ThemeSheet(theme, onSelect = onTheme, onDismiss = { themeOpen = false })

    if (updateOpen) UpdateDialog(onDismiss = { updateOpen = false })

    if (picking) {
        PickerDialog(
            added = apps.map { it.pkg }.toSet(),
            onToggle = { app ->
                val existing = apps.firstOrNull { it.pkg == app.pkg }
                if (existing != null) removeApp(existing, withUndo = false)
                else save(AppConfig(app.pkg, app.label, noAudioFocus = app.isGame, addedAt = System.currentTimeMillis()))
            },
            onAddAll = { selected ->
                val now = System.currentTimeMillis()
                val newConfigs = unselectedApps(selected, apps.map { it.pkg }.toSet()).map {
                    AppConfig(it.pkg, it.label, noAudioFocus = it.isGame, addedAt = now)
                }
                newConfigs.forEach { store.save(it) }
                refresh()
                scope.launch {
                    // Les réglages sont appliqués en série, comme pour un ajout individuel.
                    shell {
                        newConfigs.forEach { config ->
                            store.load().firstOrNull { it.pkg == config.pkg }?.let { Controller.apply(store, it) }
                        }
                    }
                }
            },
            onAddLink = { picking = false; linkEdit = LinkDraft(null, "", "") },
            onDismiss = { picking = false },
        )
    }
}
