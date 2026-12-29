package app.finanzas.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.finanzas.budget.IncomeChoice
import app.finanzas.data.CategoryEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.Kind
import app.finanzas.domain.Source
import app.finanzas.domain.Method
import app.finanzas.domain.formatEuros
import app.finanzas.capture.accountLabel
import app.finanzas.ui.Undoable
import app.finanzas.ui.change
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.IncomeTypes
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.SecondaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.budget.DueCharge
import app.finanzas.budget.OpenDebt
import app.finanzas.budget.matchDebt
import app.finanzas.ui.components.shortDate
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.finanzas.ui.home.HomeState
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun ReviewScreen(
    state: HomeState?,
    categories: Map<Long, CategoryEntity>,
    onBack: () -> Unit,
    onEdit: (MovementEntity, Kind?) -> Unit,
    onAdd: (Method) -> Unit,
    onUndoable: Undoable,
    debts: List<OpenDebt>,
    prepaid: (MovementEntity) -> DueCharge?,
    contentPadding: PaddingValues,
) {
    val container = LocalContainer.current
    val streak by container.settings.streakDays.collectAsState(initial = 0)
    val pending = state?.pending.orEmpty()
    val todayExpenses = state?.today.orEmpty().filter { it.kind == Kind.EXPENSE && it.status != app.finanzas.domain.Status.PENDING }

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") } }
        item {
            ScreenTitle("Repaso de hoy", LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", app.finanzas.ui.components.Spanish)).replaceFirstChar { it.uppercase() })
            Text(
                "${todayExpenses.size} ${if (todayExpenses.size == 1) "gasto registrado" else "gastos registrados"} · ${formatEuros(todayExpenses.sumOf { it.amountCents })}",
                style = MaterialTheme.typography.bodyMedium, color = Calma.muted,
            )
        }
        val charges = state?.charges.orEmpty()
        if (charges.isNotEmpty()) item { SectionLabel("Cobros por confirmar (${charges.size})") }
        items(charges, key = { it.key }) { c -> ChargeItem(c, onUndoable, Modifier.animateItem()) }
        if (pending.isNotEmpty()) item { SectionLabel("Por revisar (${pending.size})") }
        items(pending, key = { it.id }) { m -> PendingItem(m, categories, debts, prepaid, onEdit, onUndoable, Modifier.animateItem()) }
        item {
            SectionLabel("¿Algo que no haya visto?")
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Bizum enviado", { onAdd(Method.BIZUM) }, Modifier.weight(1f))
                SecondaryButton("Efectivo", { onAdd(Method.CASH) }, Modifier.weight(1f))
            }
        }
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("No hay nada más · cerrar el día", { container.change { closeDay() }; onBack() }, Modifier.fillMaxWidth(), color = Calma.ink)
                if (streak > 0) Text("$streak ${if (streak == 1) "día seguido" else "días seguidos"} con el día cerrado", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            }
        }
    }
}

/** Un cobro previsto cuyo día ya llegó y del que el banco no ha avisado. Hay que decir de qué cuenta salió. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChargeItem(c: DueCharge, onUndoable: Undoable, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val accounts by container.db.accounts().observeAll().collectAsState(initial = emptyList())
    var account by remember(c.key) { mutableStateOf(c.account) }
    CalmaCard(modifier) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("¿Se ha cobrado ${c.name}?", style = MaterialTheme.typography.titleSmall)
                Text("Tocaba el ${shortDate(c.date)}. ¿De qué cuenta salió?", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                if (c.people > 1) Text("Tu parte: ${formatEuros(c.amountCents - c.othersCents)}. El resto irá a «Me deben».", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            }
            Text(formatEuros(c.amountCents), style = Numbers.merge(MaterialTheme.typography.titleMedium))
        }
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { a ->
                FilterChip(
                    account == a.key, { account = a.key }, label = { Text(a.name) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark),
                )
            }
        }
        Column(Modifier.padding(top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(if (account == null) "Elige la cuenta" else "Sí, se ha cobrado", { account?.let { a -> container.change { movements.confirmCharge(c, a) } } }, Modifier.fillMaxWidth(), enabled = account != null)
            SecondaryButton("Este mes no", {
                container.change { movements.skipCharge(c) }
                onUndoable("No se volverá a preguntar por este cobro") { db.movements().byKey(c.key)?.let { movements.restore(it.id) } }
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PendingItem(m: MovementEntity, categories: Map<Long, CategoryEntity>, debts: List<OpenDebt>, prepaid: (MovementEntity) -> DueCharge?, onEdit: (MovementEntity, Kind?) -> Unit, onUndoable: Undoable, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    fun undo() = onUndoable("Movimiento descartado") { movements.restore(m.id, m.status) }
    val accounts by container.db.accounts().observeAll().collectAsState(initial = emptyList())
    CalmaCard(modifier) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(m.merchant ?: if (m.kind == Kind.INCOME) "Dinero recibido" else "Pago", style = MaterialTheme.typography.titleSmall)
                Text(accountLabel(m.account, accounts), style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                if (m.approximate) Text("Leído por aproximación · revisa importe y sentido", style = MaterialTheme.typography.bodySmall, color = Calma.warnText)
            }
            Text(formatEuros(m.amountCents), style = Numbers.merge(MaterialTheme.typography.titleMedium))
        }
        val advance = if (m.kind == Kind.INCOME) prepaid(m) else null
        // Una deuda por ese importe exacto manda; si solo coincide el nombre, antes va el adelanto.
        val debt = if (m.kind == Kind.INCOME) matchDebt(debts, m.merchant, m.amountCents)?.takeIf { advance == null || it.leftCents == m.amountCents } else null
        if (debt != null) {
            Text("${debt.debt.person} te debe ${formatEuros(debt.leftCents)} de «${debt.expense.merchant ?: "un gasto"}».", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            ReviewActions(
                "Es lo que me debía", { container.change { movements.settle(m.id, debt) } },
                "Es otra cosa", { onEdit(m, null) },
                "Ignorar", { container.change { movements.classifyIncome(m.id, IncomeChoice.IGNORE, null) }; undo() },
            )
        } else if (advance != null) {
            Text("Parece la parte de los demás de «${advance.name}», que se cobra el ${shortDate(advance.date)}.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            ReviewActions(
                "Es para ${advance.name}", { container.change { movements.prepay(m.id, advance) } },
                "Es otra cosa", { onEdit(m, null) },
                "Ignorar", { container.change { movements.classifyIncome(m.id, IncomeChoice.IGNORE, null) }; undo() },
            )
        } else if (m.kind == Kind.INCOME) {
            var type by remember(m.id) { mutableStateOf(m.shownIncome) }
            IncomeTypes(type, Modifier.padding(top = 4.dp)) { type = it }
            ReviewActions(
                if (type == IncomeCategory.SALARY) "Es mi nómina" else "Extra al ahorro", { container.change { movements.classifyIncome(m.id, IncomeChoice.EXTRA_TO_SAVINGS, null, type) } },
                "Devolución", { onEdit(m, Kind.REFUND) },
                "Ignorar", { container.change { movements.classifyIncome(m.id, IncomeChoice.IGNORE, null) }; undo() },
            )
        } else if (m.source == Source.BALANCE) {
            // Dinero que falta según el saldo del banco y del que no hubo aviso.
            Text("Salió de ${accountLabel(m.account, accounts)} sin aviso. ¿Qué fue?", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
            ReviewActions(
                "Fue un Bizum", { container.change { movements.markAsBizum(m.id) } },
                "Otro gasto", { onEdit(m, null) },
                "No es gasto", { container.change { movements.discard(m.id) }; undo() },
            )
        } else {
            val cat = m.categoryId?.let { categories[it] }?.name
            ReviewActions(
                if (cat == null) "Elegir categoría" else "Aceptar · $cat",
                { if (m.categoryId == null) onEdit(m, null) else container.change { movements.confirm(m.id, null) } },
                "Cambiar", { onEdit(m, null) },
                "No es gasto", { container.change { movements.discard(m.id) }; undo() },
            )
        }
        // Dinero movido entre cuentas propias: ni gasto ni ingreso, pero cambia el saldo de las dos.
        TextButton({ onEdit(m, Kind.TRANSFER) }, Modifier.fillMaxWidth()) { Text("Es un traspaso entre mis cuentas", color = Calma.accent) }
    }
}

/** Acción principal a todo el ancho y las otras dos debajo, a partes iguales: así ningún texto se parte. */
@Composable
private fun ReviewActions(primary: String, onPrimary: () -> Unit, second: String, onSecond: () -> Unit, third: String, onThird: () -> Unit) {
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton(primary, onPrimary, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(second, onSecond, Modifier.weight(1f))
            SecondaryButton(third, onThird, Modifier.weight(1f))
        }
    }
}
