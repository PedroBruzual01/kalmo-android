package app.finanzas.budget

import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.InstallmentEntity
import app.finanzas.data.PeriodicEntity
import app.finanzas.data.movement
import app.finanzas.domain.Account
import app.finanzas.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DueChargesTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val gym = FixedExpenseEntity(1, "Gimnasio", 3000, 5, "gimnasio", 4)
    private val rent = FixedExpenseEntity(2, "Alquiler", 50000, 28, "alquiler", null)
    private val phone = InstallmentEntity(1, "Móvil", 59900, 5240, 12, LocalDate.of(2026, 10, 17))
    private val garage = PeriodicEntity(1, "Cochera", 15000, 3, LocalDate.of(2026, 9, 20))
    private fun noon(d: LocalDate): Instant = d.atTime(12, 0).toInstant(ZoneOffset.UTC)
    private fun due(linked: List<app.finanzas.data.MovementEntity> = emptyList(), on: LocalDate = today) =
        dueCharges(listOf(gym, rent), listOf(phone), listOf(garage), linked, on, ZoneOffset.UTC)

    @Test
    fun everyChargeWhoseDayHasComeIsAskedOldestFirst() {
        val d = due()
        assertEquals(listOf("Alquiler", "Gimnasio", "Móvil", "Cochera"), d.map { it.name })
        assertEquals(listOf(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 17), today), d.map { it.date })
        assertEquals(listOf(50000L, 3000L, 5240L, 15000L), d.map { it.amountCents })
        assertEquals(4, d.map { it.key }.toSet().size)
    }

    @Test
    fun chargesAlreadyRecordedOrSkippedAreNotAskedAgain() {
        val linked = listOf(
            movement(at = noon(LocalDate.of(2026, 12, 7))).copy(fixedId = 1), // el banco cobró 2 días tarde
            movement(at = noon(LocalDate.of(2026, 12, 17)), status = Status.DISCARDED).copy(installmentId = 1), // «no este mes»
        )
        assertEquals(listOf("Alquiler", "Cochera"), due(linked).map { it.name })
    }

    @Test
    fun lastMonthsPaymentDoesNotCountForThisMonth() =
        assertEquals(true, due(listOf(movement(at = noon(LocalDate.of(2026, 11, 5))).copy(fixedId = 1))).any { it.name == "Gimnasio" })

    @Test
    fun nothingBeforeItsDayNorAfterTheLastInstallment() {
        assertEquals(false, due(on = LocalDate.of(2026, 12, 19)).any { it.name == "Cochera" })
        val done = phone.copy(count = 2) // la última fue el 17 de noviembre
        assertEquals(0, dueCharges(emptyList(), listOf(done), emptyList(), emptyList(), today, ZoneOffset.UTC).size)
    }

    @Test
    fun suggestsTheAccountUsedLastTime() {
        assertNull(due().first().account)
        val before = movement(at = noon(LocalDate.of(2026, 11, 5))).copy(fixedId = 1, account = Account.SABADELL)
        assertEquals(Account.SABADELL, due(listOf(before)).first { it.name == "Gimnasio" }.account)
    }

    @Test
    fun aConfirmedChargeMovedToAnotherDateIsNotAskedAgain() {
        val c = due().first { it.name == "Gimnasio" }
        val moved = movement(at = noon(LocalDate.of(2026, 12, 20)), key = c.key).copy(fixedId = 1)
        assertEquals(false, due(listOf(moved)).any { it.name == "Gimnasio" })
    }
}
