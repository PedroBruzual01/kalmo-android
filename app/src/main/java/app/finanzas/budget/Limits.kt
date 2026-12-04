package app.finanzas.budget

import app.finanzas.data.AppDatabase
import app.finanzas.data.LimitAlertEntity

val LIMIT_THRESHOLDS = listOf(80, 100)

/** Umbrales (80 y 100 %) que el gasto ya alcanzó. */
fun reachedThresholds(limitCents: Long, spentCents: Long): List<Int> =
    if (limitCents <= 0) emptyList() else LIMIT_THRESHOLDS.filter { spentCents * 100 >= it * limitCents }

fun limitProgress(limitCents: Long, spentCents: Long): Float =
    if (limitCents <= 0) 0f else (spentCents.toFloat() / limitCents).coerceIn(0f, 1f)

/**
 * Revisa todos los límites del ciclo y avisa de cada umbral una sola vez.
 * Es idempotente: se puede llamar tras cada gasto, edición o al abrir la app.
 */
class LimitAlerts(
    private val db: AppDatabase,
    private val notify: suspend (categoryId: Long, threshold: Int, spentCents: Long, limitCents: Long) -> Unit,
) {
    suspend fun evaluate(cycle: CycleRange) {
        val (from, to) = cycle.instants()
        val spent = spentByCategory(db.movements().range(from, to))
        for (limit in db.limits().all()) {
            val s = spent[limit.categoryId] ?: 0
            for (t in reachedThresholds(limit.limitCents, s)) {
                if (db.limitAlerts().insertIgnore(LimitAlertEntity(limit.categoryId, cycle.start, t)) > 0) {
                    notify(limit.categoryId, t, s, limit.limitCents)
                }
            }
        }
    }
}
