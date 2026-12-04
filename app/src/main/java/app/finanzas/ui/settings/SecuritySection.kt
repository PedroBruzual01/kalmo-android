package app.finanzas.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.finanzas.security.Pin
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.lock.PinPad
import app.finanzas.ui.theme.Calma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SecuritySection() {
    var changing by remember { mutableStateOf(false) }
    Section("Seguridad") {
        SettingRow("Cambiar PIN", "6 dígitos") { changing = true }
    }
    if (changing) ChangePinDialog { changing = false }
}

private enum class Stage { OLD, NEW, REPEAT }

/** Pide el PIN actual, luego el nuevo dos veces. */
@Composable
private fun ChangePinDialog(onDone: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val stored by c.settings.pinHash.collectAsState(initial = null)
    var stage by remember { mutableStateOf(Stage.OLD) }
    var newPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Calma.background), verticalArrangement = Arrangement.Center) {
            PinPad(
                title = when (stage) { Stage.OLD -> "PIN actual"; Stage.NEW -> "Nuevo PIN"; Stage.REPEAT -> "Repite el nuevo PIN" },
                subtitle = null, error = error,
            ) { pin ->
                when (stage) {
                    Stage.OLD -> scope.launch {
                        val ok = stored?.let { s -> withContext(Dispatchers.Default) { Pin.verify(pin, s) } } ?: false
                        if (ok) { error = null; stage = Stage.NEW } else error = "PIN incorrecto"
                    }
                    Stage.NEW -> { newPin = pin; error = null; stage = Stage.REPEAT }
                    Stage.REPEAT -> if (pin != newPin) { error = "No coinciden"; stage = Stage.NEW } else scope.launch {
                        c.settings.setPinHash(withContext(Dispatchers.Default) { Pin.hash(pin) })
                        onDone()
                    }
                }
            }
        }
    }
}
