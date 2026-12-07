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

@Composable
fun MovementsScreen(categories: Map<Long, CategoryEntity>, onOpen: (MovementEntity) -> Unit, contentPadding: PaddingValues) {
    val container = LocalContainer.current
    var query by remember { mutableStateOf("") }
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
        if (movements.isEmpty()) item {
            Text(if (query.isBlank()) "Todavía no hay movimientos." else "Nada coincide con «$query».", color = Calma.muted, style = MaterialTheme.typography.bodyMedium)
        }
        byDay.forEach { (day, ms) ->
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
