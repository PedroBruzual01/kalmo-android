package app.finanzas.ui

import app.finanzas.data.CategoryEntity
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.data.movement
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.ui.home.HomeInputs
import app.finanzas.ui.home.buildHomeState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HomeStateTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 4)
    private fun on(d: LocalDate, h: Int = 12) = d.atTime(h, 0).atZone(zone).toInstant()

    private val cats = listOf(CategoryEntity(1, "Supermercado", "ShoppingCart", 0), CategoryEntity(2, "Comer fuera", "Restaurant", 1))

    private fun inputs(
        movements: List<app.finanzas.data.MovementEntity>,
        salaries: List<SalaryEntity> = listOf(SalaryEntity(LocalDate.of(2026, 11, 28), 136000)),
        salaryApprox: Long = 0,
    ) = HomeInputs(
        movements = movements, salaries = salaries,
        fixed = listOf(FixedExpenseEntity(1, "Gimnasio", 3990, 5, "gimnasio", null)),
        piggies = listOf(PiggyBankEntity(1, "Seguro", 30000, 5000, 15000, 3)),
        limits = listOf(CategoryLimitEntity(2, 20000)),
        categories = cats, savingsCents = 30000, salaryApproxCents = salaryApprox, today = today, zone = zone,
    )

    @Test
    fun mockupNumbers() {
        val ms = listOf(
            movement(amountCents = 136000, kind = Kind.INCOME, at = on(LocalDate.of(2026, 11, 28))).copy(incomeType = IncomeType.SALARY),
            movement(amountCents = 55400, kind = Kind.EXPENSE, categoryId = 1, at = on(LocalDate.of(2026, 12, 1))),
            movement(amountCents = 16400, kind = Kind.EXPENSE, categoryId = 2, at = on(today)),
            movement(amountCents = 999, kind = Kind.EXPENSE, at = on(LocalDate.of(2026, 11, 20))), // ciclo anterior
        )
        val s = buildHomeState(inputs(ms))
        // 1.360 − 39,90 fijo − 50 hucha − 300 ahorro = 970,10 disponibles; gastado 718 → quedan 252,10
        assertEquals(97010, s.summary.availableCents)
        assertEquals(71800, s.summary.spentCents)
        assertEquals(25210, s.summary.remainingCents)
        assertEquals(1, s.today.size)
        assertEquals(listOf("Comer fuera: 82 % del límite del mes"), s.warnings)
    }

    @Test
    fun pendingListedAndCounted() {
        val ms = listOf(
            movement(amountCents = 4000, kind = Kind.EXPENSE, status = Status.PENDING, merchant = "Repsol", at = on(today, 18)),
            movement(amountCents = 2399, kind = Kind.EXPENSE, status = Status.PENDING, merchant = "Amazon", at = on(today, 13)),
        )
        val s = buildHomeState(inputs(ms))
        assertEquals(listOf("Repsol", "Amazon"), s.pending.map { it.merchant })
        assertEquals(6399, s.summary.spentCents)
    }

    @Test
    fun installmentDueThisCycleIsSetAsideLikeAFixed() {
        val phone = app.finanzas.data.InstallmentEntity(name = "Móvil", totalCents = 59900, installmentCents = 5240, count = 12, firstDate = LocalDate.of(2026, 10, 5))
        val s = buildHomeState(inputs(listOf(movement(amountCents = 136000, kind = Kind.INCOME, at = on(LocalDate.of(2026, 11, 28))).copy(incomeType = IncomeType.SALARY))).copy(installments = listOf(phone)))
        assertEquals(136000 - 3990 - 5240 - 5000 - 30000L, s.summary.availableCents)
    }

    @Test
    fun periodicPaymentSetsAsideItsMonthlyShare() {
        val garage = app.finanzas.data.PeriodicEntity(name = "Cochera", amountCents = 15000, everyMonths = 3, chargeDate = LocalDate.of(2026, 10, 15))
        val s = buildHomeState(inputs(listOf(movement(amountCents = 136000, kind = Kind.INCOME, at = on(LocalDate.of(2026, 11, 28))).copy(incomeType = IncomeType.SALARY))).copy(periodics = listOf(garage)))
        assertEquals(136000 - 3990 - 5000 - 5000 - 30000L, s.summary.availableCents)
    }

    @Test
    fun everythingFixedThisMonthIsAddedUpWithItsParts() {
        val phone = app.finanzas.data.InstallmentEntity(name = "Móvil", totalCents = 59900, installmentCents = 5240, count = 12, firstDate = LocalDate.of(2026, 10, 5))
        val garage = app.finanzas.data.PeriodicEntity(name = "Cochera", amountCents = 15000, everyMonths = 3, chargeDate = LocalDate.of(2026, 10, 15))
        val s = buildHomeState(inputs(emptyList()).copy(installments = listOf(phone), periodics = listOf(garage)))
        assertEquals(
            listOf("Fijos" to 3990L, "Aplazados" to 5240L, "Cada X meses" to 5000L, "Huchas" to 5000L, "Ahorro" to 30000L),
            s.commitments,
        )
        assertEquals(49230L, s.committedCents)
        // Sin aplazados ni pagos cada X meses, no salen.
        assertEquals(listOf("Fijos", "Huchas", "Ahorro"), buildHomeState(inputs(emptyList())).commitments.map { it.first })
    }

    @Test
    fun beforeSalaryArrivesUsesApproximateSalary() {
        val s = buildHomeState(inputs(emptyList(), salaries = emptyList(), salaryApprox = 200000))
        assertEquals(200000 - 3990 - 5000 - 30000L, s.summary.availableCents)
    }
}
