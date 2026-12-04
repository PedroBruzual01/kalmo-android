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
import kotlinx.coroutines.flow.first
import java.time.LocalDate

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

    suspend fun reschedule() =
        Scheduler(context).schedule(settings.reminderTime.first(), settings.weeklySummary.first())
}
