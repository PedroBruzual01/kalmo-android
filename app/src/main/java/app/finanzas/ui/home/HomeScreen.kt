package app.finanzas.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finanzas.data.CategoryEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.formatEuros
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.CategoryIcon
import app.finanzas.ui.components.MovementRow
import app.finanzas.ui.components.ProgressBar
import app.finanzas.ui.components.AnimatedEuros
import app.finanzas.ui.components.appear
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import app.finanzas.ui.components.monthName
import app.finanzas.ui.components.shortDate
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers

@Composable
fun HomeScreen(
    state: HomeState?,
    categories: Map<Long, CategoryEntity>,
    onReview: () -> Unit,
    onOpenMovement: (MovementEntity) -> Unit,
    onSettings: () -> Unit,
    contentPadding: PaddingValues,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (state == null) return@LazyColumn
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${shortDate(state.cycle.start)} – ${shortDate(state.cycle.endInclusive)}", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    Text(monthName(state.cycle.endInclusive), style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = onSettings, modifier = Modifier.size(48.dp).clip(CircleShape).border(1.dp, Calma.line, CircleShape).background(Calma.surface)) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Ajustes", tint = Calma.ink)
                }
            }
        }
        item { Hero(state, Modifier.appear(0)) }
        if (state.pending.isNotEmpty()) item { PendingCard(state.pending, onReview, Modifier.appear(1).animateItem()) }
        state.warnings.forEach { w ->
            item {
                Text(
                    w, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Calma.warnSoft).padding(horizontal = 14.dp, vertical = 10.dp),
                    color = Calma.warnText, style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        item {
            Row(Modifier.appear(2), verticalAlignment = Alignment.Bottom) {
                Text("Hoy", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val todaySpent = state.today.filter { it.kind == Kind.EXPENSE }.sumOf { it.amountCents }
                Text(formatEuros(-todaySpent), style = Numbers.merge(MaterialTheme.typography.bodyMedium), color = Calma.muted)
            }
        }
        item {
            CalmaCard(Modifier.appear(3).animateContentSize()) {
                if (state.today.isEmpty()) {
                    Text("Aún no hay movimientos hoy.", Modifier.padding(vertical = 16.dp), color = Calma.muted, style = MaterialTheme.typography.bodyMedium)
                }
                state.today.forEachIndexed { i, m ->
                    val cat = m.categoryId?.let { categories[it] }
                    MovementRow(m, cat?.name, cat?.iconKey, showDivider = i > 0) { onOpenMovement(m) }
                }
            }
        }
    }
}

@Composable
private fun Hero(state: HomeState, modifier: Modifier = Modifier) {
    val s = state.summary
    CalmaCard(modifier, padding = 24.dp) {
        Spacer(Modifier.height(20.dp))
        Text("Te quedan", style = MaterialTheme.typography.bodyMedium, color = Calma.muted)
        AnimatedEuros(
            s.remainingCents, decimals = false,
            style = Numbers.merge(MaterialTheme.typography.displayLarge),
            color = animateColorAsState(if (s.remainingCents < 0) Calma.warnText else Calma.ink, label = "remainingColor").value,
        )
        Text("≈ ${formatEuros(s.perDayCents, decimals = false)} al día · ${s.daysLeft} ${if (s.daysLeft == 1) "día" else "días"}", style = MaterialTheme.typography.bodyMedium, color = Calma.muted)
        Spacer(Modifier.height(14.dp))
        ProgressBar(s.progress, color = if (s.progress >= 1f) Calma.warnBar else Calma.accent)
        Spacer(Modifier.height(6.dp))
        Row {
            Text("Gastado ${formatEuros(s.spentCents, decimals = false)}", style = Numbers.merge(MaterialTheme.typography.bodySmall), color = Calma.muted, modifier = Modifier.weight(1f))
            Text("de ${formatEuros(s.availableCents, decimals = false)}", style = Numbers.merge(MaterialTheme.typography.bodySmall), color = Calma.muted)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun PendingCard(pending: List<MovementEntity>, onReview: () -> Unit, modifier: Modifier = Modifier) {
    CalmaCard(modifier) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryIcon("Schedule")
            Column(Modifier.weight(1f)) {
                Text(if (pending.size == 1) "1 movimiento por revisar" else "${pending.size} movimientos por revisar", style = MaterialTheme.typography.titleSmall)
                Text(pending.joinToString(", ") { it.merchant ?: formatEuros(it.amountCents) }, style = MaterialTheme.typography.bodySmall, color = Calma.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = onReview, shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Calma.accent),
            ) { Text("Revisar", fontWeight = FontWeight.SemiBold) }
        }
    }
}
