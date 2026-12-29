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
import androidx.compose.material3.TextButton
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
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.formatEuros
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import java.time.LocalDate
import app.finanzas.budget.CycleRange
import app.finanzas.budget.byCategory
import app.finanzas.budget.nextCycle
import app.finanzas.budget.previousCycle
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.ui.graphics.Color
import app.finanzas.ui.components.shortDate

@Composable
fun MovementsScreen(categories: Map<Long, CategoryEntity>, onOpen: (MovementEntity) -> Unit, onDebts: () -> Unit, onDiscarded: () -> Unit, contentPadding: PaddingValues, cycle: CycleRange? = null) {
    val container = LocalContainer.current
    var query by remember { mutableStateOf("") }
    var byCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val flow = remember(query) { if (query.isBlank()) container.db.movements().observeAll() else container.db.movements().search(query.trim()) }
    val all by flow.collectAsState(initial = emptyList())
    val salaryDates by remember { container.db.salaries().observeAll() }.collectAsState(initial = emptyList())
    val dates = salaryDates.map { it.date }
    val today = LocalDate.now()
    // Periodo que se mira (de nómina a nómina); null = el actual. Al buscar se ven todos los periodos.
    var picked by remember { mutableStateOf<CycleRange?>(null) }
    val period = picked ?: cycle
    val searching = query.isNotBlank()
    // `all` sigue entero para «tu parte»/«de Lidl» aunque la devolución caiga en otro periodo.
    val movements = (if (searching || period == null) all else all.filter { it.localDate() in period }).withoutTransferArrivals()
    val names = categories.mapValues { it.value.name }
    val byDay = movements.groupBy { it.localDate() }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle("Movimientos")
            Row {
                TextButton(onDebts) { Text("Me deben", color = Calma.accent) }
                TextButton(onDiscarded) { Text("Descartados", color = Calma.muted) }
            }
        }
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
            // Pestañas con subrayado: sin bordes ni fondo, la línea se desliza a la elegida.
            val selected = if (byCategory) 1 else 0
            SecondaryTabRow(
                selectedTabIndex = selected,
                containerColor = Color.Transparent,
                contentColor = Calma.accent,
                indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(selected, matchContentSize = true), color = Calma.accent) },
                divider = { HorizontalDivider(color = Calma.line) },
            ) {
                listOf("Por día", "Por categoría").forEachIndexed { i, label ->
                    Tab(
                        selected = selected == i, onClick = { byCategory = i == 1 },
                        selectedContentColor = Calma.accent, unselectedContentColor = Calma.muted,
                        text = { Text(label, style = MaterialTheme.typography.titleSmall) },
                    )
                }
            }
        }
        if (!searching && period != null) item {
            val isCurrent = cycle == null || period == cycle
            fun label(d: LocalDate) = shortDate(d) + if (d.year != today.year) " ${d.year}" else ""
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { picked = previousCycle(period, dates) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Periodo anterior") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${label(period.start)} – ${label(period.endInclusive)}", style = MaterialTheme.typography.titleSmall)
                    if (isCurrent) Text("Periodo actual", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                }
                IconButton(onClick = { picked = nextCycle(period, dates).takeIf { it != cycle } }, enabled = !isCurrent) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Periodo siguiente")
                }
            }
        }
        if (movements.isEmpty()) item {
            Text(if (searching) "Nada coincide con «$query»." else "No hay movimientos en este periodo.", color = Calma.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (byCategory) {
            groupByCategory(movements, names).forEach { g ->
                item(key = "cat-${g.movements.first().kind == Kind.INCOME}-${g.title}") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                        SectionLabel(g.title, Modifier.weight(1f))
                        Text(formatEuros(g.totalCents), style = Numbers.merge(MaterialTheme.typography.labelMedium), color = Calma.muted)
                    }
                    CalmaCard {
                        g.movements.forEachIndexed { i, m ->
                            val cat = m.categoryId?.let { categories[it] }
                            // De una compra repartida, aquí sale solo la parte de esta categoría.
                            val whole = all.firstOrNull { it.id == m.id }?.takeIf { it.amountCents != m.amountCents }
                            val detail = listOfNotNull(shortDate(m.localDate()), if (whole != null) "parte de ${formatEuros(whole.amountCents)}" else refundDetail(m, all)).joinToString(" · ")
                            MovementRow(m, cat?.name, cat?.iconKey, showDivider = i > 0, detail = detail) { onOpen(m) }
                        }
                    }
                }
            }
        } else byDay.forEach { (day, ms) ->
            item(key = day.toString()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                    SectionLabel(dayTitle(day, today), Modifier.weight(1f))
                    val spent = daySpent(ms, all)
                    if (spent > 0) Text(formatEuros(-spent), style = Numbers.merge(MaterialTheme.typography.labelMedium), color = Calma.muted)
                }
                CalmaCard {
                    ms.forEachIndexed { i, m ->
                        val cat = m.categoryId?.let { categories[it] }
                        MovementRow(m, categoryLabel(m, names), cat?.iconKey, showDivider = i > 0, detail = refundDetail(m, all)) { onOpen(m) }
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
 * y al final los ingresos por tipo y los traspasos. Dentro de cada grupo, en el orden en que llegan.
 */
fun groupByCategory(ms: List<MovementEntity>, names: Map<Long, String>): List<CategoryGroup> {
    val live = ms.filter { it.status != Status.DISCARDED }
    val spending = live.filter { it.kind == Kind.EXPENSE || it.kind == Kind.REFUND }
        .flatMap { it.byCategory() }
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
    val incomes = live.filter { it.kind == Kind.INCOME }.groupBy { it.shownIncome }
        .map { (type, group) -> CategoryGroup(type?.label ?: "Ingresos", group.sumOf { it.amountCents }, group) }
        .sortedByDescending { it.totalCents }
    return spending + incomes + listOfNotNull(other(Kind.TRANSFER, "Traspasos"))
}

/** Un traspaso son dos apuntes (sale de una cuenta y entra en otra): en las listas se enseña solo la salida. */
fun List<MovementEntity>.withoutTransferArrivals(): List<MovementEntity> =
    filterNot { it.kind == Kind.TRANSFER && it.direction == Direction.IN && it.transferPairId != null }
