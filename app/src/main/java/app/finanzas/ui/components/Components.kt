package app.finanzas.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.finanzas.AppContainer
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.formatEuros
import app.finanzas.ui.movements.movementTitle
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer no disponible") }

val Spanish: Locale = Locale.forLanguageTag("es-ES")

/** "27 nov" (sin el punto que añaden algunos sistemas). */
fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", Spanish)).replace(".", "")

fun monthName(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("LLLL", Spanish)).replaceFirstChar { it.uppercase() }

fun dayTitle(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Hoy"
    today.minusDays(1) -> "Ayer"
    else -> d.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Spanish)).replaceFirstChar { it.uppercase() }
}

/** Importe con signo según el tipo: −gasto, +ingreso, traspaso sin signo. */
fun signedAmount(m: MovementEntity): String = when (m.kind) {
    Kind.EXPENSE -> formatEuros(-m.amountCents)
    Kind.INCOME, Kind.REFUND -> "+" + formatEuros(m.amountCents)
    Kind.TRANSFER -> formatEuros(m.amountCents)
}

private val iconCache = HashMap<String, ImageVector?>()

/** Icono de Material (estilo de trazo) a partir de su nombre guardado en la categoría. */
fun iconFor(key: String?): ImageVector {
    if (key == null) return Icons.Outlined.MoreHoriz
    return iconCache.getOrPut(key) { loadOutlinedIcon(key) } ?: Icons.Outlined.MoreHoriz
}

private fun loadOutlinedIcon(name: String): ImageVector? = try {
    val holder = Class.forName("androidx.compose.material.icons.outlined.${name}Kt")
    holder.getMethod("get$name", Icons.Outlined::class.java).invoke(null, Icons.Outlined) as ImageVector
} catch (_: ReflectiveOperationException) {
    null
}

@Composable
fun CalmaCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Calma.surface).border(1.dp, Calma.line, shape).padding(horizontal = padding, vertical = 4.dp),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = Calma.muted)

@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, color: Color = Calma.accent, height: Dp = 8.dp) {
    // Crece desde 0 al aparecer y se desliza al cambiar; el color también cambia suave (p. ej. al pasarse del límite).
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val shown by animateFloatAsState(if (started) progress.coerceIn(0f, 1f) else 0f, tween(Motion.LONG, easing = Motion.easing), label = "progress")
    val tint by animateColorAsState(color, tween(Motion.MEDIUM), label = "progressColor")
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(Calma.track)) {
        Box(Modifier.fillMaxWidth(shown).height(height).clip(RoundedCornerShape(height / 2)).background(tint))
    }
}

@Composable
fun CategoryIcon(iconKey: String?, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(12.dp)).background(Calma.accentSoft),
        contentAlignment = Alignment.Center,
    ) { Icon(iconFor(iconKey), contentDescription = null, tint = Calma.accent, modifier = Modifier.size(size / 2)) }
}

@Composable
fun MovementRow(m: MovementEntity, categoryName: String?, iconKey: String?, showDivider: Boolean, detail: String? = null, onClick: () -> Unit) {
    if (showDivider) HorizontalDivider(color = Calma.line)
    val press = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressScale(press, 0.98f).clickable(press, LocalIndication.current, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CategoryIcon(m.shownIncome?.iconKey ?: iconKey)
        Column(Modifier.weight(1f)) {
            Text(movementTitle(m), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when (m.kind) {
                Kind.TRANSFER -> "Traspaso entre cuentas"
                Kind.INCOME -> m.shownIncome?.label?.takeIf { it != movementTitle(m) } ?: "Ingreso"
                Kind.REFUND -> "Devolución · ${categoryName ?: ""}"
                Kind.EXPENSE -> categoryName ?: "Sin categoría"
            }
            Text(if (detail == null) sub else "$sub · $detail", style = MaterialTheme.typography.bodySmall, color = Calma.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            signedAmount(m),
            style = Numbers.merge(MaterialTheme.typography.titleSmall),
            color = if (m.kind == Kind.TRANSFER) Calma.muted else Calma.ink,
        )
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Calma.accent) {
    val press = remember { MutableInteractionSource() }
    Button(
        onClick, modifier.heightIn(min = 52.dp).pressScale(press), enabled = enabled, shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White), interactionSource = press,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp).pressScale(press), shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Calma.line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Calma.surface, contentColor = Calma.ink), interactionSource = press,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Calma.muted)
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}
