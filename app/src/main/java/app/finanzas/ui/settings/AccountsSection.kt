package app.finanzas.ui.settings

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.finanzas.budget.withTypedBalance
import app.finanzas.data.AccountEntity
import app.finanzas.domain.Account
import app.finanzas.entry.amountInputCents
import app.finanzas.entry.isAmountInput
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import java.time.Instant
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.theme.Calma
import kotlinx.coroutines.launch

/** Nombre visible de una app instalada, o null si ya no está. */
private fun appLabel(context: Context, pkg: String?): String? = pkg?.let {
    runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(it, 0)).toString() } }.getOrNull()
}

/** Apps con icono en el escritorio (las de banco lo tienen), por nombre. */
private fun launchableApps(context: Context): List<Pair<String, String>> =
    context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.loadLabel(context.packageManager).toString() to it.activityInfo.packageName }
        .filter { it.second != context.packageName }
        .distinctBy { it.second }
        .sortedBy { it.first.lowercase() }

/** Cuentas del usuario y la app de banco de cada una: sus avisos se vigilan y se apuntan a esa cuenta. */
@Composable
fun AccountsSection() {
    val c = LocalContainer.current
    val context = LocalContext.current
    val accounts by c.db.accounts().observeAll().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<AccountEntity?>(null) }

    Section("Cuentas y bancos") {
        accounts.forEach { a ->
            val app = appLabel(context, a.pkg) ?: if (a.pkg != null) "App no instalada" else if (a.key == Account.CASH) null else "Sin app de banco"
            SettingRow(a.name, listOfNotNull(app, if (a.salary) "aquí cobras la nómina" else null).joinToString(" · ").ifEmpty { "—" }) { editing = a }
        }
        SettingRow("Añadir cuenta", "Otro banco: elige su app y Kalmo leerá sus avisos") {
            editing = AccountEntity(key = "A${System.currentTimeMillis()}", name = "", sortOrder = (accounts.maxOfOrNull { it.sortOrder } ?: 0) + 1)
        }
    }
    editing?.let { a -> AccountDialog(a, isNew = accounts.none { it.key == a.key }) { editing = null } }
}

@Composable
private fun AccountDialog(account: AccountEntity, isNew: Boolean, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(account.name) }
    var pkg by remember { mutableStateOf(account.pkg) }
    var salary by remember { mutableStateOf(account.salary) }
    var picking by remember { mutableStateOf(false) }
    // Vacío = no se toca el saldo. Lo escrito pasa a ser el saldo de ahora; lo que se mueva después se suma o resta.
    var balance by remember { mutableStateOf("") }
    val isCash = account.key == Account.CASH

    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text(if (isNew) "Nueva cuenta" else account.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre (como aparece en la tarjeta)") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(
                    balance, { if (isAmountInput(it)) balance = it }, Modifier.fillMaxWidth(),
                    label = { Text("Saldo actual (€)") }, placeholder = { Text("Déjalo vacío para no cambiarlo") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(14.dp),
                )
                if (!isCash) {
                    Column(Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 6.dp)) {
                        Text("App del banco", style = MaterialTheme.typography.titleSmall)
                        Text(appLabel(context, pkg) ?: "Ninguna · toca para elegir", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(salary, { salary = it })
                        Text("Aquí cobro la nómina", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(
                    "Los pagos con Wallet se apuntan a la cuenta cuyo nombre aparece en la tarjeta (p. ej. «Revolut Visa»).",
                    style = MaterialTheme.typography.bodySmall, color = Calma.muted,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                scope.launch {
                    val cents = if (balance.any(Char::isDigit)) amountInputCents(balance) ?: 0L else null
                    c.db.accounts().upsert(
                        (c.db.accounts().all().firstOrNull { it.key == account.key } ?: account)
                            .copy(name = name.trim(), pkg = pkg, salary = salary).let { if (cents != null) it.withTypedBalance(cents, isNew, Instant.now()) else it },
                    )
                    if (salary) c.db.accounts().setSalary(account.key)
                }
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            if (!isNew && !isCash) TextButton(onClick = {
                scope.launch {
                    if (c.db.accounts().usage(account.key) > 0) {
                        Toast.makeText(context, "Tiene movimientos: no se puede eliminar. Quítale la app si ya no la usas.", Toast.LENGTH_LONG).show()
                    } else {
                        c.db.accounts().delete(account); onDismiss()
                    }
                }
            }) { Text("Eliminar", color = Calma.warnText) }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
    if (picking) AppPicker(onDismiss = { picking = false }) { picked -> pkg = picked; picking = false }
}

@Composable
private fun AppPicker(onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    val apps = remember { launchableApps(context) }
    var query by remember { mutableStateOf("") }
    val shown = apps.filter { query.isBlank() || it.first.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text("App del banco") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Buscar") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.second }) { (label, pkg) ->
                        Text(label, Modifier.fillMaxWidth().clickable { onPick(pkg) }.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        HorizontalDivider(color = Calma.line)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Sin app") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
