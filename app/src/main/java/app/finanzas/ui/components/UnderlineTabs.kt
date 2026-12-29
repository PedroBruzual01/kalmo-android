package app.finanzas.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.finanzas.ui.theme.Calma

/** Pestañas con subrayado: sin bordes ni fondo, la línea se desliza a la elegida. */
@Composable
fun UnderlineTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // Con más de tres no caben los márgenes laterales: la línea ocupa la pestaña entera en vez del ancho del texto.
    val roomy = labels.size <= 3
    SecondaryTabRow(
        selectedTabIndex = selected,
        containerColor = Color.Transparent,
        contentColor = Calma.accent,
        indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(selected, matchContentSize = roomy), color = Calma.accent) },
        divider = { HorizontalDivider(color = Calma.line) },
    ) {
        labels.forEachIndexed { i, label ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, selectedContentColor = Calma.accent, unselectedContentColor = Calma.muted) {
                Text(label, Modifier.padding(horizontal = if (roomy) 16.dp else 0.dp, vertical = 14.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
        }
    }
}
