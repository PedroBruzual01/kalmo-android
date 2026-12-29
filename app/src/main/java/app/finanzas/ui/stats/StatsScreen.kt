package app.finanzas.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.finanzas.budget.refundsLikeTheirExpense
import app.finanzas.data.CategoryEntity
import app.finanzas.domain.formatEuros
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PeriodPicker
import app.finanzas.ui.components.ProgressBar
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.Spanish
import app.finanzas.budget.budgetDate
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun StatsScreen(categories: List<CategoryEntity>, onExport: () -> Unit, contentPadding: PaddingValues) {
    val c = LocalContainer.current
    val all by c.db.movements().observeAll().collectAsState(initial = emptyList())
    val salaries by c.db.salaries().observeAll().collectAsState(initial = emptyList())
    val cycles = remember(salaries) { pastCycles(LocalDate.now(), salaries.map { it.date }, 6) }
    val perCycle = remember(all, cycles, categories) {
        cycles.map { cy -> byCategory(all.filter { it.budgetDate() in cy }.refundsLikeTheirExpense(all), categories) }
    }
    // Qué periodo se desglosa: 0 = el actual, 1 = el anterior… (recién cobrada la nómina, el actual está casi vacío).
    var back by rememberSaveable { mutableIntStateOf(0) }
    val shown = cycles.lastIndex - back
    val current = perCycle[shown]
    val totals = perCycle.map { list -> list.sumOf { it.second } }
    val growth = biggestGrowth(current.toMap(), perCycle.take(shown).filter { it.isNotEmpty() }.map { it.toMap() })

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Estadísticas", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onExport, shape = RoundedCornerShape(22.dp)) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null, Modifier.padding(end = 6.dp))
                    Text("Excel")
                }
            }
        }
        item {
            CalmaCard(padding = 16.dp) {
                PeriodPicker(cycles[shown], back == 0, onPrevious = { back += 1 }.takeIf { shown > 0 }, onNext = { back -= 1 }.takeIf { back > 0 })
                Row(Modifier.padding(top = 6.dp, bottom = 8.dp)) {
                    Text("Gasto por categoría", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(formatEuros(totals[shown]), style = Numbers.merge(MaterialTheme.typography.bodyMedium), color = Calma.muted)
                }
                if (current.isEmpty()) Text("Sin gastos en este periodo.", Modifier.padding(bottom = 14.dp), color = Calma.muted, style = MaterialTheme.typography.bodySmall)
                val max = current.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                current.forEach { (name, v) ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        ProgressBar(v.toFloat() / max, Modifier.weight(1f), height = 10.dp)
                        Text(formatEuros(v), Modifier.width(84.dp), textAlign = TextAlign.End, style = Numbers.merge(MaterialTheme.typography.bodySmall))
                    }
                }
                Box(Modifier.height(10.dp))
            }
        }
        item {
            CalmaCard(padding = 16.dp) {
                Text("Gasto total · últimos 6 meses", Modifier.padding(top = 14.dp, bottom = 12.dp), style = MaterialTheme.typography.titleSmall)
                val max = (totals.maxOrNull() ?: 0).coerceAtLeast(1)
                val label = DateTimeFormatter.ofPattern("MMM", Spanish)
                val description = cycles.zip(totals).joinToString { (cy, t) -> "${cy.endInclusive.format(label)} ${formatEuros(t, false)}" }
                Row(
                    Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = "Gasto mensual: $description" },
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom,
                ) {
                    cycles.zip(totals).forEachIndexed { i, (cy, t) ->
                        val isCurrent = i == cycles.lastIndex
                        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Text(formatEuros(t, false).removeSuffix(" €"), style = Numbers.merge(MaterialTheme.typography.labelSmall), color = Calma.muted)
                            Box(
                                Modifier.padding(vertical = 4.dp).fillMaxWidth().height((110 * t / max).toInt().dp.coerceAtLeast(2.dp))
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                    .background(if (isCurrent) Color(0xFFA9CDBE) else Calma.accent),
                            )
                            Text(cy.endInclusive.format(label).replace(".", ""), style = MaterialTheme.typography.labelSmall, color = Calma.muted)
                        }
                    }
                }
                Text("El último mes está en curso.", Modifier.padding(top = 8.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            }
        }
        if (growth != null) item {
            Text(
                "${growth.first} es lo que más ha crecido: +${growth.second} % respecto a tu media.",
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Calma.warnSoft).padding(16.dp),
                color = Color(0xFF6E3206), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
