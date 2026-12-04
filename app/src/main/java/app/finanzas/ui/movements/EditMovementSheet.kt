package app.finanzas.ui.movements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.finanzas.data.CategoryEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.change
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.iconFor
import app.finanzas.ui.theme.Calma

private val KINDS = listOf(Kind.EXPENSE to "Gasto", Kind.INCOME to "Ingreso", Kind.REFUND to "Devolución")

/** Editar cualquier movimiento: importe, concepto, categoría, tipo, nota, o eliminarlo. */
@Composable
fun EditMovementSheet(movementId: Long, categories: List<CategoryEntity>, presetKind: Kind? = null, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var original by remember { mutableStateOf<MovementEntity?>(null) }
    LaunchedEffect(movementId) { original = container.db.movements().get(movementId) }
    val m = original ?: return

    var amount by remember(m.id) { mutableStateOf(formatEuros(m.amountCents).removeSuffix(" €")) }
    var name by remember(m.id) { mutableStateOf(m.merchant.orEmpty()) }
    var note by remember(m.id) { mutableStateOf(m.note.orEmpty()) }
    var kind by remember(m.id) { mutableStateOf(presetKind ?: if (m.kind == Kind.TRANSFER) Kind.EXPENSE else m.kind) }
    var categoryId by remember(m.id) { mutableStateOf(m.categoryId) }
    var useThisMonth by remember(m.id) { mutableStateOf(m.incomeType == IncomeType.EXTRA_USED) }
    val cents = parseEuroAmount(amount)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Calma.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (m.kind == Kind.TRANSFER) "Traspaso entre cuentas" else "Editar movimiento", style = MaterialTheme.typography.titleMedium)
            if (m.kind == Kind.TRANSFER) {
                Text("No cuenta como gasto ni como ingreso. Si no era un traspaso, cambia el tipo y guarda.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                KINDS.forEachIndexed { i, (k, label) ->
                    SegmentedButton(selected = kind == k, onClick = { kind = k }, shape = SegmentedButtonDefaults.itemShape(i, KINDS.size)) { Text(label) }
                }
            }
            OutlinedTextField(
                amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Importe (€)") }, singleLine = true,
                isError = cents == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
            )
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Concepto") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            if (kind != Kind.INCOME) {
                SectionLabel("Categoría")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = categoryId == c.id, onClick = { categoryId = c.id },
                            label = { Text(c.name) },
                            leadingIcon = { Icon(iconFor(c.iconKey), contentDescription = null, Modifier.padding(0.dp)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark, selectedLeadingIconColor = Calma.accent),
                        )
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Usar este mes", style = MaterialTheme.typography.titleSmall)
                        Text("Si no, va al ahorro y no suma a «te quedan».", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                    Switch(useThisMonth, { useThisMonth = it })
                }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Nota (opcional)") }, shape = RoundedCornerShape(16.dp))
            PrimaryButton("Guardar", enabled = cents != null && cents > 0, modifier = Modifier.fillMaxWidth(), onClick = {
                val updated = m.copy(
                    amountCents = cents ?: m.amountCents, merchant = name.ifBlank { null }, note = note.ifBlank { null },
                    kind = kind, categoryId = if (kind == Kind.INCOME) null else categoryId,
                    incomeType = when {
                        kind != Kind.INCOME -> null
                        m.incomeType == IncomeType.SALARY -> IncomeType.SALARY
                        useThisMonth -> IncomeType.EXTRA_USED
                        else -> IncomeType.EXTRA_SAVED
                    },
                    transferPairId = if (kind == m.kind) m.transferPairId else null,
                    direction = if (kind == Kind.EXPENSE) app.finanzas.domain.Direction.OUT else app.finanzas.domain.Direction.IN,
                )
                container.change { movements.saveEdit(updated) }
                onDismiss()
            })
            TextButton(onClick = { container.change { movements.discard(m.id) }; onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text("Eliminar", color = Calma.warnText)
            }
        }
    }
}
