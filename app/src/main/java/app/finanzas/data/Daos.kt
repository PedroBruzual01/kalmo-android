package app.finanzas.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import app.finanzas.domain.Direction
import java.time.Instant
import java.time.LocalDate

@Dao
interface MovementDao {
    /** Devuelve -1 si ya existía un movimiento con la misma notificationKey. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(m: MovementEntity): Long

    @Update suspend fun update(m: MovementEntity)
    @Delete suspend fun delete(m: MovementEntity)

    @Query("SELECT * FROM movements WHERE notificationKey = :key")
    suspend fun byKey(key: String): MovementEntity?

    @Query("SELECT * FROM movements WHERE id = :id")
    suspend fun get(id: Long): MovementEntity?

    @Query("SELECT * FROM movements WHERE occurredAt >= :start AND occurredAt < :end AND status != 'DISCARDED' ORDER BY occurredAt DESC")
    fun observeRange(start: Instant, end: Instant): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE occurredAt >= :start AND occurredAt < :end AND status != 'DISCARDED' ORDER BY occurredAt DESC")
    suspend fun range(start: Instant, end: Instant): List<MovementEntity>

    @Query("SELECT COUNT(*) FROM movements WHERE status = 'PENDING'")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM movements WHERE status = 'PENDING' ORDER BY occurredAt DESC")
    fun observePending(): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE status != 'DISCARDED' AND (merchant LIKE '%' || :q || '%' OR note LIKE '%' || :q || '%') ORDER BY occurredAt DESC")
    fun search(q: String): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE status != 'DISCARDED' ORDER BY occurredAt DESC")
    fun observeAll(): Flow<List<MovementEntity>>

    /** Eliminados y «no es gasto»: se conservan y se pueden recuperar. */
    @Query("SELECT * FROM movements WHERE status = 'DISCARDED' ORDER BY occurredAt DESC")
    fun observeDiscarded(): Flow<List<MovementEntity>>

    /** Candidatos para fusionar duplicados y emparejar traspasos. */
    @Query("SELECT * FROM movements WHERE occurredAt >= :from AND status != 'DISCARDED' AND source != 'MANUAL' ORDER BY occurredAt DESC")
    suspend fun recentCapturedSince(from: Instant): List<MovementEntity>

    /** Gastos a los que se puede enlazar una devolución: los de antes de ella, los más recientes primero. */
    @Query("SELECT * FROM movements WHERE kind = 'EXPENSE' AND status != 'DISCARDED' AND occurredAt <= :until ORDER BY occurredAt DESC LIMIT 30")
    suspend fun expensesBefore(until: Instant): List<MovementEntity>

    /** Un lado de un traspaso que la app ya capturó suelto (gasto o ingreso por revisar, o traspaso sin pareja). */
    @Query("SELECT * FROM movements WHERE account = :account AND direction = :direction AND amountCents = :cents AND transferPairId IS NULL AND (status = 'PENDING' OR (kind = 'TRANSFER' AND status = 'CONFIRMED')) AND id != :except AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt DESC LIMIT 1")
    suspend fun looseTransferSide(account: String, direction: Direction, cents: Long, from: Instant, to: Instant, except: Long): MovementEntity?

    /** Lado de un traspaso puesto por el usuario o la app, del que todavía no ha llegado el aviso del banco. */
    @Query("SELECT * FROM movements WHERE account = :account AND direction = :direction AND amountCents = :cents AND kind = 'TRANSFER' AND source = 'MANUAL' AND notificationKey IS NULL AND status != 'DISCARDED' AND occurredAt BETWEEN :from AND :to ORDER BY occurredAt DESC LIMIT 1")
    suspend fun transferAwaitingNotice(account: String, direction: Direction, cents: Long, from: Instant, to: Instant): MovementEntity?

    /** Cobros de fijos, aplazados y pagos periódicos, también los descartados (= «este mes no»). */
    @Query("SELECT * FROM movements WHERE kind = 'EXPENSE' AND (fixedId IS NOT NULL OR installmentId IS NOT NULL OR periodicId IS NOT NULL)")
    fun observeLinkedCharges(): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE kind = 'EXPENSE' AND (fixedId IS NOT NULL OR installmentId IS NOT NULL OR periodicId IS NOT NULL)")
    suspend fun linkedCharges(): List<MovementEntity>

    @Query("SELECT * FROM movements") suspend fun all(): List<MovementEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ms: List<MovementEntity>)
    @Query("DELETE FROM movements") suspend fun clear()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY sortOrder")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories") suspend fun all(): List<CategoryEntity>
    @Query("SELECT * FROM categories WHERE id = :id") suspend fun get(id: Long): CategoryEntity?
    @Query("SELECT * FROM categories WHERE name = :name AND archived = 0 LIMIT 1") suspend fun findByName(name: String): CategoryEntity?
    @Upsert suspend fun upsert(c: CategoryEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(cs: List<CategoryEntity>)
    @Query("DELETE FROM categories") suspend fun clear()
}

@Dao
interface MerchantRuleDao {
    @Upsert suspend fun upsert(r: MerchantRuleEntity)
    @Query("SELECT * FROM merchant_rules WHERE merchantKey = :key") suspend fun find(key: String): MerchantRuleEntity?
    @Query("SELECT * FROM merchant_rules") suspend fun all(): List<MerchantRuleEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(rs: List<MerchantRuleEntity>)
    @Query("DELETE FROM merchant_rules") suspend fun clear()
}

@Dao
interface FixedExpenseDao {
    @Query("SELECT * FROM fixed_expenses ORDER BY dayOfMonth") fun observeAll(): Flow<List<FixedExpenseEntity>>
    @Query("SELECT * FROM fixed_expenses") suspend fun all(): List<FixedExpenseEntity>
    @Upsert suspend fun upsert(f: FixedExpenseEntity): Long
    @Delete suspend fun delete(f: FixedExpenseEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(fs: List<FixedExpenseEntity>)
    @Query("DELETE FROM fixed_expenses") suspend fun clear()
}

@Dao
interface InstallmentDao {
    @Query("SELECT * FROM installments ORDER BY firstDate") fun observeAll(): Flow<List<InstallmentEntity>>
    @Query("SELECT * FROM installments") suspend fun all(): List<InstallmentEntity>
    @Upsert suspend fun upsert(i: InstallmentEntity): Long
    @Delete suspend fun delete(i: InstallmentEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(is_: List<InstallmentEntity>)
    @Query("DELETE FROM installments") suspend fun clear()
}

@Dao
interface PeriodicDao {
    @Query("SELECT * FROM periodics ORDER BY name") fun observeAll(): Flow<List<PeriodicEntity>>
    @Query("SELECT * FROM periodics") suspend fun all(): List<PeriodicEntity>
    @Upsert suspend fun upsert(p: PeriodicEntity): Long
    @Delete suspend fun delete(p: PeriodicEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ps: List<PeriodicEntity>)
    @Query("DELETE FROM periodics") suspend fun clear()
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts") fun observeAll(): Flow<List<DebtEntity>>
    @Query("SELECT * FROM debts") suspend fun all(): List<DebtEntity>
    @Query("SELECT * FROM debts WHERE expenseId = :expenseId ORDER BY id") suspend fun ofExpense(expenseId: Long): List<DebtEntity>
    @Upsert suspend fun upsert(d: DebtEntity): Long
    @Delete suspend fun delete(d: DebtEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ds: List<DebtEntity>)
    @Query("DELETE FROM debts") suspend fun clear()
}

@Dao
interface PiggyBankDao {
    @Query("SELECT * FROM piggy_banks") fun observeAll(): Flow<List<PiggyBankEntity>>
    @Query("SELECT * FROM piggy_banks") suspend fun all(): List<PiggyBankEntity>
    @Upsert suspend fun upsert(p: PiggyBankEntity): Long
    @Delete suspend fun delete(p: PiggyBankEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ps: List<PiggyBankEntity>)
    @Query("DELETE FROM piggy_banks") suspend fun clear()
}

@Dao
interface CategoryLimitDao {
    @Query("SELECT * FROM category_limits") fun observeAll(): Flow<List<CategoryLimitEntity>>
    @Query("SELECT * FROM category_limits") suspend fun all(): List<CategoryLimitEntity>
    @Upsert suspend fun upsert(l: CategoryLimitEntity)
    @Delete suspend fun delete(l: CategoryLimitEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ls: List<CategoryLimitEntity>)
    @Query("DELETE FROM category_limits") suspend fun clear()
}

@Dao
interface SalaryDao {
    @Query("SELECT * FROM salaries ORDER BY date") fun observeAll(): Flow<List<SalaryEntity>>
    @Query("SELECT * FROM salaries ORDER BY date") suspend fun all(): List<SalaryEntity>
    @Upsert suspend fun upsert(s: SalaryEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(ss: List<SalaryEntity>)
    @Query("DELETE FROM salaries WHERE date = :date") suspend fun delete(date: LocalDate)
    @Query("DELETE FROM salaries") suspend fun clear()
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder, name") suspend fun all(): List<AccountEntity>
    @Query("SELECT * FROM accounts ORDER BY sortOrder, name") fun observeAll(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM accounts WHERE pkg = :pkg LIMIT 1") suspend fun byPkg(pkg: String): AccountEntity?
    @Upsert suspend fun upsert(a: AccountEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(a: List<AccountEntity>)
    @Delete suspend fun delete(a: AccountEntity)
    @Query("DELETE FROM accounts") suspend fun clear()
    @Query("SELECT COUNT(*) FROM movements WHERE account = :key") suspend fun usage(key: String): Int
    /** Solo una cuenta recibe la nómina. */
    @Query("UPDATE accounts SET salary = (`key` = :key)") suspend fun setSalary(key: String)
    /** El saldo que dice un aviso solo cuenta si es más reciente que el que ya hay. */
    @Query("UPDATE accounts SET balanceCents = :cents, balanceAt = :at WHERE `key` = :key AND (balanceAt IS NULL OR balanceAt < :at)")
    suspend fun updateBalanceIfNewer(key: String, cents: Long, at: Instant)

    @Query("UPDATE accounts SET balanceCents = balanceCents + :cents WHERE `key` = :key")
    suspend fun addToBalance(key: String, cents: Long)
}

@Dao
interface RawNotificationDao {
    @Insert suspend fun insert(n: RawNotificationEntity): Long
    @Query("UPDATE raw_notifications SET parsed = 1 WHERE id = :id") suspend fun markParsed(id: Long)
    @Query("SELECT * FROM raw_notifications ORDER BY postedAt DESC LIMIT 300") fun observeRecent(): Flow<List<RawNotificationEntity>>
    @Query("SELECT COUNT(*) FROM raw_notifications") suspend fun count(): Int
    @Query("SELECT COUNT(*) FROM raw_notifications WHERE parsed = 1 AND noticeId = :noticeId") suspend fun parsedCount(noticeId: String): Int

    /** Avisos de esa app guardados antes que `beforeId`, entre dos momentos. */
    @Query("SELECT * FROM raw_notifications WHERE pkg = :pkg AND id < :beforeId AND postedAt BETWEEN :from AND :to")
    suspend fun earlier(pkg: String, from: Instant, to: Instant, beforeId: Long): List<RawNotificationEntity>
}

@Dao
interface LimitAlertDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(a: LimitAlertEntity): Long
    @Query("SELECT * FROM limit_alerts WHERE cycleStart = :cycleStart") suspend fun forCycle(cycleStart: LocalDate): List<LimitAlertEntity>
}
