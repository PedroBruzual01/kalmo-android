package app.finanzas

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.finanzas.capture.Extras
import app.finanzas.security.restoreLocked
import app.finanzas.security.shouldRelock
import app.finanzas.ui.AppRoot
import app.finanzas.ui.OpenRequest
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.lock.LockScreen
import app.finanzas.ui.onboarding.OnboardingScreen
import app.finanzas.ui.settings.BackupSection
import app.finanzas.ui.settings.SecuritySection
import app.finanzas.ui.settings.rememberExcelExport
import app.finanzas.ui.theme.Calma
import app.finanzas.ui.theme.CalmaTheme
import java.time.Instant

class MainActivity : ComponentActivity() {
    private val request = mutableStateOf<OpenRequest?>(null)
    private val locked = mutableStateOf(true)
    private var backgroundedAt: Instant? = null

    /** Bloquea al volver a la app tras 60 s o más fuera de ella. */
    private val relockObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) { backgroundedAt = Instant.now() }
        override fun onStart(owner: LifecycleOwner) {
            if (backgroundedAt != null && shouldRelock(backgroundedAt, Instant.now())) locked.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Que la vista de apps recientes no muestre cifras.
        setRecentsScreenshotEnabled(false)
        if (savedInstanceState == null) {
            handle(intent)
        } else {
            val savedAt = savedInstanceState.getLong("savedAt", 0).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
            locked.value = restoreLocked(savedInstanceState.getBoolean("locked", true), savedAt, Instant.now())
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(relockObserver)
        val container = (application as FinanzasApp).container
        setContent {
            CalmaTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    val onboarded by container.settings.onboarded.collectAsState(initial = null)
                    when {
                        onboarded == null -> Box(Modifier.fillMaxSize().background(Calma.background))
                        onboarded == false -> OnboardingScreen { locked.value = false }
                        locked.value -> LockScreen { locked.value = false }
                        else -> {
                            val export = rememberExcelExport()
                            AppRoot(request.value, onExport = export, settingsExtra = { BackupSection(); SecuritySection() })
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", locked.value)
        outState.putLong("savedAt", Instant.now().toEpochMilli())
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(relockObserver)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Avisos y el botón del panel abren la app en una pantalla concreta (tras el PIN). */
    private fun handle(intent: Intent?) {
        intent ?: return
        val open = intent.getStringExtra(Extras.OPEN)
        val id = intent.getLongExtra(Extras.MOVEMENT_ID, -1).takeIf { it > 0 }
        if (open != null || id != null) request.value = OpenRequest(open, id)
    }
}
