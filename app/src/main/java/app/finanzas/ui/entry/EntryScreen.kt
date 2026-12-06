package app.finanzas.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.finanzas.data.suggestCategory
import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.formatEuros
import app.finanzas.entry.amountInputCents
import app.finanzas.entry.entryInstant
import app.finanzas.ui.components.shortDate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import app.finanzas.entry.isAmountInput
import app.finanzas.ui.change
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.appear
import app.finanzas.ui.components.iconFor
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import kotlinx.coroutines.delay

/** Pantalla para apuntar un gasto o ingreso a mano: importe y concepto por separado, método y categoría. */
@Composable
fun EntryScreen(initialMethod: Method, onDone: () -> Unit) {
    val container = LocalContainer.current
    var kind by rememberSaveable { mutableStateOf(Kind.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf("") }
    var concept by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf(initialMethod) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Mientras el usuario no elija una categoría, se sugiere a partir del concepto.
    var pickedByUser by rememberSaveable { mutableStateOf(false) }
    val categories by container.db.categories().observeAll().collectAsState(initial = emptyList())
    val accounts by container.db.accounts().observeAll().collectAsState(initial = emptyList())
    // De qué cuenta sale (o a cuál entra), para que su saldo cuadre. Efectivo va con el método efectivo; si no, la de la nómina.
    // Hoy por defecto; se puede apuntar algo de días anteriores (nunca futuro).
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var pickingDate by remember { mutableStateOf(false) }
    var accountKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(method, accounts) {
        val salaryKey = accounts.firstOrNull { it.salary }?.key ?: accounts.firstOrNull { it.key != Account.CASH }?.key
        accountKey = when {
            method == Method.CASH -> Account.CASH
            accountKey == null || accountKey == Account.CASH -> salaryKey
            else -> accountKey
        }
    }
    val cents = amountInputCents(amount)
    val amountFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { amountFocus.requestFocus() }
    LaunchedEffect(concept, pickedByUser) {
        if (pickedByUser) return@LaunchedEffect
        delay(250) // espera a que termine de escribir
        categoryId = container.db.suggestCategory(concept)
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") }
            Text(if (kind == Kind.EXPENSE) "Nuevo gasto" else "Nuevo ingreso", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().appear(0)) {
                listOf(Kind.EXPENSE to "Gasto", Kind.INCOME to "Ingreso").forEachIndexed { i, (k, label) ->
                    SegmentedButton(kind == k, { kind = k }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            OutlinedTextField(
                amount, { if (isAmountInput(it)) amount = it },
                Modifier.fillMaxWidth().focusRequester(amountFocus).appear(1),
                label = { Text("Importe") }, placeholder = { Text("0,00") }, suffix = { Text("€", style = Numbers.merge(MaterialTheme.typography.headlineMedium)) },
                textStyle = Numbers.merge(MaterialTheme.typography.headlineMedium), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(16.dp),
            )
            OutlinedTextField(
                concept, { concept = it.take(60) }, Modifier.fillMaxWidth().appear(2),
                label = { Text("Concepto") }, placeholder = { Text(if (kind == Kind.EXPENSE) "Café, gasolina, cena con Ana…" else "Venta Wallapop, trabajo…") },
                singleLine = true, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            )
            Column(Modifier.appear(3), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Fecha")
                val today = LocalDate.now()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(date == today, { date = today }, label = { Text("Hoy") }, colors = chipColors())
                    FilterChip(date == today.minusDays(1), { date = today.minusDays(1) }, label = { Text("Ayer") }, colors = chipColors())
                    val other = date.isBefore(today.minusDays(1))
                    FilterChip(
                        other, { pickingDate = true }, label = { Text(if (other) shortDate(date) else "Otra fecha") }, colors = chipColors(),
                        leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null, Modifier.size(18.dp)) },
                    )
                }
            }
            Column(Modifier.appear(3), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Cómo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Method.CARD to "Tarjeta", Method.BIZUM to "Bizum", Method.CASH to "Efectivo").forEach { (m, label) ->
                        FilterChip(method == m, { method = m }, label = { Text(label) }, colors = chipColors())
                    }
                }
                SectionLabel("Cuenta")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { a ->
                        FilterChip(accountKey == a.key, { accountKey = a.key }, label = { Text(a.name) }, colors = chipColors())
                    }
                }
            }
            if (kind == Kind.EXPENSE) {
                Column(Modifier.appear(4), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Categoría")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { c ->
                            FilterChip(
                                categoryId == c.id, { categoryId = c.id; pickedByUser = true },
                                label = { Text(c.name) }, colors = chipColors(),
                                leadingIcon = { Icon(iconFor(c.iconKey), contentDescription = null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
            }
        }
        PrimaryButton(
            if (cents == null) "Escribe el importe" else "Guardar · ${formatEuros(cents)}",
            enabled = cents != null, modifier = Modifier.fillMaxWidth().padding(20.dp),
            onClick = {
                val c = cents ?: return@PrimaryButton
                container.change { movements.addManual(concept, c, method, categoryId, kind, at = entryInstant(date, Instant.now()), account = accountKey) }
                onDone()
            },
        )
    }
    if (pickingDate) EntryDatePicker(date, onDismiss = { pickingDate = false }) { date = it; pickingDate = false }
}

/** Calendario para elegir el día; los días futuros no se pueden marcar. */
@Composable
private fun EntryDatePicker(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    // El calendario trabaja en milisegundos UTC a medianoche.
    val todayUtc = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
            override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    ) { DatePicker(state) }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Calma.accentSoft, selectedLabelColor = Calma.accentDark, selectedLeadingIconColor = Calma.accent,
)
