package app.finanzas.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.finanzas.AppContainer
import app.finanzas.backup.BackupPassword
import app.finanzas.backup.WrongPasswordException
import app.finanzas.backup.restoreBackup
import app.finanzas.backup.writeBackup
import app.finanzas.capture.accountLabel
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.export.DayGroup
import app.finanzas.export.MovementRow
import app.finanzas.budget.totalBalanceAt
import app.finanzas.budget.byCategory
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Status
import app.finanzas.ui.movements.daySpent
import java.time.ZoneId
import app.finanzas.export.exportXlsx
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.home.localDate
import app.finanzas.ui.theme.Calma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/**
 * Todos los movimientos (sin descartados) agrupados por día, del más reciente al más antiguo, con lo gastado
 * cada día y el saldo total de las cuentas al acabarlo.
 */
suspend fun AppContainer.exportDays(zone: ZoneId = ZoneId.systemDefault()): List<DayGroup> {
    val cats = db.categories().all().associate { it.id to it.name }
    val accounts = db.accounts().all()
    val all = db.movements().all()
    fun row(m: MovementEntity) =
        MovementRow(
            date = m.localDate(zone),
            concept = m.merchant ?: m.note.orEmpty(),
            category = (m.shownIncome?.label ?: m.categoryId?.let { cats[it] }).orEmpty(),
            kind = when (m.kind) { Kind.EXPENSE -> "Gasto"; Kind.INCOME -> "Ingreso"; Kind.REFUND -> "Devolución"; Kind.TRANSFER -> "Traspaso" },
            method = when (m.method) { Method.CARD -> "Tarjeta"; Method.BIZUM -> "Bizum"; Method.CASH -> "Efectivo"; Method.TRANSFER -> "Transferencia" },
            account = accountLabel(m.account, accounts),
            amountCents = if (m.kind == Kind.EXPENSE || (m.kind == Kind.TRANSFER && m.direction == app.finanzas.domain.Direction.OUT)) -m.amountCents else m.amountCents,
        )
    return all.filter { it.status != Status.DISCARDED }
        .sortedByDescending { it.occurredAt }
        .groupBy { it.localDate(zone) }
        .map { (day, ms) ->
            // Último instante del día: el saldo incluye todo lo de ese día.
            val endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)
            DayGroup(day, ms.flatMap { it.byCategory() }.map(::row), daySpent(ms, all), totalBalanceAt(accounts, all, endOfDay))
        }
}

/** Devuelve una acción que pregunta dónde guardar el Excel y lo escribe. */
@Composable
fun rememberExcelExport(): () -> Unit {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { exportXlsx(c.exportDays(), it) } }.isSuccess
            }
            Toast.makeText(context, if (ok) "Excel guardado" else "No se pudo guardar el Excel", Toast.LENGTH_SHORT).show()
        }
    }
    return { launcher.launch("kalmo-${LocalDate.now()}.xlsx") }
}

private enum class BackupDialog { PASSWORD, RESTORE }

@Composable
fun BackupSection() {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folder by c.settings.backupFolderUri.collectAsState(initial = null)
    val hasPassword by c.settings.backupPasswordEncrypted.collectAsState(initial = null)
    var dialog by remember { mutableStateOf<BackupDialog?>(null) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val export = rememberExcelExport()

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        scope.launch { c.settings.setBackupFolderUri(uri.toString()) }
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { restoreUri = uri; dialog = BackupDialog.RESTORE }
    }

    Section("Copia de seguridad y Excel") {
        SettingRow("Carpeta de la copia", if (folder == null) "Sin elegir (p. ej. una carpeta de Drive)" else "Elegida · copia automática semanal", warn = folder == null) { pickFolder.launch(null) }
        SettingRow("Contraseña de la copia", if (hasPassword == null) "Sin elegir" else "Configurada", warn = hasPassword == null) { dialog = BackupDialog.PASSWORD }
        SettingRow("Hacer copia ahora", "Se guarda cifrada en la carpeta elegida") {
            scope.launch {
                val msg = withContext(Dispatchers.IO) { runCatching { c.writeBackup() }.fold({ "Copia guardada: $it" }, { it.message ?: "No se pudo hacer la copia" }) }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
        SettingRow("Restaurar una copia", "Sustituye los datos actuales") { pickBackup.launch(arrayOf("*/*")) }
        SettingRow("Exportar a Excel", "Todos los movimientos") { export() }
    }

    when (dialog) {
        BackupDialog.PASSWORD -> PasswordDialog(
            title = "Contraseña de la copia",
            message = "Apúntala en un lugar seguro: sin ella no se puede abrir la copia si pierdes el móvil.",
            confirmTwice = true, onDismiss = { dialog = null },
        ) { pw -> scope.launch { c.settings.setBackupPasswordEncrypted(BackupPassword.seal(pw)) } }
        BackupDialog.RESTORE -> PasswordDialog(
            title = "Restaurar copia", message = "Se sustituirán todos los datos actuales por los de la copia.",
            confirmTwice = false, onDismiss = { dialog = null },
        ) { pw ->
            val uri = restoreUri ?: return@PasswordDialog
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try { c.restoreBackup(uri, pw); "Copia restaurada" } catch (_: WrongPasswordException) { "Contraseña incorrecta o copia dañada" } catch (e: Exception) { "No se pudo restaurar: ${e.message}" }
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
        null -> Unit
    }
}

@Composable
private fun PasswordDialog(title: String, message: String, confirmTwice: Boolean, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val valid = a.length >= 8 && (!confirmTwice || a == b)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text("Contraseña (mín. 8)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(14.dp))
                if (confirmTwice) OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text("Repítela") }, singleLine = true, isError = b.isNotEmpty() && a != b, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onOk(a); onDismiss() }) { Text("Aceptar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
