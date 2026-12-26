package app.finanzas.ui

import app.finanzas.AppContainer
import app.finanzas.FinanzasApp
import app.finanzas.budget.DueCharge
import app.finanzas.budget.OpenDebt
import app.finanzas.budget.matchPrepaid
import app.finanzas.budget.openDebts
import app.finanzas.data.AccountEntity
import app.finanzas.data.CategoryEntity
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.ui.home.HomeInputs
import app.finanzas.ui.home.HomeState
import app.finanzas.ui.home.buildHomeState
import app.finanzas.ui.home.localDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Estado de la portada, recalculado cada vez que cambia cualquier dato.
 * shortcut: lee todos los movimientos y filtra en memoria; para un uso personal son pocos miles. Si crece mucho, filtrar por ciclo en SQL.
 */
@Suppress("UNCHECKED_CAST")
fun AppContainer.homeState(): Flow<HomeState> = combine(
    listOf(
        db.movements().observeAll(), db.salaries().observeAll(), db.fixedExpenses().observeAll(),
        db.piggyBanks().observeAll(), db.limits().observeAll(), db.categories().observeAll(),
        settings.savingsMonthlyCents, settings.salaryApproxCents, db.accounts().observeAll(), db.installments().observeAll(), db.periodics().observeAll(), db.movements().observeLinkedCharges(),
    ),
) { v ->
    buildHomeState(
        HomeInputs(
            movements = v[0] as List<MovementEntity>,
            salaries = v[1] as List<SalaryEntity>,
            fixed = v[2] as List<FixedExpenseEntity>,
            piggies = v[3] as List<PiggyBankEntity>,
            limits = v[4] as List<CategoryLimitEntity>,
            categories = v[5] as List<CategoryEntity>,
            savingsCents = v[6] as Long,
            salaryApproxCents = v[7] as Long,
            today = LocalDate.now(),
            accounts = v[8] as List<AccountEntity>,
            installments = v[9] as List<app.finanzas.data.InstallmentEntity>,
            periodics = v[10] as List<app.finanzas.data.PeriodicEntity>,
            linkedCharges = v[11] as List<MovementEntity>,
        ),
    )
}

/** Lanza un cambio de datos fuera de la pantalla y revisa límites después. */
fun AppContainer.change(block: suspend AppContainer.() -> Unit) {
    (context.applicationContext as FinanzasApp).appScope.launch {
        block()
        afterChange()
    }
}

/** Enseña un aviso con «Deshacer» tras descartar algo; el bloque lo devuelve a como estaba. */
typealias Undoable = (message: String, undo: suspend AppContainer.() -> Unit) -> Unit

/** Lo que me deben, al día con cada cambio. */
fun AppContainer.openDebts(): Flow<List<OpenDebt>> = combine(db.debts().observeAll(), db.movements().observeAll(), ::openDebts)

/** Dice de qué cobro compartido parece el adelanto un dinero recibido. */
fun AppContainer.prepaidMatcher(): Flow<(MovementEntity) -> DueCharge?> =
    combine(db.fixedExpenses().observeAll(), db.installments().observeAll(), db.periodics().observeAll(), db.movements().observeAll()) { f, i, p, all ->
        { m -> matchPrepaid(f, i, p, all, m.localDate(), m.merchant, m.amountCents) }
    }
