package app.finanzas.capture

import app.finanzas.data.MovementEntity
import app.finanzas.data.Seed
import app.finanzas.data.testDb
import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private class CountingNotifier : Notifier {
    var payments = 0
    override suspend fun paymentCaptured(m: MovementEntity) { synchronized(this) { payments++ } }
    override suspend fun incomeCaptured(m: MovementEntity) {}
    override fun cancel(movementId: Long) {}
}

/** "SOURCE;cents;merchant" → pago saliente. */
private fun simple(text: String, at: Instant, key: String): ParsedEvent {
    val (src, cents, merchant) = text.split(";")
    return ParsedEvent(Source.valueOf(src), null, Direction.OUT, cents.toLong(), merchant.ifEmpty { null }, Method.CARD, false, at, key)
}

@RunWith(RobolectricTestRunner::class)
class CaptureRobustnessTest {
    private val t0 = Instant.parse("2026-12-04T09:40:00Z")

    @Test
    fun walletAndBankProcessedAtTheSameTimeCountOnce() = runTest {
        val db = testDb(); Seed.populate(db)
        val notifier = CountingNotifier()
        // Hace que los dos avisos lleguen a la vez al intérprete antes de que ninguno se guarde.
        val bothInside = CountDownLatch(2)
        val pipeline = CapturePipeline(db, notifier, { _, _, text, at, key ->
            bothInside.countDown(); bothInside.await(500, TimeUnit.MILLISECONDS); simple(text, at, key)
        })
        coroutineScope {
            launch(Dispatchers.IO) { pipeline.onNotification("w", "t", "WALLET;250;Starbucks", t0, "w1") }
            launch(Dispatchers.IO) { pipeline.onNotification("r", "t", "REVOLUT;250;", t0.plusSeconds(1), "r1") }
        }
        assertEquals(1, db.movements().all().size)
        assertEquals(1, notifier.payments)
        db.close()
    }

    @Test
    fun updatedNoticeWithSameKeyIsTheSamePayment() = runTest {
        val db = testDb(); Seed.populate(db)
        val notifier = CountingNotifier()
        val pipeline = CapturePipeline(db, notifier, { _, _, text, at, key -> simple(text, at, key) })
        pipeline.onNotification("r", "t", "REVOLUT;250;", t0, "rev-key|111")
        pipeline.onNotification("r", "t", "REVOLUT;250;Starbucks", t0.plusSeconds(20), "rev-key|222")
        val all = db.movements().all()
        assertEquals(1, all.size)
        assertEquals("Starbucks", all.single().merchant)
        assertEquals(1, notifier.payments)
        // Un pago distinto que reutiliza la misma clave de Android sí cuenta.
        pipeline.onNotification("r", "t", "REVOLUT;400;Zara", t0.plusSeconds(60), "rev-key|333")
        assertEquals(2, db.movements().all().size)
        db.close()
    }

    @Test
    fun parserThatThrowsKeepsRawAndDoesNotCrash() = runTest {
        val db = testDb()
        val pipeline = CapturePipeline(db, CountingNotifier(), { _, _, _, _, _ -> throw NumberFormatException("texto raro") })
        pipeline.onNotification("r", "t", "Pagado ??? €", t0, "k")
        assertEquals(0, db.movements().all().size)
        assertEquals(1, db.rawNotifications().count())
        db.close()
    }
}
