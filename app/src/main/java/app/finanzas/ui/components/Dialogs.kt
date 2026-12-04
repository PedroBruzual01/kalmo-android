package app.finanzas.ui.components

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
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.theme.Calma

/** Un campo de un formulario sencillo. `validate` devuelve true si el valor es aceptable. */
data class Field(
    val label: String,
    val initial: String,
    val keyboard: KeyboardType = KeyboardType.Text,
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
    onSave: (List<String>) -> Unit,
) {
    val values = remember { mutableStateListOf(*fields.map { it.initial }.toTypedArray()) }
    val valid = fields.indices.all { fields[it].validate(values[it]) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Calma.surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fields.forEachIndexed { i, f ->
                    OutlinedTextField(
                        values[i], { values[i] = it }, Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = true,
                        isError = values[i].isNotEmpty() && !f.validate(values[i]),
                        keyboardOptions = KeyboardOptions(keyboardType = f.keyboard), shape = RoundedCornerShape(14.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toList()); onDismiss() }, enabled = valid) { Text("Guardar") } },
        dismissButton = {
            if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Eliminar", color = Calma.warnText) }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
