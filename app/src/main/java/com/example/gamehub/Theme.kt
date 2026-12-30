package com.example.gamehub

import android.app.Activity
import androidx.annotation.FontRes
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/** Décor dessiné sur les cartes ou le fond, propre à un thème. */
enum class Decor { NONE, ARCADE, ORANGE_CORNER, LEAVES }

/** Tout ce qui distingue un thème, en plus des couleurs Material. */
class GameStyle(
    val scheme: ColorScheme,
    val light: Boolean,
    val font: FontFamily?,
    val corner: Dp,
    /** Boutons ; null = même arrondi que les cartes. */
    val control: CornerBasedShape = RoundedCornerShape(corner),
    val pill: CornerBasedShape = CircleShape,
    val cardBorder: Color,
    val heroBorder: Color = cardBorder,
    val heroBorderWidth: Dp = 1.dp,
    val elevation: Dp = 0.dp,
    val uppercase: Boolean = false,
    val headerLine: Boolean = false,
    val titleColor: Color = scheme.onBackground,
    val headerIcon: ImageVector? = null,
    val headerAction: Color = scheme.onBackground,
    val readyBg: Color,
    val readyFg: Color,
    val warnBg: Color,
    val warnFg: Color,
    val fab: Color = scheme.primary,
    val onFab: Color = scheme.onPrimary,
    val fabBorder: Color? = null,
    val fabShape: CornerBasedShape = CircleShape,
    /** « Mettre à jour » en bouton plein plutôt qu'en contour. */
    val filledUpdate: Boolean = false,
    val decor: Decor = Decor.NONE,
    /** Largeur minimale d'une carte : 100 dp donne 3 colonnes sur un téléphone. */
    val cellMin: Dp = 100.dp,
    val iconSize: Dp = 60.dp,
    val motion: AnimationSpec<Float>,
) {
    val shape: CornerBasedShape = RoundedCornerShape(corner)
}

val LocalGameStyle = staticCompositionLocalOf { GameTheme.ARCADE.style }

@OptIn(ExperimentalTextApi::class)
private fun variableFont(@FontRes id: Int) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(id, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    }
)

/** Palette Material complète, dérivée des quelques couleurs qui définissent un thème. */
private fun palette(
    light: Boolean, background: Color, card: Color, primary: Color, onPrimary: Color, secondary: Color,
    text: Color, textSoft: Color, error: Color, onError: Color, outline: Color,
): ColorScheme {
    fun tint(c: Color, amount: Float) = lerp(card, c, amount)
    return (if (light) lightColorScheme() else darkColorScheme()).copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = tint(primary, 0.16f), onPrimaryContainer = text,
        secondary = secondary, onSecondary = if (light) Color.White else background,
        secondaryContainer = tint(primary, 0.16f), onSecondaryContainer = text,
        tertiary = secondary, onTertiary = if (light) Color.White else background,
        tertiaryContainer = tint(secondary, 0.22f), onTertiaryContainer = text,
        background = background, onBackground = text,
        surface = card, onSurface = text, surfaceVariant = tint(text, 0.08f), onSurfaceVariant = textSoft,
        surfaceTint = primary, outline = lerp(outline, text, 0.35f), outlineVariant = outline,
        error = error, onError = onError,
        errorContainer = tint(error, if (light) 0.14f else 0.26f), onErrorContainer = lerp(error, text, 0.6f),
        surfaceDim = background, surfaceBright = card,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = tint(text, 0.03f), surfaceContainerHighest = tint(text, 0.09f),
        inverseSurface = text, inverseOnSurface = background, inversePrimary = lerp(primary, background, 0.35f),
    )
}

private val Night = Color(0xFF090D19)
private val Panel = Color(0xFF141C30)
private val PanelHigh = Color(0xFF1C2740)
private val Cyan = Color(0xFF70E8FF)
private val Violet = Color(0xFFB8A2FF)
private val Green = Color(0xFF68E9A5)

private val ArcadeColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Color(0xFF003642),
    primaryContainer = Color(0xFF153D50),
    onPrimaryContainer = Color(0xFFBBF4FF),
    secondary = Violet,
    onSecondary = Color(0xFF30205C),
    secondaryContainer = Color(0xFF35285D),
    onSecondaryContainer = Color(0xFFE7DCFF),
    tertiary = Green,
    onTertiary = Color(0xFF003921),
    tertiaryContainer = Color(0xFF153C32),
    onTertiaryContainer = Color(0xFFA8F6CE),
    background = Night,
    onBackground = Color(0xFFF0F4FF),
    surface = Panel,
    onSurface = Color(0xFFF0F4FF),
    surfaceVariant = PanelHigh,
    onSurfaceVariant = Color(0xFFB1BDD4),
    surfaceTint = Cyan,
    outline = Color(0xFF75849E),
    outlineVariant = Color(0xFF303E59),
    error = Color(0xFFFFA2AD),
    onError = Color(0xFF520E1D),
    errorContainer = Color(0xFF532537),
    onErrorContainer = Color(0xFFFFD8DF),
    surfaceDim = Night,
    surfaceBright = PanelHigh,
    surfaceContainerLowest = Night,
    surfaceContainerLow = Color(0xFF101728),
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelHigh,
    surfaceContainerHighest = Color(0xFF25304A),
)

/** Couronne au trait, absente des icônes Material. */
private val Crown: ImageVector by lazy {
    ImageVector.Builder("Crown", 24.dp, 24.dp, 24f, 24f).path(
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(5f, 16f); lineTo(3f, 7f); lineTo(8f, 10.5f); lineTo(12f, 4.5f)
        lineTo(16f, 10.5f); lineTo(21f, 7f); lineTo(19f, 16f); close()
        moveTo(5f, 20f); lineTo(19f, 20f)
    }.build()
}

enum class GameTheme(val label: String, val tagline: String) {
    ARCADE("Arcade", "Nuit bleue et néons, le style d'origine"),
    GRILLE_PAPIER("Grille Papier", "Affiche suisse : traits noirs, zéro ombre"),
    POCKET_LAB("Pocket Lab", "Console portable, chaleureuse et tactile"),
    OBSIDIENNE("Obsidienne Dorée", "Noir OLED et liserés d'or"),
    CANOPEE("Canopée", "Forêt de nuit, calme et végétale"),
    LAVANDE("Studio Lavande", "Bento pastel, clair et pop");

    val style: GameStyle by lazy {
        when (this) {
            ARCADE -> GameStyle(
                scheme = ArcadeColors, light = false, font = null,
                corner = 16.dp, control = RoundedCornerShape(14.dp),
                cardBorder = Color(0xFF303E59), heroBorder = Cyan.copy(alpha = 0.45f),
                headerAction = Cyan,
                readyBg = Color(0xFF153C32), readyFg = Green,
                warnBg = Color(0xFF473323), warnFg = Color(0xFFFFCB79),
                fabShape = RoundedCornerShape(18.dp),
                decor = Decor.ARCADE, cellMin = 80.dp, iconSize = 54.dp, motion = spring(dampingRatio = 0.55f, stiffness = 260f),
            )
            GRILLE_PAPIER -> {
                val ink = Color(0xFF111111)
                GameStyle(
                    scheme = palette(true, Color(0xFFF4F2EC), Color.White, ink, Color.White, Color(0xFFEAB308),
                        ink, Color(0xFF4B5563), Color(0xFFDC2626), Color.White, ink),
                    light = true, font = variableFont(R.font.space_grotesk),
                    corner = 0.dp, cardBorder = ink, uppercase = true, headerLine = true,
                    readyBg = Color(0xFF16B85A), readyFg = ink,
                    warnBg = Color(0xFFEAB308), warnFg = ink,
                    fab = Color(0xFFFACC2E), onFab = ink, fabBorder = ink,
                    motion = tween(100),
                )
            }
            POCKET_LAB -> GameStyle(
                scheme = palette(true, Color(0xFFEAE6DF), Color(0xFFF7F5F0), Color(0xFFE85D04), Color.White,
                    Color(0xFF1F2937), Color(0xFF18181B), Color(0xFF6B655D), Color(0xFFC2410C), Color.White, Color(0xFFD6D0C4)),
                light = true, font = variableFont(R.font.plus_jakarta_sans),
                corner = 14.dp, cardBorder = Color(0xFFD6D0C4), headerLine = true, headerIcon = Icons.Rounded.SportsEsports,
                readyBg = Color(0xFFC4DFC3), readyFg = Color(0xFF1E5128),
                warnBg = Color(0xFFF6DDB0), warnFg = Color(0xFF7A4100),
                decor = Decor.ORANGE_CORNER, motion = spring(dampingRatio = 0.85f, stiffness = 700f),
            )
            OBSIDIENNE -> {
                val gold = Color(0xFFE5C158)
                GameStyle(
                    scheme = palette(false, Color(0xFF0A0A0C), Color(0xFF141418), gold, Color(0xFF18140A),
                        Color(0xFFA1A1AA), Color(0xFFF4F4F5), Color(0xFF9CA3AF), Color(0xFFF43F5E), Color(0xFF1A0408), Color(0xFF33333A)),
                    light = false, font = variableFont(R.font.jost),
                    corner = 12.dp, control = CircleShape, cardBorder = gold.copy(alpha = 0.45f), heroBorder = gold.copy(alpha = 0.8f),
                    headerLine = true, titleColor = gold, headerIcon = Crown, headerAction = gold,
                    readyBg = Color(0xFF10291F), readyFg = Color(0xFF3FCF93),
                    warnBg = Color(0xFF33270F), warnFg = Color(0xFFFFC65C),
                    motion = tween(300),
                )
            }
            CANOPEE -> {
                val mint = Color(0xFF6EE7B7)
                GameStyle(
                    scheme = palette(false, Color(0xFF0D1713), Color(0xFF16241E), mint, Color(0xFF06281B),
                        Color(0xFFA7F3D0), Color(0xFFECFDF5), Color(0xFF94A3B8), Color(0xFFFB7185), Color(0xFF3B0712), Color(0xFF2B4A3D)),
                    light = false, font = variableFont(R.font.outfit),
                    corner = 18.dp, pill = RoundedCornerShape(10.dp), cardBorder = Color(0xFF2B4A3D), elevation = 1.dp,
                    headerIcon = Icons.Rounded.Spa, headerAction = Color(0xFFA7F3D0),
                    readyBg = Color(0xFF20392F), readyFg = mint,
                    warnBg = Color(0xFF3D321A), warnFg = Color(0xFFFFD27A),
                    fabShape = RoundedCornerShape(18.dp),
                    decor = Decor.LEAVES, motion = tween(350, easing = FastOutSlowInEasing),
                )
            }
            LAVANDE -> {
                val blue = Color(0xFF3B5BFF)
                GameStyle(
                    scheme = palette(true, Color(0xFFF2EFFA), Color.White, blue, Color.White, Color(0xFF0EA5E9),
                        Color(0xFF111827), Color(0xFF636B79), Color(0xFFE11D48), Color.White, Color(0xFFD9D6EA)),
                    light = true, font = variableFont(R.font.plus_jakarta_sans),
                    corner = 20.dp, control = CircleShape, cardBorder = Color(0xFFD9D6EA), heroBorder = blue, heroBorderWidth = 2.dp,
                    elevation = 2.dp, titleColor = blue, headerIcon = Icons.Rounded.Extension, headerAction = Color(0xFF374151),
                    readyBg = Color(0xFFD5F2DF), readyFg = Color(0xFF14532D),
                    warnBg = Color(0xFFFFEBC2), warnFg = Color(0xFF7A4100),
                    filledUpdate = true, motion = spring(dampingRatio = 0.6f, stiffness = 400f),
                )
            }
        }
    }
}

private fun typographyFor(font: FontFamily?): Typography = Typography().let { base ->
    fun TextStyle.f() = if (font == null) this else copy(fontFamily = font)
    base.copy(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp).f(),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp).f(),
        headlineSmall = base.headlineSmall.f(),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold).f(),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold).f(),
        titleSmall = base.titleSmall.f(),
        bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold).f(),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium).f(),
        labelSmall = base.labelSmall.f(),
    )
}

@Composable
fun GameHubTheme(theme: GameTheme = GameTheme.ARCADE, content: @Composable () -> Unit) {
    val style = theme.style
    val view = LocalView.current
    // Heure, batterie… en noir sur un thème clair, en blanc sur un thème sombre.
    SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            w.decorView.setBackgroundColor(style.scheme.background.toArgb())
            WindowCompat.getInsetsController(w, view).run {
                isAppearanceLightStatusBars = style.light
                isAppearanceLightNavigationBars = style.light
            }
        }
    }
    CompositionLocalProvider(LocalGameStyle provides style) {
        MaterialTheme(
            colorScheme = style.scheme,
            typography = remember(theme) { typographyFor(style.font) },
            shapes = Shapes(
                extraSmall = RoundedCornerShape(style.corner / 2),
                small = RoundedCornerShape(style.corner * 0.75f),
                medium = RoundedCornerShape(style.corner),
                large = RoundedCornerShape(style.corner * 1.25f),
                extraLarge = RoundedCornerShape(style.corner * 1.5f),
            ),
            content = content,
        )
    }
}

/** À placer dans une feuille : sa fenêtre a ses propres barres système, qui suivent sinon le mode sombre du téléphone. */
@Composable
fun SheetSystemBars() {
    val light = LocalGameStyle.current.light
    val view = LocalView.current
    LaunchedEffect(light) {
        (view.parent as? DialogWindowProvider)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).run {
                // La feuille assombrit l'écran derrière elle, mais déroulée en entier elle passe sous l'heure.
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }
}

/** Texte en capitales pour les thèmes qui le demandent. */
@Composable
@ReadOnlyComposable
fun caps(text: String): String = if (LocalGameStyle.current.uppercase) text.uppercase() else text

/** Bouton plein, aux coins du thème. */
@Composable
fun GameButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(), content: @Composable RowScope.() -> Unit,
) = Button(onClick, modifier, enabled, LocalGameStyle.current.control, colors, content = content)

/** Bouton en contour ; [danger] pour les actions qui retirent ou remettent à zéro. */
@Composable
fun GameOutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    danger: Boolean = false, content: @Composable RowScope.() -> Unit,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    OutlinedButton(
        onClick, modifier, enabled, LocalGameStyle.current.control,
        ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = BorderStroke(1.dp, (if (danger) color else MaterialTheme.colorScheme.outline).copy(alpha = if (enabled) 0.7f else 0.2f)),
        content = content,
    )
}

/** Fond de l'accueil. */
@Composable
fun Modifier.gameBackdrop(): Modifier {
    val background = MaterialTheme.colorScheme.background
    return if (LocalGameStyle.current.decor != Decor.ARCADE) background(background) else drawBehind {
        drawRect(Brush.verticalGradient(listOf(Night, Color(0xFF151630), Night), endY = size.height.coerceAtLeast(1f)))
        val line = Color(0xFF8F9FCC).copy(alpha = 0.045f)
        val step = 32.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height)); x += step }
        var y = 0f
        while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y)); y += step }
    }
}

/** Grande carte : bibliothèque, en-tête d'une fiche. */
@Composable
fun Modifier.heroCard(): Modifier {
    val s = LocalGameStyle.current
    val fill = if (s.decor == Decor.ARCADE) Brush.linearGradient(listOf(Color(0xFF20344C), Color(0xFF292043), Panel))
        else SolidColor(MaterialTheme.colorScheme.surface)
    val accent = MaterialTheme.colorScheme.primary
    return shadow(s.elevation * 2, s.shape).clip(s.shape).background(fill)
        .border(s.heroBorderWidth, s.heroBorder, s.shape)
        .drawBehind {
            when (s.decor) {
                Decor.ORANGE_CORNER -> orangeCorner(accent, s.corner.toPx())
                Decor.LEAVES -> leaves(s.cardBorder)
                else -> Unit
            }
        }
}

/** Carte d'une appli dans la grille. */
@Composable
fun Modifier.gameCard(active: Boolean, link: Boolean): Modifier {
    val s = LocalGameStyle.current
    val c = MaterialTheme.colorScheme
    val arcade = s.decor == Decor.ARCADE
    val fill = when {
        arcade -> Brush.verticalGradient(listOf(if (active) Color(0xFF243E55) else PanelHigh, Panel))
        else -> SolidColor(if (active) c.primaryContainer else c.surface)
    }
    val border = when {
        arcade -> Brush.verticalGradient(listOf(
            (if (link) Violet else Cyan).copy(alpha = if (active) 0.85f else 0.26f), s.cardBorder))
        else -> SolidColor(if (active) c.primary else s.cardBorder)
    }
    return shadow(s.elevation, s.shape).clip(s.shape).background(fill).border(1.dp, border, s.shape)
        .drawBehind { if (s.decor == Decor.LEAVES) leaves(s.cardBorder) }
}

/** Équerre orange dans le coin supérieur droit (Pocket Lab). */
private fun DrawScope.orangeCorner(color: Color, radius: Float) {
    val t = 4.dp.toPx()
    val len = 26.dp.toPx()
    val w = size.width
    drawPath(Path().apply {
        moveTo(w - len, 0f); lineTo(w, 0f); lineTo(w, len)
        lineTo(w - t, len - t); lineTo(w - t, radius)
        quadraticTo(w - t, t, w - radius, t)
        lineTo(w - len + t, t); close()
    }, color)
}

/** Rameaux dans les coins opposés (Canopée). */
private fun DrawScope.leaves(color: Color) {
    fun branch() {
        val m = 7.dp.toPx()
        val len = 30.dp.toPx()
        val leaf = Size(5.5.dp.toPx(), 2.4.dp.toPx())
        fun sprig() {
            drawLine(color, Offset(m, m), Offset(m + len, m), 1.dp.toPx())
            var x = m + 6.dp.toPx()
            while (x < m + len) {
                val p = Offset(x, m)
                rotate(-40f, p) { drawOval(color, Offset(p.x, p.y - leaf.height / 2), leaf) }
                rotate(40f, p) { drawOval(color, Offset(p.x, p.y - leaf.height / 2), leaf) }
                x += 5.dp.toPx()
            }
        }
        sprig()
        // Même rameau à la verticale : symétrie autour de la diagonale du coin.
        rotate(90f, Offset(m, m)) { scale(1f, -1f, Offset(m, m)) { sprig() } }
    }
    branch()
    rotate(180f) { branch() }
}

/** Choix du thème : chaque ligne est dessinée avec ses propres couleurs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSheet(current: GameTheme, onSelect: (GameTheme) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        SheetSystemBars()
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(caps("Thème"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            GameTheme.entries.forEach { t ->
                val s = t.style
                val c = s.scheme
                Row(
                    Modifier.fillMaxWidth().clip(s.shape).background(c.background)
                        .border(if (t == current) 2.dp else 1.dp, if (t == current) c.primary else s.cardBorder, s.shape)
                        .selectable(selected = t == current, role = Role.RadioButton, onClick = { onSelect(t) })
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val name = if (s.uppercase) t.label.uppercase() else t.label
                        Text(name, style = MaterialTheme.typography.titleMedium.copy(fontFamily = s.font), color = c.onBackground)
                        Text(t.tagline, style = MaterialTheme.typography.bodySmall.copy(fontFamily = s.font), color = c.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    listOf(c.surface, s.fab, c.secondary).forEach {
                        Box(Modifier.padding(start = 4.dp).size(20.dp).clip(s.pill).background(it).border(1.dp, s.cardBorder, s.pill))
                    }
                    Box(Modifier.padding(start = 10.dp).size(22.dp)) {
                        if (t == current) Icon(Icons.Rounded.CheckCircle, contentDescription = "Thème actuel", tint = c.primary)
                    }
                }
            }
        }
    }
}
