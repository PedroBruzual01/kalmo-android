package app.finanzas.ui.limits

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.finanzas.budget.FixedStatus
import app.finanzas.budget.budgetDate
import app.finanzas.budget.fixedStatus
import app.finanzas.budget.dueDate
import app.finanzas.budget.limitProgress
import app.finanzas.budget.spentByCategory
import app.finanzas.data.CategoryEntity
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.change
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.Field
import app.finanzas.ui.components.FormDialog
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.ProgressBar
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.dayField
import app.finanzas.ui.components.dateField
import app.finanzas.ui.components.moneyField
import app.finanzas.ui.components.shortDate
import app.finanzas.ui.home.HomeState
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import java.time.LocalDate
import app.finanzas.data.InstallmentEntity
import app.finanzas.data.PeriodicEntity
import app.finanzas.budget.mineCents
import app.finanzas.budget.periodicProgress
import app.finanzas.budget.installmentProgress
import app.finanzas.budget.parseDayMonthYear
import app.finanzas.budget.formatDayMonthYear

private sealed interface Editing {
    data class Limit(val limit: CategoryLimitEntity?) : Editing
    data class Fixed(val fixed: FixedExpenseEntity?) : Editing
    data class Piggy(val piggy: PiggyBankEntity?) : Editing
    data class Plan(val plan: InstallmentEntity?) : Editing
    data class Every(val every: PeriodicEntity?) : Editing
    data object Savings : Editing
}

@Composable
fun LimitsScreen(home: HomeState?, categories: List<CategoryEntity>, contentPadding: PaddingValues) {
    val c = LocalContainer.current
    val limits by c.db.limits().observeAll().collectAsState(initial = emptyList())
    val fixed by c.db.fixedExpenses().observeAll().collectAsState(initial = emptyList())
    val piggies by c.db.piggyBanks().observeAll().collectAsState(initial = emptyList())
    val plans by c.db.installments().observeAll().collectAsState(initial = emptyList())
    val periodics by c.db.periodics().observeAll().collectAsState(initial = emptyList())
    val savings by c.settings.savingsMonthlyCents.collectAsState(initial = 0L)
    val all by c.db.movements().observeAll().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Editing?>(null) }
    val cycle = home?.cycle ?: return
    val inCycle = all.filter { it.budgetDate() in cycle }
    val spent = spentByCategory(inCycle)
    val names = categories.associateBy { it.id }
    val today = LocalDate.now()

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("Límites", "${shortDate(cycle.start)} – ${shortDate(cycle.endInclusive)}") }

        item { Header("Por categoría", "+ Añadir límite") { editing = Editing.Limit(null) } }
        item {
            CalmaCard {
                if (limits.isEmpty()) Empty("Sin límites. Ponlos solo donde se te suele escapar el dinero.")
                limits.forEachIndexed { i, l ->
                    if (i > 0) HorizontalDivider(color = Calma.line)
                    val s = spent[l.categoryId] ?: 0
                    val p = limitProgress(l.limitCents, s)
                    val hot = p >= 0.8f
                    Column(Modifier.fillMaxWidth().clickable { editing = Editing.Limit(l) }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(names[l.categoryId]?.name ?: "Categoría", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("${formatEuros(s, false)} / ${formatEuros(l.limitCents, false)}", style = Numbers.merge(MaterialTheme.typography.bodyMedium), color = if (hot) Calma.warnText else Calma.muted)
                        }
                        ProgressBar(p, color = if (hot) Calma.warnBar else Calma.accent, height = 6.dp)
                    }
                }
            }
        }

        item { Header("Fijos del mes · ${formatEuros(fixed.sumOf { it.mineCents })}", "+ Añadir fijo") { editing = Editing.Fixed(null) } }
        item {
            CalmaCard {
                if (fixed.isEmpty()) Empty("Añade lo que pagas cada mes: gimnasio, cochera, suscripciones…")
                fixed.forEachIndexed { i, f ->
                    if (i > 0) HorizontalDivider(color = Calma.line)
                    val status = fixedStatus(f, cycle, inCycle, today)
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { editing = Editing.Fixed(f) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall)
                            SharedNote(f.amountCents, f.people, f.payer)
                        }
                        Text(
                            if (status == FixedStatus.PAID) "Pagado" else "Día ${dueDate(f, cycle).dayOfMonth}",
                            style = MaterialTheme.typography.bodySmall, color = if (status == FixedStatus.PAID) Calma.accent else Calma.muted,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Text(formatEuros(f.mineCents), style = Numbers.merge(MaterialTheme.typography.bodyMedium))
                    }
                }
            }
        }

        item { Header("Cada X meses", "+ Añadir pago") { editing = Editing.Every(null) } }
        if (periodics.isEmpty()) item { CalmaCard { Empty("Cochera trimestral, seguro semestral…: se aparta un poco cada mes para que el cobro no pille por sorpresa.") } }
        periodics.forEach { per ->
            item(key = "every${per.id}") {
                val p = periodicProgress(per, today)
                CalmaCard {
                    Column(Modifier.fillMaxWidth().clickable { editing = Editing.Every(per) }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(per.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(formatEuros(per.mineCents), style = Numbers.merge(MaterialTheme.typography.bodyMedium))
                        }
                        SharedNote(per.amountCents, per.people, per.payer)
                        ProgressBar(p.fraction(per.mineCents), height = 6.dp)
                        Text("Próximo cobro: ${shortDate(p.nextDue)} · cada ${per.everyMonths} meses", style = MaterialTheme.typography.bodySmall)
                        Text("Apartado ${formatEuros(p.setAsideCents, false)} de ${formatEuros(per.mineCents, false)} · ${formatEuros(p.monthlyCents)} al mes", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                }
            }
        }

        item { Header("Pagos aplazados", "+ Añadir aplazado") { editing = Editing.Plan(null) } }
        if (plans.isEmpty()) item { CalmaCard { Empty("Compras a plazos: cuota, cuotas que quedan y cuándo se cobra la siguiente.") } }
        plans.forEach { plan ->
            item(key = "plan${plan.id}") {
                val p = installmentProgress(plan, today)
                CalmaCard {
                    Column(Modifier.fillMaxWidth().clickable { editing = Editing.Plan(plan) }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(plan.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("${p.paid} de ${p.count}", style = Numbers.merge(MaterialTheme.typography.bodyMedium), color = if (p.finished) Calma.accent else Calma.ink)
                        }
                        SharedNote(plan.installmentCents, plan.people, plan.payer)
                        ProgressBar(p.fraction, height = 6.dp)
                        Text(
                            p.nextDue?.let { "Próximo cobro: ${shortDate(it)} · ${formatEuros(plan.mineCents)}" } ?: "Terminado",
                            style = MaterialTheme.typography.bodySmall, color = if (p.finished) Calma.accent else Calma.ink,
                        )
                        Text(
                            (if (p.finished) "" else "Quedan ${formatEuros(p.remainingCents)} · ") + "Intereses ${formatEuros(p.interestCents)}",
                            style = MaterialTheme.typography.bodySmall, color = Calma.muted,
                        )
                    }
                }
            }
        }

        item { Header("Huchas y ahorro", "+ Añadir hucha") { editing = Editing.Piggy(null) } }
        piggies.forEach { p ->
            item(key = "piggy${p.id}") {
                CalmaCard {
                    Column(Modifier.fillMaxWidth().clickable { editing = Editing.Piggy(p) }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("${formatEuros(p.savedCents, false)} / ${formatEuros(p.targetCents, false)}", style = Numbers.merge(MaterialTheme.typography.bodyMedium))
                        }
                        ProgressBar(limitProgress(p.targetCents, p.savedCents), height = 6.dp)
                        val due = p.dueMonth?.let { " · se cobra en ${java.time.Month.of(it).getDisplayName(java.time.format.TextStyle.FULL, app.finanzas.ui.components.Spanish)}" }.orEmpty()
                        Text("Aparta ${formatEuros(p.monthlyCents, false)} al mes$due", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Calma.accentSoft).clickable { editing = Editing.Savings }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Ahorro del mes", style = MaterialTheme.typography.titleSmall, color = Calma.accentDark)
                    Text("Apartado el día de cobro", style = MaterialTheme.typography.bodySmall, color = Calma.accentDark)
                }
                Text(formatEuros(savings, false), style = Numbers.merge(MaterialTheme.typography.titleMedium), color = Calma.accentDark)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    when (val e = editing) {
        is Editing.Limit -> LimitDialog(e.limit, categories, limits) { editing = null }
        is Editing.Fixed -> FormDialog(
            if (e.fixed == null) "Nuevo gasto fijo" else "Editar fijo",
            listOf(
                Field("Nombre", e.fixed?.name.orEmpty()),
                moneyField("Importe (€)", e.fixed?.amountCents),
                dayField("Día del mes en que se cobra", e.fixed?.dayOfMonth),
                Field("Palabra en el aviso del banco", e.fixed?.matchKeyword.orEmpty()) { true },
            ) + sharedFields(e.fixed?.people, e.fixed?.payer),
            onDismiss = { editing = null },
            onDelete = e.fixed?.let { f -> { c.change { db.fixedExpenses().delete(f) } } },
        ) { v ->
            val f = (e.fixed ?: FixedExpenseEntity(name = "", amountCents = 0, dayOfMonth = 1, matchKeyword = "", categoryId = null))
                .copy(name = v[0].trim(), amountCents = parseEuroAmount(v[1]) ?: 0, dayOfMonth = v[2].toInt(), matchKeyword = v[3].trim().ifEmpty { v[0].trim() }, people = v[4].toInt(), payer = v[5].trim().ifEmpty { null })
            c.change { db.fixedExpenses().upsert(f) }
        }
        is Editing.Piggy -> FormDialog(
            if (e.piggy == null) "Nueva hucha" else "Editar hucha",
            listOf(
                Field("Nombre", e.piggy?.name.orEmpty()),
                moneyField("Objetivo (€)", e.piggy?.targetCents),
                moneyField("Apartar cada mes (€)", e.piggy?.monthlyCents),
                moneyField("Ya ahorrado (€)", e.piggy?.savedCents ?: 0),
                Field("Mes en que se cobra (1-12, opcional)", e.piggy?.dueMonth?.toString().orEmpty(), KeyboardType.Number) { it.isEmpty() || it.toIntOrNull() in 1..12 },
            ),
            onDismiss = { editing = null },
            onDelete = e.piggy?.let { p -> { c.change { db.piggyBanks().delete(p) } } },
        ) { v ->
            val p = (e.piggy ?: PiggyBankEntity(name = "", targetCents = 0, monthlyCents = 0, savedCents = 0, dueMonth = null))
                .copy(name = v[0].trim(), targetCents = parseEuroAmount(v[1]) ?: 0, monthlyCents = parseEuroAmount(v[2]) ?: 0, savedCents = parseEuroAmount(v[3]) ?: 0, dueMonth = v[4].toIntOrNull())
            c.change { db.piggyBanks().upsert(p) }
        }
        is Editing.Every -> FormDialog(
            if (e.every == null) "Nuevo pago cada X meses" else "Editar pago",
            listOf(
                Field("Nombre (como sale en el banco)", e.every?.name.orEmpty()),
                moneyField("Importe de cada cobro (€)", e.every?.amountCents),
                Field("Cada cuántos meses", e.every?.everyMonths?.toString().orEmpty(), KeyboardType.Number) { (it.toIntOrNull() ?: 0) in 2..24 },
                dateField("Próximo cobro", e.every?.let { periodicProgress(it, today).nextDue } ?: today),
            ) + sharedFields(e.every?.people, e.every?.payer),
            onDismiss = { editing = null },
            onDelete = e.every?.let { p -> { c.change { db.periodics().delete(p) } } },
        ) { v ->
            val p = (e.every ?: PeriodicEntity(name = "", amountCents = 0, everyMonths = 3, chargeDate = today))
                .copy(name = v[0].trim(), amountCents = parseEuroAmount(v[1]) ?: 0, everyMonths = v[2].toInt(), chargeDate = parseDayMonthYear(v[3])!!, people = v[4].toInt(), payer = v[5].trim().ifEmpty { null })
            c.change { db.periodics().upsert(p) }
        }
        is Editing.Plan -> FormDialog(
            if (e.plan == null) "Nuevo pago aplazado" else "Editar aplazado",
            listOf(
                Field("Nombre (como sale en el banco)", e.plan?.name.orEmpty()),
                moneyField("Importe de la compra (€)", e.plan?.totalCents),
                moneyField("Cuota que cobra el banco (€)", e.plan?.installmentCents),
                Field("Número de cuotas", e.plan?.count?.toString().orEmpty(), KeyboardType.Number) { (it.toIntOrNull() ?: 0) in 1..120 },
                dateField("Primera cuota", e.plan?.firstDate ?: today),
            ) + sharedFields(e.plan?.people, e.plan?.payer),
            onDismiss = { editing = null },
            onDelete = e.plan?.let { p -> { c.change { db.installments().delete(p) } } },
        ) { v ->
            val p = (e.plan ?: InstallmentEntity(name = "", totalCents = 0, installmentCents = 0, count = 1, firstDate = today))
                .copy(name = v[0].trim(), totalCents = parseEuroAmount(v[1]) ?: 0, installmentCents = parseEuroAmount(v[2]) ?: 0, count = v[3].toInt(), firstDate = parseDayMonthYear(v[4])!!, people = v[5].toInt(), payer = v[6].trim().ifEmpty { null })
            c.change { db.installments().upsert(p) }
        }
        Editing.Savings -> FormDialog("Ahorro mensual", listOf(moneyField("Apartar al cobrar (€)", savings)), onDismiss = { editing = null }) { v ->
            c.change { settings.setSavingsMonthlyCents(parseEuroAmount(v[0]) ?: 0) }
        }
        null -> Unit
    }
}

/** Al final de cada pago que se repite. El importe del formulario es el que cobra el banco; Kalmo aparta solo mi parte. */
private fun sharedFields(people: Int?, payer: String?) = listOf(
    Field("Entre cuántas personas (1 = solo tú)", (people ?: 1).toString(), KeyboardType.Number) { it.toIntOrNull() in 1..20 },
    Field("Si se comparte, quién te paga el resto", payer.orEmpty()) { true },
)

@Composable
private fun SharedNote(cents: Long, people: Int, payer: String?) {
    if (people > 1) Text("Tu parte · cobran ${formatEuros(cents)} entre $people" + payer?.let { ", te paga $it" }.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Calma.muted)
}

@Composable
private fun Header(title: String, action: String, onAction: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action, color = Calma.accent) }
    }

@Composable
private fun Empty(text: String) = Text(text, Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = Calma.muted)

@Composable
private fun LimitDialog(limit: CategoryLimitEntity?, categories: List<CategoryEntity>, existing: List<CategoryLimitEntity>, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val choices = categories.filter { cat -> limit?.categoryId == cat.id || existing.none { it.categoryId == cat.id } }
    var categoryId by remember { mutableStateOf(limit?.categoryId ?: choices.firstOrNull()?.id) }
    var amount by remember { mutableStateOf(limit?.limitCents?.let { formatEuros(it).removeSuffix(" €") }.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    val cents = parseEuroAmount(amount)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text(if (limit == null) "Nuevo límite" else "Editar límite") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(expanded, { expanded = it && limit == null }) {
                    OutlinedTextField(
                        categories.firstOrNull { it.id == categoryId }?.name.orEmpty(), {}, readOnly = true, label = { Text("Categoría") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        choices.forEach { cat -> DropdownMenuItem({ Text(cat.name) }, { categoryId = cat.id; expanded = false }) }
                    }
                }
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Máximo al mes (€)") }, singleLine = true, isError = amount.isNotEmpty() && cents == null)
            }
        },
        confirmButton = {
            TextButton(enabled = categoryId != null && cents != null && cents > 0, onClick = {
                c.change { db.limits().upsert(CategoryLimitEntity(categoryId!!, cents!!)) }
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            if (limit != null) TextButton(onClick = { c.change { db.limits().delete(limit) }; onDismiss() }) { Text("Eliminar", color = Calma.warnText) }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
