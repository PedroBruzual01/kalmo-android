package app.finanzas.ui.movements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.finanzas.domain.formatEuros
import app.finanzas.ui.change
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.shortDate
import app.finanzas.ui.home.localDate
import app.finanzas.ui.theme.Calma

/** Lo eliminado y lo marcado como «no es gasto», para poder recuperarlo. */
@Composable
fun DiscardedScreen(onBack: () -> Unit, contentPadding: PaddingValues) {
    val container = LocalContainer.current
    val discarded by remember { container.db.movements().observeDiscarded() }.collectAsState(initial = null)
    val list = discarded?.withoutTransferArrivals() ?: return
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") } }
        item {
            ScreenTitle("Descartados")
            Text(
                if (list.isEmpty()) "No hay nada descartado." else "No cuentan en ningún total. Al recuperar uno que avisó el banco, vuelve al repaso para que digas qué fue.",
                style = MaterialTheme.typography.bodyMedium, color = Calma.muted,
            )
        }
        items(list, key = { it.id }) { m ->
            CalmaCard(Modifier.animateItem()) {
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.merchant ?: "Sin concepto", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(shortDate(m.localDate()), formatEuros(m.amountCents), m.note).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                    TextButton(onClick = { container.change { movements.restore(m.id) } }) { Text("Recuperar", color = Calma.accent) }
                }
            }
        }
    }
}
