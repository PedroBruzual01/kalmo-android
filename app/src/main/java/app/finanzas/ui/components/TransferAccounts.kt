package app.finanzas.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finanzas.data.AccountEntity
import app.finanzas.ui.theme.Calma

/** De qué cuenta sale y a cuál entra un traspaso. Elegir en un lado la cuenta del otro las intercambia. */
@Composable
fun TransferAccounts(accounts: List<AccountEntity>, from: String?, to: String?, modifier: Modifier = Modifier, onChange: (from: String?, to: String?) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Desde")
        AccountChips(accounts, from) { onChange(it, if (it == to) from else to) }
        SectionLabel("Hacia")
        AccountChips(accounts, to) { onChange(if (it == from) to else from, it) }
        Text("No cuenta como gasto ni como ingreso: solo mueve dinero de una cuenta a otra.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
    }
}

@Composable
private fun AccountChips(accounts: List<AccountEntity>, selected: String?, onPick: (String) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        accounts.forEach { a ->
            FilterChip(
                selected == a.key, { onPick(a.key) }, label = { Text(a.name) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark),
            )
        }
    }
