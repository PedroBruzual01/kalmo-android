package app.finanzas.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

fun movement(
    amountCents: Long = 250,
    at: Instant = Instant.parse("2026-12-04T10:00:00Z"),
    key: String? = null,
    kind: Kind = Kind.EXPENSE,
    status: Status = Status.CONFIRMED,
    merchant: String? = "Starbucks",
    categoryId: Long? = null,
) = MovementEntity(
    amountCents = amountCents, kind = kind, status = status, categoryId = categoryId,
    merchant = merchant, note = null, method = Method.CARD, account = null,
    source = Source.MANUAL, occurredAt = at, notificationKey = key, transferPairId = null,
)

fun testDb(): AppDatabase = Room.inMemoryDatabaseBuilder(
    ApplicationProvider.getApplicationContext(), AppDatabase::class.java,
).allowMainThreadQueries().build()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() { db = testDb() }
    @After fun tearDown() { db.close() }

    @Test
    fun sameNotificationKeyIsInsertedOnce() = runTest {
        assertEquals(true, db.movements().insertIgnore(movement(key = "k1")) > 0)
        assertEquals(-1L, db.movements().insertIgnore(movement(key = "k1")))
    }

    @Test
    fun observeRangeFiltersByDate() = runTest {
        db.movements().insertIgnore(movement(at = Instant.parse("2026-11-20T10:00:00Z")))
        db.movements().insertIgnore(movement(at = Instant.parse("2026-12-01T10:00:00Z")))
        val inRange = db.movements().observeRange(
            Instant.parse("2026-11-28T00:00:00Z"), Instant.parse("2026-12-27T00:00:00Z"),
        ).first()
        assertEquals(1, inRange.size)
    }

    @Test
    fun seedCreatesFourteenCategoriesInOrder() = runTest {
        Seed.populate(db)
        val cats = db.categories().observeAll().first()
        assertEquals(
            listOf("Supermercado", "Comer fuera", "Transporte", "Combustible", "Hogar", "Ocio", "Compras",
                "Salud y deporte", "Suscripciones", "Regalos", "Ropa", "Mascotas", "Viajes", "Otros"),
            cats.map { it.name },
        )
    }
}
