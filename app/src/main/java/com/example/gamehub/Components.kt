package com.example.gamehub

import android.content.Context
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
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

@Composable
fun GameHubTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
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
fun ShizukuSheet(state: ShizukuState, onAuthorize: () -> Unit, onOpenShizuku: () -> Unit, onDismiss: () -> Unit) {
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
                ShizukuState.READY -> {}
                ShizukuState.NO_PERMISSION -> Button(onClick = onAuthorize) { Text("Autoriser") }
                ShizukuState.NOT_RUNNING -> Button(onClick = onOpenShizuku) { Text("Ouvrir Shizuku") }
            }
        }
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

@Composable
fun ShizukuCard(state: ShizukuState, onAuthorize: () -> Unit, onOpenShizuku: () -> Unit) {
    val notRunning = state == ShizukuState.NOT_RUNNING
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (notRunning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (notRunning) "Shizuku n'est pas démarré" else "GameHub doit être autorisé",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (notRunning) "Démarre Shizuku (débogage sans fil) pour couper le son et garder ta musique pendant le jeu."
                else "Autorise GameHub dans Shizuku pour appliquer les réglages.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            if (notRunning) FilledTonalButton(onClick = onOpenShizuku) { Text("Ouvrir Shizuku") }
            else Button(onClick = onAuthorize) { Text("Autoriser") }
        }
    }
}

/** Icône façon lanceur. Les gestes (toucher, appui long, glisser) sont gérés par la grille. */
@Composable
fun LauncherIcon(c: AppConfig, pressed: Boolean, modifier: Modifier = Modifier) {
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, label = "press")
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            ItemIcon(c, 58.dp)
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
        Icon(
            Icons.Rounded.SportsEsports, contentDescription = null,
            modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary,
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
