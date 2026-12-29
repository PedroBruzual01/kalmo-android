package app.finanzas.ui.stats

import app.finanzas.budget.CycleRange
import app.finanzas.budget.currentCycle
import app.finanzas.budget.netByCategory
import app.finanzas.data.CategoryEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PiggyBankEntity
import java.time.LocalDate
import kotlin.math.roundToInt

/** Gasto neto por categoría con su nombre, de mayor a menor (fijos y aplazados incluidos; sin traspasos). */
fun byCategory(movements: List<MovementEntity>, categories: List<CategoryEntity>): List<Pair<String, Long>> {
    val names = categories.associate { it.id to it.name }
    return netByCategory(movements)
        .filterValues { it > 0 }
        .map { (id, v) -> (id?.let { names[it] } ?: "Sin categoría") to v }
        .sortedByDescending { it.second }
}

/**
 * Los últimos `n` ciclos, del más antiguo al actual. Cada uno acaba el día antes de que empiece el
 * siguiente, para que ningún día quede fuera de las estadísticas.
 */
fun pastCycles(today: LocalDate, salaryDates: List<LocalDate>, n: Int): List<CycleRange> {
    val result = ArrayDeque<CycleRange>()
    var cycle = currentCycle(today, salaryDates)
    result.addFirst(cycle)
    repeat(n - 1) {
        // El día 26 anterior al inicio cae siempre dentro del ciclo previo.
        val start = cycle.start
        val probe = if (start.dayOfMonth >= 27) start.withDayOfMonth(26) else start.minusMonths(1).withDayOfMonth(26)
        val prev = currentCycle(probe, salaryDates)
        cycle = CycleRange(prev.start, start.minusDays(1))
        result.addFirst(cycle)
    }
    return result.toList()
}

/** La categoría que más ha crecido respecto a su media (≥ 15 %), como "Comer fuera" a 18. */
fun biggestGrowth(current: Map<String, Long>, history: List<Map<String, Long>>): Pair<String, Int>? {
    if (history.isEmpty()) return null
    return current.mapNotNull { (name, value) ->
        val avg = history.map { it[name] ?: 0L }.average()
        if (avg <= 0) null else name to ((value - avg) * 100 / avg).roundToInt()
    }.filter { it.second >= 15 }.maxByOrNull { it.second }
}

/** Al empezar un ciclo, cada hucha aparta su cantidad mensual (sin pasar del objetivo). */
fun rolloverPiggies(piggies: List<PiggyBankEntity>, newCycles: Int): List<PiggyBankEntity> =
    piggies.map { p ->
        val added = p.savedCents + p.monthlyCents * newCycles
        p.copy(savedCents = if (p.targetCents > 0) minOf(p.targetCents, added) else added)
    }

/** Ciclos nuevos desde el último reparto a las huchas, contados por el mes en que acaba cada ciclo. */
fun cyclesElapsed(lastEnd: LocalDate?, currentEnd: LocalDate): Int {
    if (lastEnd == null) return 0
    val months = (currentEnd.year - lastEnd.year) * 12 + (currentEnd.monthValue - lastEnd.monthValue)
    return months.coerceAtLeast(0)
}
