package app.finanzas

import android.content.Context
import app.finanzas.budget.CycleRange
import app.finanzas.budget.IncomeClassifier
import app.finanzas.budget.LimitAlerts
import app.finanzas.budget.currentCycle
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Parsers
import app.finanzas.capture.PaymentNotifier
import app.finanzas.capture.notifyLimit
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementRepository
import app.finanzas.data.Settings
import app.finanzas.schedule.Scheduler
import app.finanzas.schedule.nextStreak
import app.finanzas.ui.stats.cyclesElapsed
import app.finanzas.ui.stats.rolloverPiggies
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Crea y comparte las piezas de la app (base de datos, repositorios, ajustes). */
class AppContainer(val context: Context) {
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val settings: Settings by lazy { Settings(context) }
    val movements: MovementRepository by lazy { MovementRepository(db) }
    val notifier: PaymentNotifier by lazy { PaymentNotifier(context, db) }
    val incomeClassifier: IncomeClassifier by lazy { IncomeClassifier(db) { settings.salaryApproxCents.first() } }
    val capture: CapturePipeline by lazy { CapturePipeline(db, notifier, Parsers::parse, incomeClassifier::autoClassify) }
    private val limitAlerts: LimitAlerts by lazy {
        LimitAlerts(db) { catId, threshold, spent, limit ->
            val name = db.categories().get(catId)?.name ?: "Categoría"
            notifyLimit(context, name, threshold, spent, limit, catId)
        }
    }

    suspend fun cycle(today: LocalDate = LocalDate.now()): CycleRange =
        currentCycle(today, db.salaries().all().map { it.date })

    /** Llamar tras cualquier cambio de movimientos: revisa límites del ciclo actual. */
    suspend fun afterChange() = limitAlerts.evaluate(cycle())

    /** "No hay nada más": cierra el día y actualiza la racha. */
    suspend fun closeDay(today: LocalDate = LocalDate.now()) {
        val streak = nextStreak(settings.lastClosedDay.first(), today, settings.streakDays.first())
        settings.setStreak(streak, today)
    }

    private val rolloverLock = Mutex()

    /**
     * Al empezar un ciclo nuevo, cada hucha aparta su parte. Se cuenta por el fin del ciclo (siempre el 26),
     * así que si la nómina mueve el inicio del 27 al 29 no se aparta dos veces. Se llama al abrir la app y en cada aviso.
     */
    suspend fun rolloverIfNewCycle(today: LocalDate = LocalDate.now()) = rolloverLock.withLock {
        val end = cycle(today).endInclusive
        val cycles = cyclesElapsed(settings.lastCycleEnd.first(), end)
        if (cycles > 0) rolloverPiggies(db.piggyBanks().all(), cycles).forEach { db.piggyBanks().upsert(it) }
        settings.setLastCycleEnd(end)
    }

    suspend fun reschedule() =
        Scheduler(context).schedule(settings.reminderTime.first(), settings.weeklySummary.first())
}
