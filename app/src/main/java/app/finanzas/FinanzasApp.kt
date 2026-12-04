package app.finanzas

import android.app.Application

class FinanzasApp : Application() {
    /** Punto único de creación de dependencias (sin framework de inyección: no hace falta). */
    val container: AppContainer by lazy { AppContainer(this) }
}
