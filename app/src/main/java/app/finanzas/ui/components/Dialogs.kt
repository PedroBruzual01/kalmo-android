package app.finanzas.ui.components

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.finanzas.domain.formatEuros
import app.finanzas.budget.formatDayMonthYear
import app.finanzas.budget.parseDayMonthYear
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.theme.Calma

/** Un campo de un formulario sencillo. `validate` devuelve true si el valor es aceptable. */
data class Field(
    val label: String,
    val initial: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    /** Se elige en un calendario; el valor va como "d/m/aaaa". */
    val date: Boolean = false,
    val validate: (String) -> Boolean = { it.isNotBlank() },
)

fun moneyField(label: String, cents: Long?) =
    Field(label, cents?.let { formatEuros(it).removeSuffix(" €") }.orEmpty(), KeyboardType.Decimal) { (parseEuroAmount(it) ?: -1) >= 0 }

fun dayField(label: String, day: Int?) =
    Field(label, day?.toString().orEmpty(), KeyboardType.Number) { it.toIntOrNull() in 1..31 }

/** Diálogo de formulario genérico: evita una pantalla por cada cosa que se configura. */
@Composable
fun FormDialog(
    title: String,
    fields: List<Field>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    /** Algo más que elegir bajo los campos (p. ej. la cuenta) y si ya está elegido. */
    extra: @Composable () -> Unit = {},
    extraValid: Boolean = true,
    onSave: (List<String>) -> Unit,
) {
    val values = remember { mutableStateListOf(*fields.map { it.initial }.toTypedArray()) }
    val valid = fields.indices.all { fields[it].validate(values[it]) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Calma.surface,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fields.forEachIndexed { i, f ->
                    if (f.date) { DateField(f.label, values[i]) { values[i] = it }; return@forEachIndexed }
                    OutlinedTextField(
                        values[i], { values[i] = it }, Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = true,
                        isError = values[i].isNotEmpty() && !f.validate(values[i]),
                        keyboardOptions = KeyboardOptions(keyboardType = f.keyboard), shape = RoundedCornerShape(14.dp),
                    )
                }
                extra()
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toList()); onDismiss() }, enabled = valid && extraValid) { Text("Guardar") } },
        dismissButton = {
            if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Eliminar", color = Calma.warnText) }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

fun dateField(label: String, date: LocalDate) = Field(label, formatDayMonthYear(date), date = true) { parseDayMonthYear(it) != null }

/** Campo de fecha: muestra "5 de octubre de 2026" y al tocarlo abre el calendario. */
@Composable
private fun DateField(label: String, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val date = parseDayMonthYear(value) ?: LocalDate.now()
    Box {
        OutlinedTextField(
            date.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Spanish)), {}, Modifier.fillMaxWidth(), readOnly = true,
            label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            trailingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = "Elegir fecha") },
        )
        // El campo de solo lectura no recibe toques: una capa encima abre el calendario.
        Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) CalendarDialog(date, onDismiss = { open = false }) { onChange(formatDayMonthYear(it)); open = false }
}

/** Calendario en un diálogo. `latest` limita los días que se pueden marcar (p. ej. nada futuro). */
@Composable
fun CalendarDialog(initial: LocalDate, latest: LocalDate? = null, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    // El calendario trabaja en milisegundos UTC a medianoche.
    val latestUtc = latest?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = latestUtc == null || utcTimeMillis <= latestUtc
            override fun isSelectableYear(year: Int) = latest == null || year <= latest.year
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
