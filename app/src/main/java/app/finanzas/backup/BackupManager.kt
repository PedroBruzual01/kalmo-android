package app.finanzas.backup

import androidx.room.withTransaction
import app.finanzas.data.AppDatabase
import app.finanzas.data.CategoryEntity
import app.finanzas.data.Converters
import app.finanzas.data.DebtEntity
import app.finanzas.data.CategoryLimitEntity
import app.finanzas.data.FixedExpenseEntity
import app.finanzas.data.InstallmentEntity
import app.finanzas.data.PeriodicEntity
import app.finanzas.data.MerchantRuleEntity
import app.finanzas.data.MovementEntity
import app.finanzas.data.PiggyBankEntity
import app.finanzas.data.SalaryEntity
import app.finanzas.data.AccountEntity
import app.finanzas.domain.Direction
import app.finanzas.domain.IncomeCategory
import app.finanzas.domain.IncomeType
import app.finanzas.domain.Kind
import app.finanzas.domain.Method
import app.finanzas.domain.Source
import app.finanzas.domain.Status
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/**
 * Todos los datos del usuario como JSON (sin las notificaciones en bruto, que no hacen falta para restaurar).
 * Se escribe a mano campo a campo para no añadir una librería de serialización.
 */
class BackupManager(private val db: AppDatabase) {

    suspend fun exportJson(): ByteArray = JSONObject().apply {
        put("version", 1)
        put("movements", JSONArray(db.movements().all().map { it.toJson() }))
        put("categories", JSONArray(db.categories().all().map { JSONObject().put("id", it.id).put("name", it.name).put("iconKey", it.iconKey).put("sortOrder", it.sortOrder).put("archived", it.archived) }))
        put("merchantRules", JSONArray(db.merchantRules().all().map { JSONObject().put("merchantKey", it.merchantKey).put("categoryId", it.categoryId) }))
        put("fixed", JSONArray(db.fixedExpenses().all().map { JSONObject().put("id", it.id).put("name", it.name).put("amountCents", it.amountCents).put("dayOfMonth", it.dayOfMonth).put("matchKeyword", it.matchKeyword).putOpt("categoryId", it.categoryId).put("people", it.people).putOpt("payer", it.payer) }))
        put("piggies", JSONArray(db.piggyBanks().all().map { JSONObject().put("id", it.id).put("name", it.name).put("targetCents", it.targetCents).put("monthlyCents", it.monthlyCents).put("savedCents", it.savedCents).putOpt("dueMonth", it.dueMonth) }))
        put("limits", JSONArray(db.limits().all().map { JSONObject().put("categoryId", it.categoryId).put("limitCents", it.limitCents) }))
        put("salaries", JSONArray(db.salaries().all().map { JSONObject().put("date", it.date.toEpochDay()).put("amountCents", it.amountCents) }))
        put("installments", JSONArray(db.installments().all().map { JSONObject().put("id", it.id).put("name", it.name).put("totalCents", it.totalCents).put("installmentCents", it.installmentCents).put("count", it.count).put("firstDate", it.firstDate.toEpochDay()).putOpt("categoryId", it.categoryId).put("people", it.people).putOpt("payer", it.payer) }))
        put("periodics", JSONArray(db.periodics().all().map { JSONObject().put("id", it.id).put("name", it.name).put("amountCents", it.amountCents).put("everyMonths", it.everyMonths).put("chargeDate", it.chargeDate.toEpochDay()).put("people", it.people).putOpt("payer", it.payer) }))
        put("debts", JSONArray(db.debts().all().map { JSONObject().put("id", it.id).put("person", it.person).put("amountCents", it.amountCents).put("expenseId", it.expenseId) }))
        put("accounts", JSONArray(db.accounts().all().map { JSONObject().put("key", it.key).put("name", it.name).putOpt("pkg", it.pkg).put("salary", it.salary).put("sortOrder", it.sortOrder).putOpt("balanceCents", it.balanceCents).putOpt("balanceAt", it.balanceAt?.toEpochMilli()) }))
    }.toString().toByteArray(Charsets.UTF_8)

    /** Sustituye todos los datos por los de la copia. Todo o nada: si algo falla, no se toca nada. */
    suspend fun importJson(bytes: ByteArray) {
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        val movements = o.getJSONArray("movements").objects().map { it.toMovement() }
        val categories = o.getJSONArray("categories").objects().map { CategoryEntity(it.getLong("id"), it.getString("name"), it.getString("iconKey"), it.getInt("sortOrder"), it.getBoolean("archived")) }
        val rules = o.getJSONArray("merchantRules").objects().map { MerchantRuleEntity(it.getString("merchantKey"), it.getLong("categoryId")) }
        val fixed = o.getJSONArray("fixed").objects().map { FixedExpenseEntity(it.getLong("id"), it.getString("name"), it.getLong("amountCents"), it.getInt("dayOfMonth"), it.getString("matchKeyword"), it.optLongOrNull("categoryId"), it.optInt("people", 1), it.optStringOrNull("payer")) }
        val piggies = o.getJSONArray("piggies").objects().map { PiggyBankEntity(it.getLong("id"), it.getString("name"), it.getLong("targetCents"), it.getLong("monthlyCents"), it.getLong("savedCents"), it.optLongOrNull("dueMonth")?.toInt()) }
        val limits = o.getJSONArray("limits").objects().map { CategoryLimitEntity(it.getLong("categoryId"), it.getLong("limitCents")) }
        val salaries = o.getJSONArray("salaries").objects().map { SalaryEntity(LocalDate.ofEpochDay(it.getLong("date")), it.getLong("amountCents")) }
        // Copias anteriores a los aplazados no los traen: se quedan los actuales.
        val installments = o.optJSONArray("installments")?.objects()?.map { InstallmentEntity(it.getLong("id"), it.getString("name"), it.getLong("totalCents"), it.getLong("installmentCents"), it.getInt("count"), LocalDate.ofEpochDay(it.getLong("firstDate")), it.optLongOrNull("categoryId"), it.optInt("people", 1), it.optStringOrNull("payer")) }
        val periodics = o.optJSONArray("periodics")?.objects()?.map { PeriodicEntity(it.getLong("id"), it.getString("name"), it.getLong("amountCents"), it.getInt("everyMonths"), LocalDate.ofEpochDay(it.getLong("chargeDate")), it.optInt("people", 1), it.optStringOrNull("payer")) }
        // Copias anteriores a las cuentas configurables: se quedan las cuentas actuales.
        val debts = o.optJSONArray("debts")?.objects()?.map { DebtEntity(it.getLong("id"), it.getString("person"), it.getLong("amountCents"), it.getLong("expenseId")) }
        val accounts = o.optJSONArray("accounts")?.objects()?.map { AccountEntity(it.getString("key"), it.getString("name"), it.optStringOrNull("pkg"), it.getBoolean("salary"), it.getInt("sortOrder"), it.optLongOrNull("balanceCents"), it.optLongOrNull("balanceAt")?.let(Instant::ofEpochMilli)) }
        db.withTransaction {
            db.movements().clear(); db.categories().clear(); db.merchantRules().clear(); db.fixedExpenses().clear()
            db.piggyBanks().clear(); db.limits().clear(); db.salaries().clear()
            if (accounts != null) { db.accounts().clear(); db.accounts().insertAll(accounts) }
            if (installments != null) { db.installments().clear(); db.installments().insertAll(installments) }
            if (periodics != null) { db.periodics().clear(); db.periodics().insertAll(periodics) }
            // Las deudas cuelgan de los movimientos: con los de una copia antigua, las de ahora no valdrían.
            db.debts().clear(); db.debts().insertAll(debts.orEmpty())
            db.categories().insertAll(categories); db.movements().insertAll(movements); db.merchantRules().insertAll(rules)
            db.fixedExpenses().insertAll(fixed); db.piggyBanks().insertAll(piggies); db.limits().insertAll(limits); db.salaries().insertAll(salaries)
        }
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key) || !has(key)) null else getLong(key)
private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key) || !has(key)) null else getString(key)

private fun MovementEntity.toJson() = JSONObject()
    .put("id", id).put("amountCents", amountCents).put("kind", kind.name).put("status", status.name)
    .putOpt("categoryId", categoryId).putOpt("merchant", merchant).putOpt("note", note).put("method", method.name)
    .putOpt("account", account).put("source", source.name).put("occurredAt", occurredAt.toEpochMilli())
    .putOpt("notificationKey", notificationKey).putOpt("transferPairId", transferPairId).put("direction", direction.name)
    .putOpt("incomeType", incomeType?.name).putOpt("fixedId", fixedId).put("approximate", approximate).putOpt("refundOfId", refundOfId).putOpt("installmentId", installmentId).putOpt("periodicId", periodicId)
    .put("split", Converters().splitToString(split)).putOpt("debtId", debtId).putOpt("incomeCategory", incomeCategory?.name)

private fun JSONObject.toMovement() = MovementEntity(
    id = getLong("id"), amountCents = getLong("amountCents"), kind = Kind.valueOf(getString("kind")), status = Status.valueOf(getString("status")),
    categoryId = optLongOrNull("categoryId"), merchant = optStringOrNull("merchant"), note = optStringOrNull("note"),
    method = Method.valueOf(getString("method")), account = optStringOrNull("account"),
    source = Source.valueOf(getString("source")), occurredAt = Instant.ofEpochMilli(getLong("occurredAt")),
    notificationKey = optStringOrNull("notificationKey"), transferPairId = optLongOrNull("transferPairId"),
    direction = Direction.valueOf(getString("direction")), incomeType = optStringOrNull("incomeType")?.let(IncomeType::valueOf),
    fixedId = optLongOrNull("fixedId"), approximate = optBoolean("approximate", false), refundOfId = optLongOrNull("refundOfId"), installmentId = optLongOrNull("installmentId"), periodicId = optLongOrNull("periodicId"),
    split = Converters().stringToSplit(optString("split")), debtId = optLongOrNull("debtId"),
    incomeCategory = optStringOrNull("incomeCategory")?.let(IncomeCategory::valueOf),
)
