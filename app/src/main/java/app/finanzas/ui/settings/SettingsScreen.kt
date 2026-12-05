package app.finanzas.ui.settings

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import app.finanzas.domain.formatEuros
import app.finanzas.domain.parseEuroAmount
import app.finanzas.ui.change
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.FormDialog
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.ScreenTitle
import app.finanzas.ui.components.SectionLabel
import app.finanzas.ui.components.moneyField
import app.finanzas.ui.theme.Calma
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private enum class Dialog { REMINDER, WEEKLY, SALARY, SAVINGS, CATEGORIES, RAW }

@Composable
fun SettingsScreen(contentPadding: PaddingValues, onBack: () -> Unit, extraSections: @Composable ColumnScope.() -> Unit = {}) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val reminder by c.settings.reminderTime.collectAsState(initial = LocalTime.of(22, 0))
    val weekly by c.settings.weeklySummary.collectAsState(initial = DayOfWeek.SUNDAY to LocalTime.of(21, 30))
    val salary by c.settings.salaryApproxCents.collectAsState(initial = 0L)
    val savings by c.settings.savingsMonthlyCents.collectAsState(initial = 0L)
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val listening = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    val hhmm = DateTimeFormatter.ofPattern("HH:mm")

    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") } }
        item { ScreenTitle("Ajustes") }
        item {
            Section("Captura de pagos") {
                SettingRow("Acceso a notificaciones", if (listening) "Activado" else "Desactivado: la captura no funciona", warn = !listening) {
                    context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SettingRow("Ver notificaciones capturadas", "Para comprobar qué ha leído la app") { dialog = Dialog.RAW }
            }
        }
        item { AccountsSection() }
        item {
            Section("Avisos") {
                SettingRow("Repaso del día", reminder.format(hhmm)) { dialog = Dialog.REMINDER }
                SettingRow("Resumen semanal", "Domingo, ${weekly.second.format(hhmm)}") { dialog = Dialog.WEEKLY }
            }
        }
        item {
            Section("Dinero") {
                SettingRow("Sueldo aproximado", if (salary > 0) formatEuros(salary, false) else "Sin configurar", warn = salary == 0L) { dialog = Dialog.SALARY }
                SettingRow("Ahorro mensual", formatEuros(savings, false)) { dialog = Dialog.SAVINGS }
                SettingRow("Categorías", "Nombres e iconos") { dialog = Dialog.CATEGORIES }
            }
        }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = extraSections) }
    }

    when (dialog) {
        Dialog.REMINDER -> TimeDialog("Repaso del día", reminder, { dialog = null }) { t -> c.change { settings.setReminderTime(t); reschedule() } }
        Dialog.WEEKLY -> TimeDialog("Resumen del domingo", weekly.second, { dialog = null }) { t -> c.change { settings.setWeeklySummary(DayOfWeek.SUNDAY, t); reschedule() } }
        Dialog.SALARY -> FormDialog("Sueldo aproximado", listOf(moneyField("Nómina mensual (€)", salary)), { dialog = null }) { v ->
            c.change { settings.setSalaryApproxCents(parseEuroAmount(v[0]) ?: 0) }
        }
        Dialog.SAVINGS -> FormDialog("Ahorro mensual", listOf(moneyField("Apartar al cobrar (€)", savings)), { dialog = null }) { v ->
            c.change { settings.setSavingsMonthlyCents(parseEuroAmount(v[0]) ?: 0) }
        }
        Dialog.CATEGORIES -> CategoryEditor { dialog = null }
        Dialog.RAW -> RawNotificationsDialog { dialog = null }
        null -> Unit
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(top = 8.dp))
        CalmaCard(content = content)
    }
}

@Composable
fun SettingRow(title: String, value: String, warn: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodySmall, color = if (warn) Calma.warnText else Calma.muted)
        }
    }
}

@Composable
private fun TimeDialog(title: String, initial: LocalTime, onDismiss: () -> Unit, onSave: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onSave(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun RawNotificationsDialog(onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val raw by c.db.rawNotifications().observeRecent().collectAsState(initial = emptyList())
    val fmt = DateTimeFormatter.ofPattern("d/M HH:mm").withZone(java.time.ZoneId.systemDefault())
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text("Notificaciones capturadas") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (raw.isEmpty()) item { Text("Aún no ha llegado ninguna de Wallet ni de los bancos.", color = Calma.muted) }
                raw.forEach { n ->
                    item(key = n.id) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text("${fmt.format(n.postedAt)} · ${n.pkg.substringAfterLast('.')} · ${if (n.parsed) "entendida" else "no entendida"}", style = MaterialTheme.typography.labelSmall, color = if (n.parsed) Calma.accent else Calma.warnText)
                            Text(n.title, style = MaterialTheme.typography.titleSmall)
                            Text(n.text, style = MaterialTheme.typography.bodySmall, color = Calma.muted)
                        }
                        HorizontalDivider(color = Calma.line)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
