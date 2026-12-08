package app.finanzas.capture

import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.MovementRepository
import app.finanzas.data.Seed
import app.finanzas.data.testDb
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant

/** Intérprete falso: "DIR;SOURCE;ACCOUNT;cents;merchant;transfer(0/1)". Cualquier otra cosa → null. */
private fun fakeParse(pkg: String, title: String, text: String, at: Instant, key: String): ParsedEvent? {
    val p = text.split(";")
    if (p.size != 6) return null
    return ParsedEvent(
        source = Source.valueOf(p[1]),
        account = p[2].takeIf { it.isNotEmpty() },
        direction = Direction.valueOf(p[0]),
        amountCents = p[3].toLong(),
        merchant = p[4].takeIf { it.isNotEmpty() },
        method = Method.CARD,
        looksLikeTransfer = p[5] == "1",
        postedAt = at,
        notificationKey = key,
    )
}

private class RecordingNotifier : Notifier {
    val payments = mutableListOf<MovementEntity>()
    val incomes = mutableListOf<MovementEntity>()
    val cancelled = mutableListOf<Long>()
    override suspend fun paymentCaptured(m: MovementEntity) { payments += m }
    override suspend fun incomeCaptured(m: MovementEntity) { incomes += m }
    override fun cancel(movementId: Long) { cancelled += movementId }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CapturePipelineTest {
    private lateinit var db: AppDatabase
    private lateinit var notifier: RecordingNotifier
    private lateinit var pipeline: CapturePipeline
    private val t0 = Instant.parse("2026-12-04T09:40:00Z")

    @Before fun setUp() = runTest {
        db = testDb()
        Seed.populate(db)
        notifier = RecordingNotifier()
        pipeline = CapturePipeline(db, notifier, ::fakeParse)
    }

    @After fun tearDown() { db.close() }

    private suspend fun all() = db.movements().all()

    @Test
    fun validNotificationCreatesPendingExpenseAndNotifies() = runTest {
        pipeline.onNotification("pkg", "t", "OUT;WALLET;;250;Starbucks;0", t0, "k1")
        val m = all().single()
        assertEquals(Status.PENDING, m.status)
        assertEquals(Kind.EXPENSE, m.kind)
        assertEquals(250L, m.amountCents)
        assertEquals("Comer fuera", db.categories().get(m.categoryId!!)!!.name)
        assertEquals(1, notifier.payments.size)
    }

    @Test
    fun sameKeyTwiceCountsOnce() = runTest {
        pipeline.onNotification("pkg", "t", "OUT;WALLET;;250;Starbucks;0", t0, "k1")
        pipeline.onNotification("pkg", "t", "OUT;WALLET;;250;Starbucks;0", t0, "k1")
        assertEquals(1, all().size)
        assertEquals(1, notifier.payments.size)
    }

    @Test
    fun walletAndBankForSamePaymentBecomeOneWithWalletMerchant() = runTest {
        pipeline.onNotification("bank", "t", "OUT;REVOLUT;REVOLUT;250;;0", t0, "r1")
        pipeline.onNotification("wallet", "t", "OUT;WALLET;;250;Starbucks;0", t0 + Duration.ofMinutes(1), "w1")
        val m = all().single()
        assertEquals("Starbucks", m.merchant)
        assertEquals(Account.REVOLUT, m.account)
        assertEquals(1, notifier.payments.size)
    }

    @Test
    fun unknownTextIsStoredRawOnly() = runTest {
        pipeline.onNotification("pkg", "Revolut", "Novedades en tu app", t0, "k1")
        assertEquals(0, all().size)
        assertEquals(1, db.rawNotifications().count())
        assertTrue(notifier.payments.isEmpty())
    }

    @Test
    fun confirmedCategoryIsLearnedForSameMerchant() = runTest {
        val repo = MovementRepository(db)
        pipeline.onNotification("pkg", "t", "OUT;WALLET;;250;Starbucks;0", t0, "k1")
        val ocio = db.categories().findByName("Ocio")!!
        repo.confirm(all().single().id, ocio.id)
        pipeline.onNotification("pkg", "t", "OUT;WALLET;;300;STARBUCKS 0123;0", t0 + Duration.ofHours(3), "k2")
        val second = all().first { it.notificationKey == "k2" }
        assertEquals(ocio.id, second.categoryId)
    }

    @Test
    fun transferOutThenInIsPairedAndNotAnExpense() = runTest {
        pipeline.onNotification("rev", "t", "OUT;REVOLUT;REVOLUT;30000;Sabadell;1", t0, "o1")
        pipeline.onNotification("sab", "t", "IN;SABADELL;SABADELL;30000;;1", t0 + Duration.ofHours(1), "i1")
        val ms = all()
        assertEquals(2, ms.size)
        assertTrue(ms.all { it.kind == Kind.TRANSFER })
        assertEquals(ms[0].id, ms[1].transferPairId)
        assertEquals(ms[1].id, ms[0].transferPairId)
        assertTrue(notifier.payments.isEmpty())
        assertTrue(notifier.incomes.isEmpty())
    }

    @Test
    fun unflaggedOutLaterMatchedByIncomeBecomesTransferAndItsNoticeIsCancelled() = runTest {
        pipeline.onNotification("rev", "t", "OUT;REVOLUT;REVOLUT;30000;;0", t0, "o1")
        pipeline.onNotification("sab", "t", "IN;SABADELL;SABADELL;30000;;0", t0 + Duration.ofMinutes(30), "i1")
        assertTrue(all().all { it.kind == Kind.TRANSFER })
        assertEquals(listOf(all().first { it.notificationKey == "o1" }.id), notifier.cancelled)
    }

    @Test
    fun plainIncomeIsPendingAndNotified() = runTest {
        pipeline.onNotification("rev", "t", "IN;REVOLUT;REVOLUT;1500;Ana;0", t0, "i1")
        val m = all().single()
        assertEquals(Kind.INCOME, m.kind)
        assertEquals(Status.PENDING, m.status)
        assertEquals(1, notifier.incomes.size)
    }
}

@RunWith(RobolectricTestRunner::class)
class CapturePipelineFixedTest {
    @Test
    fun knownFixedChargeIsLinkedConfirmedAndNotNotified() = runTest {
        val db = testDb()
        Seed.populate(db)
        val gymId = db.fixedExpenses().upsert(app.finanzas.data.FixedExpenseEntity(name = "Gimnasio", amountCents = 3990, dayOfMonth = 5, matchKeyword = "gimnasio", categoryId = null))
        val notifier = RecordingNotifier()
        CapturePipeline(db, notifier, ::fakeParse).onNotification("sab", "t", "OUT;SABADELL;SABADELL;3990;GIMNASIO XYZ;0", Instant.parse("2026-12-05T08:00:00Z"), "g1")
        val m = db.movements().all().single()
        assertEquals(gymId, m.fixedId)
        assertEquals(Status.CONFIRMED, m.status)
        assertTrue(notifier.payments.isEmpty())
        db.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class CapturePipelineInstallmentTest {
    @Test
    fun installmentChargeIsLinkedAndNotCountedAsSpending() = runTest {
        val db = testDb()
        Seed.populate(db)
        val id = db.installments().upsert(
            app.finanzas.data.InstallmentEntity(name = "Móvil", totalCents = 59900, installmentCents = 5240, count = 12, firstDate = java.time.LocalDate.of(2026, 10, 5)),
        )
        val notifier = RecordingNotifier()
        CapturePipeline(db, notifier, ::fakeParse).onNotification("sab", "t", "OUT;SABADELL;SABADELL;5240;CUOTA MOVIL FINANCIADO;0", Instant.parse("2026-12-05T08:00:00Z"), "c1")
        val m = db.movements().all().single()
        assertEquals(id, m.installmentId)
        assertEquals(Status.CONFIRMED, m.status)
        assertTrue(notifier.payments.isEmpty())
        val cycle = app.finanzas.budget.CycleRange(java.time.LocalDate.of(2026, 11, 28), java.time.LocalDate.of(2026, 12, 27))
        assertEquals(0L, app.finanzas.budget.aggregate(listOf(m), 0, 0, 0, java.time.LocalDate.of(2026, 12, 8), cycle).expensesCents)
        db.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class CapturePipelinePeriodicTest {
    @Test
    fun periodicChargeIsLinkedAndNotCountedAsSpending() = runTest {
        val db = testDb()
        Seed.populate(db)
        val id = db.periodics().upsert(
            app.finanzas.data.PeriodicEntity(name = "Cochera", amountCents = 15000, everyMonths = 3, chargeDate = java.time.LocalDate.of(2027, 1, 15)),
        )
        val notifier = RecordingNotifier()
        CapturePipeline(db, notifier, ::fakeParse).onNotification("sab", "t", "OUT;SABADELL;SABADELL;15000;RECIBO COCHERA SL;0", Instant.parse("2027-01-15T08:00:00Z"), "p1")
        val m = db.movements().all().single()
        assertEquals(id, m.periodicId)
        assertEquals(Status.CONFIRMED, m.status)
        assertTrue(notifier.payments.isEmpty())
        val cycle = app.finanzas.budget.CycleRange(java.time.LocalDate.of(2026, 12, 28), java.time.LocalDate.of(2027, 1, 27))
        assertEquals(0L, app.finanzas.budget.aggregate(listOf(m), 0, 0, 0, java.time.LocalDate.of(2027, 1, 15), cycle).expensesCents)
        db.close()
    }
}
