package app.finanzas.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.domain.parseEuroAmount
import app.finanzas.security.Pin
import app.finanzas.ui.components.CalmaCard
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.PrimaryButton
import app.finanzas.ui.components.SecondaryButton
import app.finanzas.ui.lock.PinPad
import app.finanzas.ui.settings.BackupSection
import app.finanzas.ui.theme.Calma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STEPS = 8

/** Configuración inicial, en orden: PIN → permisos → HyperOS → dinero → fijos → huchas → copia. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val next: () -> Unit = { step++ }
    Column(Modifier.fillMaxSize().background(Calma.background).systemBarsPadding().imePadding()) {
        Text("Paso ${step + 1} de $STEPS", Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.labelMedium, color = Calma.muted)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (step) {
                0 -> PinStep(next)
                1 -> ListenerStep(next)
                2 -> PostNotificationsStep(next)
                3 -> ExactAlarmStep(next)
                4 -> HyperOsStep(next)
                5 -> MoneyStep(next)
                6 -> FixedAndPiggyStep(next)
                else -> BackupStep(onDone)
            }
        }
    }
}

@Composable
private fun Title(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Calma.muted)
}

@Composable
private fun PinStep(next: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    PinPad(
        title = if (first == null) "Crea tu PIN" else "Repite el PIN",
        subtitle = "6 dígitos para abrir la app. Tus datos solo están en este móvil.",
        error = error,
    ) { pin ->
        when {
            first == null -> { first = pin; error = null }
            pin != first -> { first = null; error = "No coinciden. Vuelve a empezar." }
            else -> scope.launch {
                val hash = withContext(Dispatchers.Default) { Pin.hash(pin) }
                c.settings.setPinHash(hash)
                next()
            }
        }
    }
}

@Composable
private fun PermissionStep(title: String, body: String, granted: Boolean, action: String, onAction: () -> Unit, next: () -> Unit) {
    Title(title, body)
    CalmaCard(padding = 16.dp) {
        Text(if (granted) "✓ Listo" else "Pendiente", Modifier.padding(vertical = 12.dp), color = if (granted) Calma.accent else Calma.warnText, style = MaterialTheme.typography.titleSmall)
    }
    if (!granted) PrimaryButton(action, onAction, Modifier.fillMaxWidth())
    if (granted) PrimaryButton("Continuar", next, Modifier.fillMaxWidth())
    else TextButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Ahora no", color = Calma.muted) }
}

@Composable
private fun ListenerStep(next: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        granted = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        onPauseOrDispose { }
    }
    PermissionStep(
        "Captura automática",
        "Para apuntar tus pagos solo, la app necesita leer las notificaciones de Google Wallet, Revolut y Sabadell. El resto se ignora y nada sale del móvil.\n\nEn la lista, activa «Finanzas».",
        granted, "Dar acceso a notificaciones",
        { context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, next,
    )
}

@Composable
private fun PostNotificationsStep(next: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    PermissionStep(
        "Avisos", "Para enseñarte cada pago con los botones «Correcto» y «Cambiar», y el repaso de las 22:00.",
        granted, "Permitir avisos", { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }, next,
    )
}

@Composable
private fun ExactAlarmStep(next: () -> Unit) {
    val context = LocalContext.current
    val alarms = context.getSystemService(android.app.AlarmManager::class.java)
    var granted by remember { mutableStateOf(alarms.canScheduleExactAlarms()) }
    LifecycleResumeEffect(Unit) { granted = alarms.canScheduleExactAlarms(); onPauseOrDispose { } }
    PermissionStep(
        "Repaso a su hora", "Para que el repaso llegue a las 22:00 en punto y no minutos después.",
        granted, "Permitir alarmas exactas",
        { context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }, next,
    )
}

@SuppressLint("BatteryLife")
@Composable
private fun HyperOsStep(next: () -> Unit) {
    val context = LocalContext.current
    val power = context.getSystemService(PowerManager::class.java)
    var battery by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    LifecycleResumeEffect(Unit) { battery = power.isIgnoringBatteryOptimizations(context.packageName); onPauseOrDispose { } }
    Title(
        "Que HyperOS no la cierre",
        "Xiaomi cierra apps en segundo plano para ahorrar batería. Si lo hace con esta, los pagos no se apuntan y no avisa. Son dos ajustes, una sola vez:",
    )
    CalmaCard(padding = 16.dp) {
        Text("1. Batería sin restricciones", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
        Text(if (battery) "✓ Listo" else "Pendiente", color = if (battery) Calma.accent else Calma.warnText, style = MaterialTheme.typography.bodySmall)
        if (!battery) SecondaryButton("Quitar restricción de batería", {
            context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
        Text("2. Inicio automático", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
        Text("Activa «Inicio automático» para Finanzas. HyperOS no permite comprobarlo desde la app.", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
        SecondaryButton("Abrir inicio automático", { openAutostart(context) }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
    }
    PrimaryButton("Hecho", next, Modifier.fillMaxWidth())
}

/** Pantalla de inicio automático de MIUI/HyperOS; si no existe, los ajustes de la app. */
private fun openAutostart(context: Context) {
    val miui = Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
    val fallback = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    runCatching { context.startActivity(miui) }.onFailure { context.startActivity(fallback) }
}

@Composable
private fun MoneyStep(next: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    var salary by remember { mutableStateOf("") }
    var savings by remember { mutableStateOf("") }
    Title("Tu mes", "Con esto la app calcula cuánto te queda. La nómina se detecta sola cuando llega a Revolut; el importe aproximado sirve para reconocerla.")
    MoneyField("Nómina aproximada (€)", salary) { salary = it }
    MoneyField("Ahorro que apartas cada mes (€)", savings) { savings = it }
    PrimaryButton("Continuar", {
        scope.launch {
            parseEuroAmount(salary)?.let { c.settings.setSalaryApproxCents(it) }
            parseEuroAmount(savings)?.let { c.settings.setSavingsMonthlyCents(it) }
            next()
        }
    }, Modifier.fillMaxWidth())
}

@Composable
private fun MoneyField(label: String, value: String, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        isError = value.isNotEmpty() && parseEuroAmount(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
    )

private class FixedDraft(name: String) {
    var name by mutableStateOf(name)
    var amount by mutableStateOf("")
    var day by mutableStateOf("")
}

@Composable
private fun FixedAndPiggyStep(next: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val drafts = remember { mutableStateListOf(FixedDraft("Gimnasio"), FixedDraft("Cochera"), FixedDraft("Claude Pro")) }
    var insurance by remember { mutableStateOf("") }
    var insuranceMonth by remember { mutableStateOf("") }
    Title("Gastos fijos", "Se descuentan al empezar el mes para que «te quedan» sea real desde el día 1. Deja en blanco lo que no tengas.")
    drafts.forEach { d ->
        CalmaCard(padding = 16.dp) {
            OutlinedTextField(d.name, { d.name = it }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Nombre") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(d.amount, { d.amount = it }, Modifier.weight(1f), label = { Text("€/mes") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(d.day, { d.day = it }, Modifier.weight(1f), label = { Text("Día de cobro") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
            }
        }
    }
    TextButton(onClick = { drafts += FixedDraft("") }) { Text("+ Otro fijo", color = Calma.accent) }
    Title("Seguro semestral", "La app apartará 1/6 cada mes en una hucha, para que el mes en que se cobra no se desplome.")
    MoneyField("Importe del seguro cada 6 meses (€)", insurance) { insurance = it }
    OutlinedTextField(insuranceMonth, { insuranceMonth = it }, Modifier.fillMaxWidth(), label = { Text("Próximo mes de cobro (1-12)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(16.dp))
    PrimaryButton("Continuar", {
        scope.launch {
            drafts.forEach { d ->
                val cents = parseEuroAmount(d.amount) ?: return@forEach
                if (d.name.isBlank() || cents <= 0) return@forEach
                val day = d.day.toIntOrNull()?.coerceIn(1, 31) ?: 1
                c.db.fixedExpenses().upsert(FixedExpenseEntity(name = d.name.trim(), amountCents = cents, dayOfMonth = day, matchKeyword = d.name.trim().split(" ").first(), categoryId = null))
            }
            parseEuroAmount(insurance)?.takeIf { it > 0 }?.let { total ->
                c.db.piggyBanks().upsert(PiggyBankEntity(name = "Seguro", targetCents = total, monthlyCents = total / 6, savedCents = 0, dueMonth = insuranceMonth.toIntOrNull()?.takeIf { it in 1..12 }))
            }
            next()
        }
    }, Modifier.fillMaxWidth())
}

@Composable
private fun BackupStep(onDone: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    Title("Copia de seguridad", "Elige una carpeta (por ejemplo de Google Drive) y una contraseña. Cada semana se guardará ahí una copia cifrada. Puedes hacerlo luego en Ajustes.")
    BackupSection()
    PrimaryButton("Empezar a usar la app", {
        scope.launch {
            onDone()
            c.settings.setOnboarded()
            c.reschedule()
        }
    }, Modifier.fillMaxWidth())
}
