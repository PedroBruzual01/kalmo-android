package app.finanzas.ui.movements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.collectAsState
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
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Source
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.Undoable
import app.finanzas.ui.change
import app.finanzas.ui.components.AccountChips
import app.finanzas.ui.components.CalendarDialog
import app.finanzas.ui.components.dayTitle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import java.time.LocalDate
import app.finanzas.ui.components.IncomeTypes
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.TransferAccounts
import app.finanzas.ui.components.iconFor
import app.finanzas.ui.components.shortDate
import app.finanzas.ui.home.localDate
import androidx.compose.ui.text.style.TextOverflow
import app.finanzas.ui.theme.Calma

private val KINDS = listOf(Kind.EXPENSE to "Gasto", Kind.INCOME to "Ingreso", Kind.REFUND to "Devolución", Kind.TRANSFER to "Traspaso")

/** Editar cualquier movimiento: importe, concepto, cuenta, fecha, categoría, tipo, nota, o eliminarlo. */
@Composable
fun EditMovementSheet(movementId: Long, categories: List<CategoryEntity>, presetKind: Kind? = null, onUndoable: Undoable, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var original by remember { mutableStateOf<MovementEntity?>(null) }
    LaunchedEffect(movementId) { original = container.db.movements().get(movementId) }
    val m = original ?: return

    var amount by remember(m.id) { mutableStateOf(formatEuros(m.amountCents).removeSuffix(" €")) }
    var name by remember(m.id) { mutableStateOf(m.merchant.orEmpty()) }
    var note by remember(m.id) { mutableStateOf(m.note.orEmpty()) }
    var kind by remember(m.id) { mutableStateOf(presetKind ?: m.kind) }
    var categoryId by remember(m.id) { mutableStateOf(m.categoryId) }
    var useThisMonth by remember(m.id) { mutableStateOf(m.incomeType == IncomeType.EXTRA_USED) }
    var incomeCategory by remember(m.id) { mutableStateOf(m.shownIncome) }
    var account by remember(m.id) { mutableStateOf(m.account) }
    var date by remember(m.id) { mutableStateOf(m.localDate()) }
    var pickingDate by remember { mutableStateOf(false) }
    var refundOfId by remember(m.id) { mutableStateOf(m.refundOfId) }
    var expenses by remember(m.id) { mutableStateOf(emptyList<MovementEntity>()) }
    LaunchedEffect(m.id) { expenses = container.db.movements().expensesBefore(m.occurredAt) }
    // Traspaso: el lado de este movimiento es su cuenta; el otro, el de su pareja o la otra cuenta de banco.
    val accounts by container.db.accounts().observeAll().collectAsState(initial = emptyList())
    var from by remember(m.id) { mutableStateOf<String?>(null) }
    var to by remember(m.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(m.id, accounts.size) {
        if (accounts.isEmpty()) return@LaunchedEffect
        val other = m.transferPairId?.let { container.db.movements().get(it) }?.account
            ?: accounts.firstOrNull { it.key != m.account && it.key != Account.CASH }?.key.takeIf { m.account != null }
        if (m.direction == Direction.OUT) { from = m.account; to = other } else { from = other; to = m.account }
    }
    val cents = parseEuroAmount(amount)
    // Reparto entre varias categorías: las otras y su importe tal como se escribe; lo que queda es de la principal.
    var parts by remember(m.id) { mutableStateOf(m.split.map { (id, c) -> id to formatEuros(c).removeSuffix(" €") }) }
    // Quién me debe parte; null hasta que se leen, para no borrarlas si se guarda antes.
    var drafts by remember(m.id) { mutableStateOf<List<DebtDraft>?>(null) }
    LaunchedEffect(m.id) { drafts = container.db.debts().ofExpense(m.id).map { DebtDraft(it.id, it.person, formatEuros(it.amountCents).removeSuffix(" €")) } }
    val debts = drafts?.let { debtsOf(cents ?: 0, m.id, it) }
    val split = splitOf(cents ?: 0, parts.takeIf { categoryId != null }.orEmpty())
    // Lo que avisó el banco no pudo pasar después del aviso; moverlo más tarde lo restaría dos veces del saldo.
    val latest = if (m.source == Source.MANUAL) LocalDate.now() else m.localDate()
    if (pickingDate) CalendarDialog(date, latest = latest, onDismiss = { pickingDate = false }) { date = it; pickingDate = false }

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
                    SegmentedButton(selected = kind == k, onClick = { kind = k }, shape = SegmentedButtonDefaults.itemShape(i, KINDS.size), icon = {}) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                }
            }
            OutlinedTextField(
                amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Importe (€)") }, singleLine = true,
                isError = cents == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
            )
            if (kind == Kind.TRANSFER) TransferAccounts(accounts, from, to) { f, t -> from = f; to = t }
            else {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Concepto") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                SectionLabel("Cuenta")
                AccountChips(accounts, account) { account = it }
            }
            SectionLabel("Fecha")
            FilterChip(
                false, { pickingDate = true }, label = { Text(dayTitle(date, LocalDate.now())) },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = "Cambiar fecha") },
            )
            if (kind == Kind.REFUND && expenses.isNotEmpty()) {
                SectionLabel("¿De qué gasto?")
                Text("Elige la compra que te devuelven: contará solo tu parte.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    expenses.forEach { e ->
                        val selected = refundOfId == e.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                refundOfId = if (selected) null else e.id
                                if (!selected) categoryId = e.categoryId ?: categoryId
                            },
                            label = {
                                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                                    Text(e.merchant ?: "Sin concepto", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${shortDate(e.localDate())} · ${formatEuros(e.amountCents)}", color = Calma.muted)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark),
                        )
                    }
                }
            }
            if (kind == Kind.EXPENSE || kind == Kind.REFUND) {
                SectionLabel("Categoría")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = categoryId == c.id, onClick = { categoryId = c.id; parts = parts.filter { it.first != c.id } },
                            label = { Text(c.name) },
                            leadingIcon = { Icon(iconFor(c.iconKey), contentDescription = null, Modifier.padding(0.dp)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark, selectedLeadingIconColor = Calma.accent),
                        )
                    }
                }
                if (kind == Kind.EXPENSE && categoryId != null) {
                    SplitEditor(categories, categoryId, parts, rest = cents?.let { c -> split?.let { c - it.values.sum() } }) { parts = it }
                }
                if (kind == Kind.EXPENSE) drafts?.let { ds -> DebtsEditor(cents ?: 0, ds, valid = debts != null) { drafts = it } }
            } else if (kind == Kind.INCOME) {
                IncomeTypes(incomeCategory) { incomeCategory = it }
                if (incomeCategory != IncomeCategory.SALARY) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Usar este mes", style = MaterialTheme.typography.titleSmall)
                        Text("Si no, va al ahorro y no suma a «te quedan».", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                    Switch(useThisMonth, { useThisMonth = it })
                }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Nota (opcional)") }, shape = RoundedCornerShape(16.dp))
            PrimaryButton("Guardar", enabled = cents != null && cents > 0 && (kind != Kind.EXPENSE || split != null && (drafts == null || debts != null)) && (kind != Kind.TRANSFER || (from != null && to != null && from != to)), modifier = Modifier.fillMaxWidth(), onClick = {
                val updated = editedMovement(m, kind, cents ?: m.amountCents, name, note, categoryId, useThisMonth, refundOfId, split.orEmpty(), incomeCategory).copy(account = account, occurredAt = movedTo(m.occurredAt, date))
                val (f, t) = from to to
                container.change {
                    if (kind == Kind.TRANSFER) movements.saveTransfer(updated, f!!, t!!) else movements.saveEdit(updated)
                    if (kind == Kind.EXPENSE && debts != null) movements.saveDebts(m.id, debts)
                }
                onDismiss()
            })
            TextButton(onClick = { container.change { movements.discard(m.id) }; onDismiss(); onUndoable("Movimiento eliminado") { movements.restore(m.id, m.status) } }, modifier = Modifier.fillMaxWidth()) {
                Text("Eliminar", color = Calma.warnText)
            }
        }
    }
}

/** Reparte la compra: un importe por cada otra categoría; `rest` es lo que queda para la principal (null = no cuadra). */
@Composable
private fun SplitEditor(categories: List<CategoryEntity>, mainId: Long?, parts: List<Pair<Long, String>>, rest: Long?, onChange: (List<Pair<Long, String>>) -> Unit) {
    val names = categories.associate { it.id to it.name }
    var choosing by remember { mutableStateOf(false) }
    parts.forEach { (id, text) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { new -> onChange(parts.map { if (it.first == id) id to new else it }) }, Modifier.weight(1f),
                label = { Text("${names[id] ?: "Categoría"} (€)") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            IconButton(onClick = { onChange(parts.filter { it.first != id }) }) { Icon(Icons.Outlined.Close, contentDescription = "Quitar ${names[id]}") }
        }
    }
    if (parts.isNotEmpty()) Text(
        if (rest != null) "Quedan ${formatEuros(rest)} para ${names[mainId] ?: "la categoría principal"}." else "Escribe cuánto va a cada una. Tiene que quedar algo para ${names[mainId] ?: "la principal"}.",
        style = MaterialTheme.typography.bodySmall, color = if (rest != null) Calma.muted else Calma.warnText,
    )
    Box {
        TextButton(onClick = { choosing = true }) { Text(if (parts.isEmpty()) "Dividir en varias categorías" else "Añadir otra categoría", color = Calma.accent) }
        DropdownMenu(choosing, { choosing = false }) {
            categories.filter { c -> c.id != mainId && parts.none { it.first == c.id } }.forEach { c ->
                DropdownMenuItem({ Text(c.name) }, { onChange(parts + (c.id to "")); choosing = false }, leadingIcon = { Icon(iconFor(c.iconKey), contentDescription = null) })
            }
        }
    }
}

/** Quién me debe parte de este gasto. No cambia ningún total hasta que pagan. */
@Composable
private fun DebtsEditor(totalCents: Long, drafts: List<DebtDraft>, valid: Boolean, onChange: (List<DebtDraft>) -> Unit) {
    fun edit(i: Int, d: DebtDraft) = onChange(drafts.mapIndexed { j, old -> if (i == j) d else old })
    var splitting by remember { mutableStateOf(false) }
    if (drafts.isNotEmpty()) SectionLabel("Me deben")
    drafts.forEachIndexed { i, d ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(d.person, { edit(i, d.copy(person = it)) }, Modifier.weight(1.4f), label = { Text("Quién") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(
                d.amount, { edit(i, d.copy(amount = it)) }, Modifier.weight(1f), label = { Text("Cuánto (€)") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            IconButton(onClick = { onChange(drafts.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Close, contentDescription = "Quitar ${d.person}") }
        }
    }
    if (!valid) Text("Pon el nombre y el importe de cada uno, sin pasar del total del gasto.", style = MaterialTheme.typography.bodySmall, color = Calma.warnText)
    if (drafts.isNotEmpty() && valid) Text("Tu parte: ${formatEuros(totalCents - drafts.sumOf { parseEuroAmount(it.amount) ?: 0 })}", style = MaterialTheme.typography.titleSmall)
    if (splitting) {
        Text("¿Entre cuántos, contándote a ti? Si alguien paga por dos, pon su nombre en las dos filas.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..8).forEach { n ->
                FilterChip(
                    drafts.size == n - 1 && drafts == splitEvenly(totalCents, n, drafts), { onChange(splitEvenly(totalCents, n, drafts)) }, label = { Text("$n") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark),
                )
            }
        }
    } else if (totalCents > 0) TextButton(onClick = { splitting = true }) { Text("Dividir a partes iguales", color = Calma.accent) }
    TextButton(onClick = { onChange(drafts + DebtDraft()) }) { Text(if (drafts.isEmpty()) "Me deben una parte" else "Añadir a otra persona", color = Calma.accent) }
}
