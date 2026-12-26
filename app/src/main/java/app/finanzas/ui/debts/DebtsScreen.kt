package app.finanzas.ui.debts

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finanzas.budget.OpenDebt
import app.finanzas.budget.parseDayMonthYear
import app.finanzas.data.MovementEntity
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.Undoable
import app.finanzas.ui.change
import app.finanzas.ui.components.AccountChips
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.Field
import app.finanzas.ui.components.FormDialog
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.SecondaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.dateField
import app.finanzas.ui.components.shortDate
import app.finanzas.ui.movements.movedTo
import java.time.Instant
import java.time.LocalDate
import app.finanzas.ui.home.localDate
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers

/** Quién me debe dinero y de qué; se marca al cobrarlo. */
@Composable
fun DebtsScreen(debts: List<OpenDebt>, onOpen: (MovementEntity) -> Unit, onUndoable: Undoable, onBack: () -> Unit, contentPadding: PaddingValues) {
    val container = LocalContainer.current
    var paying by remember { mutableStateOf<OpenDebt?>(null) }
    var lending by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") } }
        item {
            ScreenTitle("Me deben")
            if (debts.isNotEmpty()) Text(formatEuros(debts.sumOf { it.leftCents }), style = Numbers.merge(MaterialTheme.typography.headlineMedium))
            Text(
                "Si alguien te debe parte de una compra, toca la compra y elige «Me deben una parte». Cuenta como gasto tuyo hasta que te paguen.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Calma.muted,
            )
        }
        items(debts, key = { it.debt.id }) { d ->
            CalmaCard(Modifier.animateItem()) {
                Row(Modifier.fillMaxWidth().clickable { onOpen(d.expense) }.padding(vertical = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(d.debt.person, style = MaterialTheme.typography.titleSmall)
                        Text("${d.expense.merchant ?: "Gasto"} · ${shortDate(d.expense.localDate())}", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                        val paid = d.debt.amountCents - d.leftCents
                        if (paid > 0) Text("Ya te ha pagado ${formatEuros(paid)}", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                    Text(formatEuros(d.leftCents), style = Numbers.merge(MaterialTheme.typography.titleMedium))
                }
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Me ha pagado", { paying = d }, Modifier.weight(1.4f))
                    SecondaryButton("Quitar", {
                        container.change { db.debts().delete(d.debt) }
                        onUndoable("${d.debt.person} ya no te debe esto") { db.debts().upsert(d.debt) }
                    }, Modifier.weight(1f))
                }
            }
        }
        item { SecondaryButton("He prestado dinero", { lending = true }, Modifier.fillMaxWidth()) }
    }
    paying?.let { d ->
        MoneyDialog("${d.debt.person} te ha pagado", "¿En qué cuenta ha entrado?", person = null, cents = d.leftCents, { paying = null }) { _, cents, account, at ->
            container.change { movements.payDebt(d, cents, account, at) }
        }
    }
    if (lending) MoneyDialog("He prestado dinero", "¿De qué cuenta ha salido?", person = "", cents = null, { lending = false }) { person, cents, account, at ->
        container.change { movements.lend(person, cents, account, at) }
    }
}

/** Importe, día y cuenta, y a quién si `person` no es null. */
@Composable
private fun MoneyDialog(title: String, accountLabel: String, person: String?, cents: Long?, onDismiss: () -> Unit, onSave: (person: String, cents: Long, account: String, at: Instant) -> Unit) {
    val accounts by LocalContainer.current.db.accounts().observeAll().collectAsState(initial = emptyList())
    var account by remember { mutableStateOf<String?>(null) }
    FormDialog(
        title,
        listOfNotNull(
            person?.let { Field("A quién", it) { v -> v.isNotBlank() } },
            Field("Importe (€)", cents?.let { formatEuros(it).removeSuffix(" €") }.orEmpty(), androidx.compose.ui.text.input.KeyboardType.Decimal) { (parseEuroAmount(it) ?: 0) > 0 },
            dateField("Qué día", LocalDate.now()).copy(validate = { d -> parseDayMonthYear(d)?.isAfter(LocalDate.now()) == false }),
        ),
        onDismiss,
        extra = {
            SectionLabel(accountLabel)
            AccountChips(accounts, account) { account = it }
        },
        extraValid = account != null,
    ) { v -> onSave(v.first(), parseEuroAmount(v[v.size - 2])!!, account!!, movedTo(Instant.now(), parseDayMonthYear(v.last())!!)) }
}
