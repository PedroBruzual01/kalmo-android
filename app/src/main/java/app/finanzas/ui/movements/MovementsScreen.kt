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
                SectionLabel(dayTitle(day, today), Modifier.padding(top = 8.dp, bottom = 4.dp))
                CalmaCard {
                    ms.forEachIndexed { i, m ->
                        val cat = m.categoryId?.let { categories[it] }
                        MovementRow(m, cat?.name, cat?.iconKey, showDivider = i > 0) { onOpen(m) }
                    }
                }
            }
        }
    }
}
