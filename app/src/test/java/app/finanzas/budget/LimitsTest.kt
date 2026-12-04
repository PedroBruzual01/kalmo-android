package app.finanzas.budget

import app.finanzas.data.AppDatabase
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.movement
import app.finanzas.data.testDb
import app.finanzas.domain.Kind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class LimitsTest {
    private lateinit var db: AppDatabase
    @Before fun setUp() { db = testDb() }
    @After fun tearDown() { db.close() }

    @Test
    fun reachedThresholds() {
        assertEquals(listOf(80), reachedThresholds(20000, 16500))
        assertEquals(listOf(80, 100), reachedThresholds(20000, 21000))
        assertEquals(emptyList<Int>(), reachedThresholds(20000, 15000))
        assertEquals(emptyList<Int>(), reachedThresholds(0, 15000))
    }

    @Test
    fun progressIsClamped() {
        assertEquals(0f, limitProgress(20000, -500))
        assertEquals(1f, limitProgress(20000, 30000))
        assertEquals(0.5f, limitProgress(20000, 10000))
    }

    @Test
    fun eachThresholdIsAlertedOncePerCycle() = runTest {
        val cycle = CycleRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 26))
        db.limits().upsert(CategoryLimitEntity(categoryId = 2, limitCents = 20000))
        db.movements().insertIgnore(movement(amountCents = 16400, kind = Kind.EXPENSE, categoryId = 2, at = Instant.parse("2026-12-01T10:00:00Z")))
        val sent = mutableListOf<Pair<Long, Int>>()
        val alerts = LimitAlerts(db) { catId, threshold, _, _ -> sent += catId to threshold }
        alerts.evaluate(cycle)
        alerts.evaluate(cycle)
        assertEquals(listOf(2L to 80), sent)
        db.movements().insertIgnore(movement(amountCents = 4000, kind = Kind.EXPENSE, categoryId = 2, at = Instant.parse("2026-12-02T10:00:00Z")))
        alerts.evaluate(cycle)
        assertEquals(listOf(2L to 80, 2L to 100), sent)
    }
}
