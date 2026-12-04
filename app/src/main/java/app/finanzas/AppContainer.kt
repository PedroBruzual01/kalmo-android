package app.finanzas

import android.content.Context
import app.finanzas.budget.IncomeClassifier
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Parsers
import app.finanzas.capture.PaymentNotifier
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementRepository
import app.finanzas.data.Settings
import kotlinx.coroutines.flow.first

/** Crea y comparte las piezas de la app (base de datos, repositorios, ajustes). */
class AppContainer(val context: Context) {
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val settings: Settings by lazy { Settings(context) }
    val movements: MovementRepository by lazy { MovementRepository(db) }
    val notifier: PaymentNotifier by lazy { PaymentNotifier(context, db) }
    val incomeClassifier: IncomeClassifier by lazy { IncomeClassifier(db) { settings.salaryApproxCents.first() } }
    val capture: CapturePipeline by lazy { CapturePipeline(db, notifier, Parsers::parse, incomeClassifier::autoClassify) }
}
