package app.finanzas.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import java.time.Instant
import java.time.LocalDate

/**
 * Un movimiento de dinero. El importe siempre es positivo; `kind` dice si suma o resta.
 * `notificationKey` es único: así una notificación repetida por Android nunca crea dos gastos.
 */
@Entity(tableName = "movements", indices = [Index(value = ["notificationKey"], unique = true), Index("occurredAt")])
data class MovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountCents: Long,
    val kind: Kind,
    val status: Status,
    val categoryId: Long?,
    val merchant: String?,
    val note: String?,
    val method: Method,
    val account: String?,
    val source: Source,
    val occurredAt: Instant,
    val notificationKey: String?,
    val transferPairId: Long?,
    /** Necesario para los traspasos: el tipo (TRANSFER) no dice si el dinero salió o entró. */
    val direction: Direction = if (kind == Kind.INCOME || kind == Kind.REFUND) Direction.IN else Direction.OUT,
    /** Solo para INCOME: nómina, extra al ahorro o extra usado este mes. */
    val incomeType: IncomeType? = null,
    /** Cargo reconocido de un gasto fijo: ya está descontado en "te quedan", no cuenta como gasto variable. */
    val fixedId: Long? = null,
    /** Leído por el lector genérico: se marca en el repaso para revisarlo con más cuidado. */
    @ColumnInfo(defaultValue = "0") val approximate: Boolean = false,
    /** Solo para REFUND: el gasto que devuelve (p. ej. un Bizum de quien pagó su parte de la compra). */
    val refundOfId: Long? = null,
    /** Cargo reconocido de un pago aplazado: ya está apartado en «te quedan», no cuenta como gasto variable. */
    val installmentId: Long? = null,
    /** Cargo reconocido de un pago cada X meses: ya se fue apartando mes a mes. */
    val periodicId: Long? = null,
    /**
     * Compra repartida en varias categorías: cuánto va a cada una de las OTRAS categorías (id → céntimos). Lo que queda es de `categoryId`,
     * así cuadra aunque el banco corrija el importe. Vacío = todo en `categoryId`.
     */
    @ColumnInfo(defaultValue = "") val split: Map<Long, Long> = emptyMap(),
    /** Solo para REFUND: la deuda que paga (ver DebtEntity). */
    val debtId: Long? = null,
    /** Solo para INCOME: de qué es. Se lee con `shownIncome`, porque la nómina manda en `incomeType`. */
    val incomeCategory: IncomeCategory? = null,
) {
    val shownIncome: IncomeCategory? get() = if (incomeType == IncomeType.SALARY) IncomeCategory.SALARY else incomeCategory
}

/**
 * Una cuenta del usuario. `key` es lo que guardan los movimientos (no cambia al renombrar).
 * `pkg` es la app del banco: sus avisos se vigilan y se apuntan a esta cuenta.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val key: String,
    val name: String,
    val pkg: String? = null,
    /** Aquí llega la nómina. */
    @ColumnInfo(defaultValue = "0") val salary: Boolean = false,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    /** Saldo conocido y cuándo: lo escribe el usuario o lo dice un aviso del banco. Lo que se mueve después se suma o resta. */
    val balanceCents: Long? = null,
    val balanceAt: Instant? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val sortOrder: Int,
    val archived: Boolean = false,
)

/** Lo último que el usuario confirmó para un comercio manda la próxima vez. */
@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    @PrimaryKey val merchantKey: String,
    val categoryId: Long,
)

@Entity(tableName = "fixed_expenses")
data class FixedExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val dayOfMonth: Int,
    val matchKeyword: String,
    val categoryId: Long?,
    /** Entre cuántos se paga (1 = solo yo) y quién me devuelve el resto. El importe es siempre lo que cobra el banco. */
    @ColumnInfo(defaultValue = "1") val people: Int = 1,
    val payer: String? = null,
)

/** Hucha para gastos irregulares (p. ej. seguro semestral): aparta `monthlyCents` cada ciclo. */
@Entity(tableName = "piggy_banks")
data class PiggyBankEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetCents: Long,
    val monthlyCents: Long,
    val savedCents: Long,
    val dueMonth: Int?,
)

@Entity(tableName = "category_limits")
data class CategoryLimitEntity(
    @PrimaryKey val categoryId: Long,
    val limitCents: Long,
)

/** Cada nómina detectada abre un ciclo. */
@Entity(tableName = "salaries")
data class SalaryEntity(
    @PrimaryKey val date: LocalDate,
    val amountCents: Long,
)

/** Toda notificación de las apps vigiladas se guarda tal cual, se entienda o no. */
@Entity(tableName = "raw_notifications", indices = [Index("postedAt")])
data class RawNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val title: String,
    val text: String,
    val postedAt: Instant,
    val parsed: Boolean,
    /** Clave de Android del aviso (sin la huella del texto): reconoce cuándo Wallet republica un aviso ya entendido. */
    val noticeId: String? = null,
)

/** Recuerda qué avisos de límite (80 / 100 %) ya se enviaron en cada ciclo. */
@Entity(tableName = "limit_alerts", primaryKeys = ["categoryId", "cycleStart", "threshold"])
data class LimitAlertEntity(
    val categoryId: Long,
    val cycleStart: LocalDate,
    val threshold: Int,
)

/**
 * Compra pagada a plazos: `count` cuotas de `installmentCents`, una al mes desde `firstDate`.
 * Intereses = cuotas − precio de la compra. Una cuota se da por pagada al llegar su día.
 */
@Entity(tableName = "installments")
data class InstallmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val totalCents: Long,
    val installmentCents: Long,
    val count: Int,
    val firstDate: LocalDate,
    val categoryId: Long? = null,
    @ColumnInfo(defaultValue = "1") val people: Int = 1,
    val payer: String? = null,
)

/** Pago que llega cada `everyMonths` meses (cochera trimestral, seguro semestral). `chargeDate` es un día de cobro cualquiera. */
@Entity(tableName = "periodics")
data class PeriodicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountCents: Long,
    val everyMonths: Int,
    val chargeDate: LocalDate,
    @ColumnInfo(defaultValue = "1") val people: Int = 1,
    val payer: String? = null,
)

/** Alguien me debe parte de un gasto (o todo, si fue un préstamo). Lo pagado son las devoluciones con este `debtId`. */
@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val amountCents: Long,
    val expenseId: Long,
)
