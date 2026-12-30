package com.example.gamehub

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun LibraryOverview(apps: List<AppConfig>, onUpdate: () -> Unit, onTheme: () -> Unit) {
    val links = apps.count { it.isLink }
    val installed = apps.size - links
    val summary = buildList {
        add("$installed " + if (installed == 1) "application" else "applications")
        if (links > 0) add("$links " + if (links == 1) "lien web" else "liens web")
    }.joinToString("  •  ")
    val s = LocalGameStyle.current
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().heroCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(s.corner * 0.7f)).background(c.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.GridView, null, Modifier.size(28.dp), tint = c.primary) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(caps("Ma bibliothèque"), style = MaterialTheme.typography.titleLarge,
                    color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            val update: @Composable RowScope.() -> Unit = {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(caps("Mettre à jour"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val outline = ButtonDefaults.outlinedButtonColors(contentColor = c.primary)
            val border = BorderStroke(1.dp, if (s.filledUpdate) s.cardBorder else s.heroBorder)
            if (s.filledUpdate) Button(onUpdate, Modifier.weight(1f), shape = s.control, contentPadding = padding, content = update)
            else OutlinedButton(onUpdate, Modifier.weight(1f), shape = s.control, border = border, colors = outline,
                contentPadding = padding, content = update)
            OutlinedButton(onTheme, shape = s.control, border = border, colors = outline, contentPadding = padding) {
                Icon(Icons.Rounded.Palette, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(caps("Thème"), maxLines = 1)
            }
        }
    }
}

/**
 * Écran de démarrage animé : halo qui pulse, logo qui apparaît en ressort, titre qui monte,
 * puis fondu vers l'appli. [onFinished] est appelé quand l'overlay peut être retiré.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val c = MaterialTheme.colorScheme
    // Un thème « à plat » : ni halo, ni dégradé.
    val flat = LocalGameStyle.current.uppercase
    val logo = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val overlay = remember { Animatable(1f) }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val halo by pulse.animateFloat(
        0.85f, 1.25f,
        infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "halo",
    )
    val spin by pulse.animateFloat(
        0f, 360f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "spin",
    )
    LaunchedEffect(Unit) {
        logo.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 180f))
        title.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        delay(550)
        overlay.animateTo(0f, tween(450))
        onFinished()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = overlay.value }
            .background(c.background)
            .background(Brush.radialGradient(listOf(c.primary.copy(alpha = if (flat) 0f else 0.35f), Color.Transparent)))
            // Absorbe les touches pendant l'animation.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(150.dp)
                       .graphicsLayer { scaleX = halo * logo.value; scaleY = halo * logo.value; alpha = 0.55f }
                        .background(
                            Brush.radialGradient(listOf(c.secondary.copy(alpha = if (flat) 0f else 0.7f), Color.Transparent)),
                            CircleShape,
                        )
                )
                Box(
                    Modifier.size(128.dp)
                       .graphicsLayer { rotationZ = spin; alpha = logo.value }
                        .border(3.dp, Brush.sweepGradient(listOf(c.primary, c.secondary, Color.Transparent, c.primary)), CircleShape)
                )
                Box(
                    Modifier.size(104.dp)
                       .graphicsLayer {
                            scaleX = logo.value; scaleY = logo.value
                            rotationZ = (1f - logo.value) * -40f
                            alpha = logo.value.coerceIn(0f, 1f)
                        }
                        .background(if (flat) SolidColor(c.primary) else Brush.linearGradient(listOf(c.primary, c.tertiary)), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SportsEsports, null, Modifier.size(58.dp), tint = c.onPrimary)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                caps("GameHub"),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                    brush = if (flat) SolidColor(c.primary) else Brush.horizontalGradient(listOf(c.primary, c.secondary)),
                ),
                modifier = Modifier.graphicsLayer {
                    alpha = title.value
                    translationY = (1f - title.value) * 40f
                },
            )
            Text(
                "Tes jeux, au même endroit",
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { alpha = title.value },
            )
        }
    }
}

/** Cache mémoire des icônes d'applis. */
object IconCache {
    private val cache = LruCache<String, ImageBitmap>(300)
    fun get(pkg: String): ImageBitmap? = cache.get(pkg)
    fun load(ctx: Context, pkg: String): ImageBitmap? = try {
        ctx.packageManager.getApplicationIcon(pkg).toBitmap(192, 192).asImageBitmap()
            .also { cache.put(pkg, it) }
    } catch (e: Exception) { null }
}

@Composable
fun AppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val icon by produceState(IconCache.get(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { IconCache.load(ctx, pkg) }
    }
    val shape = RoundedCornerShape(size / 4)
    val bmp = icon
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = modifier.size(size).clip(shape))
    } else {
        Box(
            modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Apps, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Icône d'un lien : initiale sur fond coloré + petite icône du navigateur. */
@Composable
fun LinkIcon(c: AppConfig, size: Dp, modifier: Modifier = Modifier) {
    val arcade = LocalGameStyle.current.decor == Decor.ARCADE
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 4))
            .background(if (arcade) Brush.linearGradient(listOf(Color(0xFF253963), Color(0xFF674AA0)))
                else SolidColor(MaterialTheme.colorScheme.primaryContainer)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            c.label.firstOrNull()?.uppercase() ?: "?",
            style = if (size >= 48.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        if (c.browser.isNotEmpty()) AppIcon(
            c.browser, size * 0.36f,
            Modifier.align(Alignment.BottomEnd).padding(size * 0.06f),
        )
    }
}

/** Icône d'une appli ou d'un lien. */
@Composable
fun ItemIcon(c: AppConfig, size: Dp, modifier: Modifier = Modifier) {
    if (c.isLink) LinkIcon(c, size, modifier) else AppIcon(c.pkg, size, modifier)
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, LocalGameStyle.current.control),
        placeholder = { Text(caps(placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                Icon(Icons.Rounded.Close, contentDescription = "Effacer")
            }
        },
        singleLine = true,
        shape = LocalGameStyle.current.control,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
fun ShizukuBadge(state: ShizukuState, onClick: () -> Unit) {
    // Texte court pour tenir sur la même ligne que le titre ; l'icône et la couleur donnent l'état.
    val s = LocalGameStyle.current
    val (label, bg, fg) = when (state) {
        ShizukuState.READY -> Triple("Shizuku actif", s.readyBg, s.readyFg)
        ShizukuState.NO_PERMISSION -> Triple("Shizuku à autoriser", s.warnBg, s.warnFg)
        ShizukuState.NOT_RUNNING -> Triple("Shizuku arrêté", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
    }
    Surface(onClick = onClick, color = bg, contentColor = fg, shape = s.pill, border = BorderStroke(1.dp, if (s.uppercase) fg else fg.copy(alpha = 0.35f)), modifier = Modifier.padding(end = 12.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (state) {
                    ShizukuState.READY -> Icons.Rounded.Check
                    ShizukuState.NO_PERMISSION -> Icons.Rounded.PriorityHigh
                    ShizukuState.NOT_RUNNING -> Icons.Rounded.Close
                },
                contentDescription = label, modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(caps("Shizuku"), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Détails de Shizuku, affichés dans une feuille quand on touche le badge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShizukuSheet(state: ShizukuState, onAuthorize: () -> Unit, onOpenShizuku: () -> Unit, onRepair: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        SheetSystemBars()
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(
                when (state) {
                    ShizukuState.READY -> "Shizuku est actif"
                    ShizukuState.NO_PERMISSION -> "GameHub doit être autorisé"
                    ShizukuState.NOT_RUNNING -> "Shizuku n'est pas démarré"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when (state) {
                    ShizukuState.READY -> "Tes réglages (son, focus audio, micro…) s'appliquent dès que tu les changes."
                    ShizukuState.NO_PERMISSION -> "Autorise GameHub dans Shizuku pour pouvoir appliquer les réglages."
                    ShizukuState.NOT_RUNNING ->
                        "Démarre Shizuku (débogage sans fil) pour changer les réglages. " +
                            "Les réglages déjà appliqués restent en place sans Shizuku."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            when (state) {
                ShizukuState.READY -> {
                    Text("Dépannage", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Une appli n'a plus de son ou se met en pause ? Remets ses réglages système à zéro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    GameOutlinedButton(onClick = onRepair) { Text("Réparer une appli") }
                }
                ShizukuState.NO_PERMISSION -> GameButton(onClick = onAuthorize) { Text("Autoriser") }
                ShizukuState.NOT_RUNNING -> GameButton(onClick = onOpenShizuku) { Text("Ouvrir Shizuku") }
            }
        }
    }
}

@Composable
fun LauncherIcon(
    c: AppConfig, pressed: Boolean, modifier: Modifier = Modifier, enterIndex: Int = -1,
    selecting: Boolean = false, selected: Boolean = false,
) {
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, LocalGameStyle.current.motion, label = "press")
    val motion = LocalGameStyle.current.motion
    val enter = remember { Animatable(if (enterIndex >= 0) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (enterIndex >= 0) {
            delay(450L + enterIndex.coerceAtMost(20) * 45L)
            enter.animateTo(1f, motion)
        }
    }
    Column(
        modifier
            .graphicsLayer {
                val e = enter.value
                scaleX = scale * (0.6f + 0.4f * e)
                scaleY = scale * (0.6f + 0.4f * e)
                alpha = e.coerceIn(0f, 1f)
                translationY = (1f - e) * 36f
            }
            .gameCard(active = selected || pressed, link = c.isLink)
            .padding(top = 12.dp, bottom = 10.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val iconSize = LocalGameStyle.current.iconSize
        Box(Modifier.width(iconSize + 14.dp).height(iconSize + 8.dp), contentAlignment = Alignment.Center) {
            ItemIcon(c, iconSize)
            if (selecting) Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.TopStart).size(22.dp),
            ) {
                Icon(
                    if (selected) Icons.Rounded.Check else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Sélectionnée" else "Non sélectionnée",
                    modifier = Modifier.padding(3.dp),
                )
            }
            if (c.blockNet && !selecting) Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.align(Alignment.BottomEnd).size(22.dp),
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = "Hors ligne", modifier = Modifier.padding(4.dp))
            }
            if (c.mute) Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
            ) {
                Icon(Icons.Rounded.VolumeOff, contentDescription = "Muet", modifier = Modifier.padding(4.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            caps(c.label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(Modifier.size(width = 3.dp, height = 16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Text(caps(text), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun SettingRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val s = LocalGameStyle.current
    val c = MaterialTheme.colorScheme
    val shape = s.shape
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(subtitle) },
        leadingContent = {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(s.corner * 0.75f))
                    .background(if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = if (checked) c.primary.copy(alpha = 0.10f).compositeOver(c.surfaceContainer) else MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape)
            .border(1.dp, if (checked) c.primary.copy(alpha = if (s.uppercase) 1f else 0.45f) else s.cardBorder, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val bob = rememberInfiniteTransition(label = "bob")
        val dy by bob.animateFloat(-8f, 8f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")
        Box(
            Modifier.size(104.dp).graphicsLayer { translationY = dy }.heroCard(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(16.dp))
        Text("Aucune appli pour l'instant", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Appuie sur « Ajouter » pour choisir tes jeux et applis.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Bouton « Trier » et son menu. */
@Composable
fun SortMenu(current: SortMode, onSelect: (SortMode) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.height(56.dp).semantics { stateDescription = current.label },
            shape = LocalGameStyle.current.control,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(caps("Trier"), maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.label) },
                    onClick = { open = false; onSelect(m) },
                    trailingIcon = { if (m == current) Icon(Icons.Rounded.Check, contentDescription = "Tri actuel") },
                )
            }
        }
    }
}
