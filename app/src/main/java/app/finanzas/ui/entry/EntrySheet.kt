package app.finanzas.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.formatEuros
import app.finanzas.domain.keywordCategory
import app.finanzas.entry.frequentEntries
import app.finanzas.entry.parseEntry
import app.finanzas.ui.change
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.Numbers
import java.time.Instant

/** Registro rápido: texto natural (o dictado con el micrófono del teclado), vista previa en vivo y frecuentes. */
@Composable
fun EntrySheet(prefix: String, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var text by remember { mutableStateOf(TextFieldValue(prefix, TextRange(prefix.length))) }
    var kind by remember { mutableStateOf(Kind.EXPENSE) }
    val all by container.db.movements().observeAll().collectAsState(initial = emptyList())
    val frequent = remember(all) { frequentEntries(all, Instant.now()) }
    val drafts = parseEntry(text.text) { if (kind == Kind.INCOME) "Ingreso" else keywordCategory(it) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Calma.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(Kind.EXPENSE to "Gasto", Kind.INCOME to "Ingreso").forEachIndexed { i, (k, label) ->
                    SegmentedButton(kind == k, { kind = k }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text("Uno o varios, separados por comas") },
                placeholder = { Text("bizum 15 cena, pan 1,20") },
                shape = RoundedCornerShape(16.dp),
            )
            if (drafts.isNotEmpty()) {
                SectionLabel("He entendido")
                Column {
                    drafts.forEachIndexed { i, d ->
                        if (i > 0) HorizontalDivider(color = Calma.line)
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleSmall)
                                val method = when (d.method) { Method.BIZUM -> "Bizum"; Method.CASH -> "Efectivo"; else -> "Tarjeta" }
                                Text(if (kind == Kind.INCOME) method else "${d.categoryName} · $method", style = MaterialTheme.typography.bodySmall, color = Calma.accent)
                            }
                            Text(formatEuros(d.amountCents), style = Numbers.merge(MaterialTheme.typography.titleSmall))
                        }
                    }
                }
            }
            if (frequent.isNotEmpty() && kind == Kind.EXPENSE) {
                SectionLabel("Frecuentes")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    frequent.forEach { f ->
                        AssistChip(onClick = {
                            val t = if (text.text.isBlank()) f.lowercase() else "${text.text.trimEnd().trimEnd(',')}, ${f.lowercase()}"
                            text = TextFieldValue(t, TextRange(t.length))
                        }, label = { Text(f) })
                    }
                }
            }
            val total = drafts.sumOf { it.amountCents }
            PrimaryButton(
                when {
                    drafts.isEmpty() -> "Escribe un importe"
                    drafts.size == 1 -> "Guardar · ${formatEuros(total)}"
                    else -> "Guardar ${drafts.size} · ${formatEuros(total)}"
                },
                enabled = drafts.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
                onClick = {
                    container.change { movements.addManual(drafts, kind) }
                    onDismiss()
                },
            )
        }
    }
}
