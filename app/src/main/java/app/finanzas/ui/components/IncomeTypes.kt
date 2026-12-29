package app.finanzas.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finanzas.domain.IncomeCategory
import app.finanzas.ui.theme.Calma

/** De qué es un ingreso. Tocar el elegido lo quita. */
@Composable
fun IncomeTypes(selected: IncomeCategory?, modifier: Modifier = Modifier, onPick: (IncomeCategory?) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Tipo de ingreso")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IncomeCategory.entries.forEach { c ->
                FilterChip(
                    selected == c, { onPick(c.takeIf { it != selected }) }, label = { Text(c.label) },
                    leadingIcon = { Icon(iconFor(c.iconKey), contentDescription = null, Modifier.size(18.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark, selectedLeadingIconColor = Calma.accent),
                )
            }
        }
        if (selected == IncomeCategory.SALARY) Text(
            "Suma en «te quedan». Si la cobras entre el 22 y el 2, tu mes empieza ese día.",
            style = MaterialTheme.typography.bodySmall, color = Calma.muted,
        )
    }
}
