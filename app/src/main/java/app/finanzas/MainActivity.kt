package app.finanzas

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import app.finanzas.capture.Extras
import app.finanzas.ui.AppRoot
import app.finanzas.ui.OpenRequest
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.settings.BackupSection
import app.finanzas.ui.settings.rememberExcelExport
import app.finanzas.ui.theme.CalmaTheme

class MainActivity : ComponentActivity() {
    private val request = mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        val container = (application as FinanzasApp).container
        setContent {
            CalmaTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    val export = rememberExcelExport()
                    AppRoot(request.value, onExport = export, settingsExtra = { BackupSection() })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Avisos y el botón del panel abren la app en una pantalla concreta. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val open = intent.getStringExtra(Extras.OPEN)
        val id = intent.getLongExtra(Extras.MOVEMENT_ID, -1).takeIf { it > 0 }
        if (open != null || id != null) request.value = OpenRequest(open, id)
    }
}
