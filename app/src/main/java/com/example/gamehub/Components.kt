package com.example.gamehub

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9D8CFF), onPrimary = Color(0xFF1F1259),
    primaryContainer = Color(0xFF3A2D8C), onPrimaryContainer = Color(0xFFE5DEFF),
    secondary = Color(0xFF4DDCEB), onSecondary = Color(0xFF00363C),
    secondaryContainer = Color(0xFF004F57), onSecondaryContainer = Color(0xFFA6F0FA),
    tertiary = Color(0xFFFF8FD0), onTertiary = Color(0xFF540B3B),
    tertiaryContainer = Color(0xFF722A55), onTertiaryContainer = Color(0xFFFFD8EC),
    background = Color(0xFF0D0A1A), onBackground = Color(0xFFE8E3F7),
    surface = Color(0xFF141026), onSurface = Color(0xFFE8E3F7),
    surfaceVariant = Color(0xFF2A2442), onSurfaceVariant = Color(0xFFC9C2E0),
    surfaceContainer = Color(0xFF1B1633), surfaceContainerHigh = Color(0xFF241E3E),
    surfaceContainerHighest = Color(0xFF2E2849),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B4BDB), onPrimary = Color.White,
    primaryContainer = Color(0xFFE4DFFF), onPrimaryContainer = Color(0xFF1B0F6B),
    secondary = Color(0xFF00838F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFC4F3F8), onSecondaryContainer = Color(0xFF002F34),
    tertiary = Color(0xFFB02F7F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD8EC), onTertiaryContainer = Color(0xFF3D0029),
    background = Color(0xFFF7F5FF), onBackground = Color(0xFF1B1830),
    surface = Color(0xFFFBF9FF), onSurface = Color(0xFF1B1830),
    surfaceVariant = Color(0xFFE6E1F5), onSurfaceVariant = Color(0xFF48435E),
    surfaceContainer = Color(0xFFEFEBFB), surfaceContainerHigh = Color(0xFFE9E4F8),
    surfaceContainerHighest = Color(0xFFE2DDF3),
)

private val GameShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun GameHubTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        shapes = GameShapes,
        content = content,
    )
}

/** Fond dégradé de l'appli (halos violet et cyan sur la couleur de fond). */
@Composable
fun Modifier.appBackground(): Modifier {
    val c = MaterialTheme.colorScheme
    return this.background(c.background).background(
        Brush.verticalGradient(
            listOf(c.primary.copy(alpha = 0.18f), Color.Transparent, c.secondary.copy(alpha = 0.08f)),
        )
    )
}

/**
 * Écran de démarrage animé : halo qui pulse, logo qui apparaît en ressort, titre qui monte,
 * puis fondu vers l'appli. [onFinished] est appelé quand l'overlay peut être retiré.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val c = MaterialTheme.colorScheme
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
            .background(Brush.radialGradient(listOf(c.primary.copy(alpha = 0.35f), Color.Transparent)))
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
                            Brush.radialGradient(listOf(c.secondary.copy(alpha = 0.7f), Color.Transparent)),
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
                        .background(Brush.linearGradient(listOf(c.primary, c.tertiary)), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SportsEsports, null, Modifier.size(58.dp), tint = Color.White)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "GameHub",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp,
                    brush = Brush.horizontalGradient(listOf(c.primary, c.secondary)),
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
        Box(modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

/** Icône d'un lien : initiale sur fond coloré + petite icône du navigateur. */
@Composable
fun LinkIcon(c: AppConfig, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 4)).background(MaterialTheme.colorScheme.primaryContainer),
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
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                Icon(Icons.Rounded.Close, contentDescription = "Effacer")
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
fun ShizukuBadge(state: ShizukuState, onClick: () -> Unit) {
    val (label, bg, fg) = when (state) {
        ShizukuState.READY -> Triple("Shizuku actif", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        ShizukuState.NO_PERMISSION -> Triple("À autoriser", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        ShizukuState.NOT_RUNNING -> Triple("Shizuku arrêté", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
    }
    Surface(onClick = onClick, color = bg, contentColor = fg, shape = CircleShape, modifier = Modifier.padding(end = 12.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(fg))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Détails de Shizuku, affichés dans une feuille quand on touche le badge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShizukuSheet(state: ShizukuState, onAuthorize: () -> Unit, onOpenShizuku: () -> Unit, onRepair: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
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
                    OutlinedButton(onClick = onRepair) { Text("Réparer une appli") }
                }
                ShizukuState.NO_PERMISSION -> Button(onClick = onAuthorize) { Text("Autoriser") }
                ShizukuState.NOT_RUNNING -> Button(onClick = onOpenShizuku) { Text("Ouvrir Shizuku") }
            }
        }
    }
}

@Composable
fun LauncherIcon(
    c: AppConfig, pressed: Boolean, modifier: Modifier = Modifier, enterIndex: Int = -1,
    selecting: Boolean = false, selected: Boolean = false,
) {
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, label = "press")
    // Entrée au démarrage : les icônes apparaissent l'une après l'autre (enterIndex < 0 = pas d'animation).
    val enter = remember { Animatable(if (enterIndex >= 0) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (enterIndex >= 0) {
            delay(450L + enterIndex.coerceAtMost(20) * 45L)
            enter.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
        }
    }
    Column(
        modifier
            .graphicsLayer {
                val e = enter.value
                scaleX = scale * (0.6f + 0.4f * e); scaleY = scale * (0.6f + 0.4f * e)
                alpha = e.coerceIn(0f, 1f)
                translationY = (1f - e) * 36f
            }
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Box(
                Modifier.shadow(if (pressed) 2.dp else 8.dp, RoundedCornerShape(15.dp), clip = false,
                    ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary)
            ) { ItemIcon(c, 58.dp) }
            if (selecting) Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp).size(22.dp),
            ) {
                Icon(if (selected) Icons.Rounded.Check else Icons.Rounded.RadioButtonUnchecked, null, Modifier.padding(3.dp))
            }
            if (c.blockNet && !selecting) Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp).size(22.dp),
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = "Hors ligne", modifier = Modifier.padding(4.dp))
            }
            if (c.mute) Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(22.dp),
            ) {
                Icon(Icons.Rounded.VolumeOff, contentDescription = "Muet", modifier = Modifier.padding(4.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            c.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
fun SettingRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val bob = rememberInfiniteTransition(label = "bob")
        val dy by bob.animateFloat(-8f, 8f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy")
        Icon(
            Icons.Rounded.SportsEsports, contentDescription = null,
            modifier = Modifier.size(80.dp).graphicsLayer { translationY = dy }, tint = MaterialTheme.colorScheme.primary,
        )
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
