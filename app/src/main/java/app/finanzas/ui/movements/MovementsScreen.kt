package app.finanzas.ui.movements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finanzas.data.CategoryEntity
import app.finanzas.data.MovementEntity
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.MovementRow
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.dayTitle
import app.finanzas.ui.home.localDate
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.formatEuros
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import java.time.LocalDate
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import app.finanzas.ui.components.shortDate

@Composable
fun MovementsScreen(categories: Map<Long, CategoryEntity>, onOpen: (MovementEntity) -> Unit, contentPadding: PaddingValues, cycle: app.finanzas.budget.CycleRange? = null) {
    val container = LocalContainer.current
    var query by remember { mutableStateOf("") }
    var byCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val flow = remember(query) { if (query.isBlank()) container.db.movements().observeAll() else container.db.movements().search(query.trim()) }
    val movements by flow.collectAsState(initial = emptyList())
    val today = LocalDate.now()
    val byDay = movements.groupBy { it.localDate() }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("Movimientos") }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar por comercio o nota") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Calma.surface, focusedContainerColor = Calma.surface, unfocusedBorderColor = Calma.line),
            )
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Por día", true to "Por categoría").forEachIndexed { i, (cat, label) ->
                    SegmentedButton(selected = byCategory == cat, onClick = { byCategory = cat }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
        }
        if (movements.isEmpty()) item {
            Text(if (query.isBlank()) "Todavía no hay movimientos." else "Nada coincide con «$query».", color = Calma.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (byCategory) {
            // Por categoría, solo el periodo actual (de nómina a nómina): si no, los totales mezclarían meses.
            val inPeriod = movements.filter { cycle == null || it.localDate() in cycle }
            if (cycle != null) item { Text("${shortDate(cycle.start)} – ${shortDate(cycle.endInclusive)}", style = MaterialTheme.typography.bodySmall, color = Calma.muted) }
            groupByCategory(inPeriod, categories.mapValues { it.value.name }).forEach { g ->
                item(key = "cat-${g.title}") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                        SectionLabel(g.title, Modifier.weight(1f))
                        Text(formatEuros(g.totalCents), style = Numbers.merge(MaterialTheme.typography.labelMedium), color = Calma.muted)
                    }
                    CalmaCard {
                        g.movements.forEachIndexed { i, m ->
                            val cat = m.categoryId?.let { categories[it] }
                            val detail = listOfNotNull(shortDate(m.localDate()), refundDetail(m, movements)).joinToString(" · ")
                            MovementRow(m, cat?.name, cat?.iconKey, showDivider = i > 0, detail = detail) { onOpen(m) }
                        }
                    }
                }
            }
        } else byDay.forEach { (day, ms) ->
            item(key = day.toString()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                    SectionLabel(dayTitle(day, today), Modifier.weight(1f))
                    val spent = daySpent(ms, movements)
                    if (spent > 0) Text(formatEuros(-spent), style = Numbers.merge(MaterialTheme.typography.labelMedium), color = Calma.muted)
                }
                CalmaCard {
                    ms.forEachIndexed { i, m ->
                        val cat = m.categoryId?.let { categories[it] }
                        MovementRow(m, cat?.name, cat?.iconKey, showDivider = i > 0, detail = refundDetail(m, movements)) { onOpen(m) }
                    }
                }
            }
        }
    }
}

/**
 * Lo gastado en un día: sus gastos, pendientes incluidos (el dinero ya salió); sin descartados, traspasos ni ingresos.
 * Un gasto con devoluciones enlazadas cuenta solo tu parte; `all` las incluye aunque lleguen otro día.
 */
fun daySpent(ms: List<MovementEntity>, all: List<MovementEntity> = ms): Long =
    ms.filter { it.kind == Kind.EXPENSE && it.status != Status.DISCARDED }.sumOf { yourShare(it, all) ?: it.amountCents }

data class CategoryGroup(val title: String, val totalCents: Long, val movements: List<MovementEntity>)

/**
 * Movimientos agrupados: los gastos por categoría (gasto neto = gastos − devoluciones, el mayor primero),
 * y al final los ingresos y los traspasos. Dentro de cada grupo, en el orden en que llegan.
 */
fun groupByCategory(ms: List<MovementEntity>, names: Map<Long, String>): List<CategoryGroup> {
    val live = ms.filter { it.status != Status.DISCARDED }
    val spending = live.filter { it.kind == Kind.EXPENSE || it.kind == Kind.REFUND }
        .groupBy { it.categoryId }
        .map { (id, group) ->
            CategoryGroup(
                id?.let { names[it] } ?: "Sin categoría",
                group.sumOf { if (it.kind == Kind.EXPENSE) it.amountCents else -it.amountCents }, group,
            )
        }
        .sortedByDescending { it.totalCents }
    fun other(kind: Kind, title: String) =
        live.filter { it.kind == kind }.takeIf { it.isNotEmpty() }?.let { CategoryGroup(title, it.sumOf { m -> m.amountCents }, it) }
    return spending + listOfNotNull(other(Kind.INCOME, "Ingresos"), other(Kind.TRANSFER, "Traspasos"))
}
