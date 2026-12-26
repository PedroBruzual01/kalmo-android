package app.finanzas.data

import app.finanzas.backup.BackupManager
import app.finanzas.budget.DueCharge
import app.finanzas.budget.accountBalances
import app.finanzas.budget.aggregate
import app.finanzas.budget.currentCycle
import app.finanzas.budget.dueCharges
import app.finanzas.budget.matchPrepaid
import app.finanzas.budget.openDebts
import app.finanzas.budget.spentByCategory
import app.finanzas.capture.CapturePipeline
import app.finanzas.capture.Notifier
import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import app.finanzas.ui.home.HomeInputs
import app.finanzas.ui.home.buildHomeState
import app.finanzas.ui.movements.yourShare
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Un viaje a plazos: cobran 200 € al mes el día 10, es entre 3 y Ana paga por ella y por otro. Mi parte son 66,67 €. */
@RunWith(RobolectricTestRunner::class)
class SharedChargesTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MovementRepository
    private val t0 = Instant.parse("2026-12-01T10:00:00Z")
    private val today = LocalDate.of(2026, 12, 12)
    private val now = Instant.parse("2026-12-12T18:00:00Z")
    private val trip = InstallmentEntity(1, "Viaje", 60000, 20000, 3, LocalDate.of(2026, 12, 10), people = 3, payer = "Ana")

    @Before fun setUp() = runTest {
        db = testDb(); Seed.populate(db); repo = MovementRepository(db)
        db.accounts().updateBalanceIfNewer(Account.SABADELL, 100000, t0)
        db.installments().upsert(trip)
    }
    @After fun tearDown() { db.close() }

    private suspend fun all() = db.movements().all()
    private suspend fun due(): DueCharge? =
        dueCharges(db.fixedExpenses().all(), db.installments().all(), db.periodics().all(), db.movements().linkedCharges(), today, ZoneOffset.UTC).firstOrNull()
    private suspend fun balance() = accountBalances(db.accounts().all(), all()).first { it.key == Account.SABADELL }.cents
    private suspend fun owed() = openDebts(db.debts().all(), all()).associate { it.debt.person to it.leftCents }
    private suspend fun refunds() = aggregate(all(), 0, 0, 0, today, currentCycle(today, emptyList())).refundsCents
    private suspend fun charge() = all().single { it.kind == Kind.EXPENSE }
    private suspend fun offered(sender: String?, cents: Long, at: LocalDate = LocalDate.of(2026, 12, 8)) =
        matchPrepaid(db.fixedExpenses().all(), db.installments().all(), db.periodics().all(), all(), at, sender, cents, ZoneOffset.UTC)

    private suspend fun bizum(cents: Long, at: Instant) = db.movements().insertIgnore(
        movement(cents, at, "b$at", Kind.INCOME, Status.PENDING, "Ana B.").copy(account = Account.SABADELL, direction = Direction.IN, source = Source.BANK),
    )

    private suspend fun bankCharges(cents: Long) = CapturePipeline(db, object : Notifier {
        override suspend fun paymentCaptured(m: MovementEntity) {}
        override suspend fun incomeCaptured(m: MovementEntity) {}
        override fun cancel(movementId: Long) {}
    }, { _, _, _, p, k -> ParsedEvent(Source.BANK, Account.SABADELL, Direction.OUT, cents, "VIAJES SA", Method.TRANSFER, false, p, k) })
        .onNotification("x", "t", "t", Instant.parse("2026-12-11T09:00:00Z"), "n|1")

    @Test
    fun onlyMyShareIsSetAsideInEveryKindOfRepeatingPayment() = runTest {
        fun home(fixed: List<FixedExpenseEntity> = emptyList(), plans: List<InstallmentEntity> = emptyList(), every: List<PeriodicEntity> = emptyList()) =
            buildHomeState(HomeInputs(emptyList(), emptyList(), fixed, emptyList(), emptyList(), emptyList(), 0, 0, today, installments = plans, periodics = every)).committedCents
        assertEquals(6667L, home(plans = listOf(trip)))
        assertEquals(500L, home(fixed = listOf(FixedExpenseEntity(1, "Tele", 1000, 5, "tele", null, people = 2, payer = "Luis"))))
        assertEquals(1000L, home(every = listOf(PeriodicEntity(1, "Cochera", 6000, 3, today, people = 2))))
    }

    @Test
    fun theWholeChargeLeavesTheAccountAndTheRestIsOwed() = runTest {
        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        assertEquals(80000L, balance())
        assertEquals(mapOf("Ana" to 13333L), owed())
        // Paga redondeando: deuda saldada, y lo suyo no me suma dinero para gastar (solo se apartó mi parte).
        repo.payDebt(openDebts(db.debts().all(), all()).single(), 13340, Account.SABADELL, now)
        assertEquals(emptyMap<String, Long>(), owed())
        assertEquals(93340L, balance())
        assertEquals(6660L, yourShare(charge(), all()))
        assertEquals(0L, refunds())
        assertEquals(emptyMap<Long?, Long>(), spentByCategory(all()))
    }

    @Test
    fun moneySentBeforeTheChargeWaitsForItAndIsNotIncome() = runTest {
        val id = bizum(13340, Instant.parse("2026-12-08T10:00:00Z"))
        val c = offered("Ana B.", 13340)!!
        assertEquals("Viaje", c.name)
        repo.prepay(id, c)
        assertNull(offered("Ana B.", 13340)) // ya está pagado por adelantado
        assertEquals(113340L, balance())
        assertEquals(0L, refunds())
        assertEquals("Viaje", due()!!.name) // el adelanto no responde a si se ha cobrado

        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        assertEquals(emptyMap<String, Long>(), owed())
        assertEquals(93340L, balance())
        assertEquals(6660L, yourShare(charge(), all()))
        assertNull(due())
    }

    @Test
    fun theBankNoticeAlsoSharesTheChargeAndOnlyOnce() = runTest {
        repo.prepay(bizum(13333, Instant.parse("2026-12-08T10:00:00Z")), offered("Ana", 13333)!!)
        bankCharges(20000)
        assertEquals(1, db.debts().all().size)
        assertEquals(emptyMap<String, Long>(), owed())
        assertEquals(93333L, balance())
    }

    @Test
    fun confirmingByHandAndThenTheNoticeAdjustsWhatIsOwed() = runTest {
        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        bankCharges(20300)
        assertEquals(mapOf("Ana" to 13533L), owed())
        assertEquals(79700L, balance())
    }

    @Test
    fun anAdvanceIsOnlyOfferedWhenAmountAndDateFit() = runTest {
        assertNull(offered("Ana", 2000))
        assertNull(offered("Ana", 13333, LocalDate.of(2026, 11, 20)))
        assertEquals("Viaje", offered("Banco", 13333)?.name)
        db.installments().upsert(trip.copy(id = 2, name = "Hotel", payer = "Luis"))
        assertNull(offered("Banco", 13333)) // encajan dos: no se adivina
        assertEquals("Hotel", offered("LUIS M.", 13333)?.name)
        db.installments().upsert(trip.copy(people = 1)); db.installments().upsert(trip.copy(id = 2, people = 1))
        assertNull(offered("Ana", 13333))
        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        assertEquals(emptyMap<String, Long>(), owed())
    }

    @Test
    fun aFriendPayingPartOfAnUnsharedFixedStillCounts() = runTest {
        db.installments().clear()
        db.fixedExpenses().upsert(FixedExpenseEntity(7, "Tele", 1000, 11, "tele", null))
        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        val id = charge().id
        repo.saveDebts(id, listOf(DebtEntity(person = "Luis", amountCents = 400, expenseId = id)))
        repo.payDebt(openDebts(db.debts().all(), all()).single(), 400, Account.SABADELL, now)
        assertEquals(400L, refunds()) // se apartó entero, así que lo suyo sí me devuelve dinero
    }

    @Test
    fun changingAnAdvanceToIncomeForgetsThePayment() = runTest {
        val id = bizum(13333, Instant.parse("2026-12-08T10:00:00Z"))
        repo.prepay(id, offered("Ana", 13333)!!)
        repo.saveEdit(db.movements().get(id)!!.copy(kind = Kind.INCOME))
        repo.confirmCharge(due()!!, Account.SABADELL, now, ZoneOffset.UTC)
        assertEquals(mapOf("Ana" to 13333L), owed())
    }

    @Test
    fun theBackupKeepsWhoPays() = runTest {
        db.fixedExpenses().upsert(FixedExpenseEntity(1, "Tele", 1000, 5, "tele", null, people = 2, payer = "Luis"))
        db.periodics().upsert(PeriodicEntity(1, "Cochera", 6000, 3, today, people = 4))
        val before = Triple(db.fixedExpenses().all(), db.installments().all(), db.periodics().all())
        val json = BackupManager(db).exportJson()
        db.fixedExpenses().clear(); db.installments().clear(); db.periodics().clear()
        BackupManager(db).importJson(json)
        assertEquals(before, Triple(db.fixedExpenses().all(), db.installments().all(), db.periodics().all()))
    }
}
