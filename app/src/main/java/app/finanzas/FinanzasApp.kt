package app.finanzas

import android.app.Application
import app.finanzas.backup.BackupWorker
import app.finanzas.capture.Channels
import app.finanzas.data.Seed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FinanzasApp : Application() {
    /** Punto único de creación de dependencias (sin framework de inyección: no hace falta). */
    val container: AppContainer by lazy { AppContainer(this) }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Channels.create(this)
        appScope.launch {
            Seed.populate(container.db)
            container.reschedule()
            container.rolloverIfNewCycle()
            BackupWorker.schedule(this@FinanzasApp)
        }
    }
}
