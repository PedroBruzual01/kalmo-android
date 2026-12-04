package app.finanzas.capture

import app.finanzas.domain.ParsedEvent
import java.time.Instant

/**
 * Intérpretes de las notificaciones de Wallet, Revolut y Sabadell.
 * shortcut: vacío hasta tener ejemplos reales del usuario (Tarea 3); sin ellos no se inventan formatos.
 */
object Parsers {
    val packages: Set<String> = emptySet()

    @Suppress("UNUSED_PARAMETER")
    fun parse(pkg: String, title: String, text: String, postedAt: Instant, key: String): ParsedEvent? = null
}
