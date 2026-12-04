package app.finanzas.data

import app.finanzas.domain.Account
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.entry.EntryDraft
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class MovementRepositoryTest {
    private lateinit var db: AppDatabase
    @Before fun setUp() = runTest { db = testDb(); Seed.populate(db) }
    @After fun tearDown() { db.close() }

    @Test
    fun manualDraftsAreSavedConfirmedWithTheirCategory() = runTest {
        val at = Instant.parse("2026-12-04T21:00:00Z")
        MovementRepository(db).addManual(
            listOf(
                EntryDraft("Cena con Ana", 1500, Method.BIZUM, "Comer fuera"),
                EntryDraft("Pan", 120, Method.CASH, "Supermercado"),
            ),
            Kind.EXPENSE, at,
        )
        val ms = db.movements().all().sortedBy { it.amountCents }
        assertEquals(listOf(120L, 1500L), ms.map { it.amountCents })
        assertEquals(listOf("Supermercado", "Comer fuera"), ms.map { db.categories().get(it.categoryId!!)!!.name })
        assertEquals(listOf(Account.CASH, null), ms.map { it.account })
        assert(ms.all { it.status == Status.CONFIRMED && it.source == Source.MANUAL && it.kind == Kind.EXPENSE })
    }
}
