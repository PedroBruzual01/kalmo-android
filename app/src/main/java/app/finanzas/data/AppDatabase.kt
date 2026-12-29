package app.finanzas.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Instant
import java.time.LocalDate

class Converters {
    @TypeConverter fun instantToLong(i: Instant?): Long? = i?.toEpochMilli()
    @TypeConverter fun longToInstant(l: Long?): Instant? = l?.let(Instant::ofEpochMilli)
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(l: Long?): LocalDate? = l?.let(LocalDate::ofEpochDay)
    // "2:1200,5:350"
    @TypeConverter fun splitToString(s: Map<Long, Long>): String = s.entries.joinToString(",") { "${it.key}:${it.value}" }
    @TypeConverter fun stringToSplit(s: String): Map<Long, Long> = s.split(",").filter { it.isNotEmpty() }.associate { p -> p.substringBefore(":").toLong() to p.substringAfter(":").toLong() }
}

@Database(
    entities = [
        MovementEntity::class, CategoryEntity::class, MerchantRuleEntity::class,
        FixedExpenseEntity::class, PiggyBankEntity::class, CategoryLimitEntity::class,
        SalaryEntity::class, RawNotificationEntity::class, LimitAlertEntity::class, AccountEntity::class, InstallmentEntity::class, PeriodicEntity::class, DebtEntity::class,
    ],
    version = 13,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13)],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun movements(): MovementDao
    abstract fun categories(): CategoryDao
    abstract fun merchantRules(): MerchantRuleDao
    abstract fun fixedExpenses(): FixedExpenseDao
    abstract fun piggyBanks(): PiggyBankDao
    abstract fun limits(): CategoryLimitDao
    abstract fun salaries(): SalaryDao
    abstract fun rawNotifications(): RawNotificationDao
    abstract fun limitAlerts(): LimitAlertDao
    abstract fun accounts(): AccountDao
    abstract fun installments(): InstallmentDao
    abstract fun periodics(): PeriodicDao
    abstract fun debts(): DebtDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "finanzas.db").addMigrations(MIGRATION_3_4, MIGRATION_4_5).build()
    }
}

/**
 * v4: categorías Ropa, Mascotas y Viajes para quien ya usaba la app (las nuevas instalaciones las traen de Seed).
 * Se hace aquí, una sola vez, para no volver a crearlas si el usuario las renombra o archiva.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val before = db.query("SELECT sortOrder FROM categories WHERE name = 'Otros'").use { if (it.moveToFirst()) it.getInt(0) else null }
        var order = before ?: db.query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM categories").use { it.moveToFirst(); it.getInt(0) }
        for ((name, icon) in listOf("Ropa" to "Checkroom", "Mascotas" to "Pets", "Viajes" to "Flight")) {
            val exists = db.query("SELECT 1 FROM categories WHERE name = ?", arrayOf(name)).use { it.moveToFirst() }
            if (!exists) db.execSQL("INSERT INTO categories (name, iconKey, sortOrder, archived) VALUES (?, ?, ?, 0)", arrayOf(name, icon, order++))
        }
        // "Otros" sigue al final.
        if (before != null) db.execSQL("UPDATE categories SET sortOrder = ? WHERE name = 'Otros'", arrayOf(order))
    }
}

/**
 * v5: «Combustible» (gasolineras) se separa de «Transporte», que pasa a ser transporte público con icono de autobús.
 * Combustible va justo detrás de Transporte; el icono de Transporte solo cambia si el usuario no lo había cambiado.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val exists = db.query("SELECT 1 FROM categories WHERE name = 'Combustible'").use { it.moveToFirst() }
        if (!exists) {
            val transport = db.query("SELECT sortOrder FROM categories WHERE name = 'Transporte'").use { if (it.moveToFirst()) it.getInt(0) else null }
            val order = if (transport != null) {
                db.execSQL("UPDATE categories SET sortOrder = sortOrder + 1 WHERE sortOrder > ?", arrayOf(transport))
                transport + 1
            } else {
                // Sin «Transporte» (renombrada): antes de «Otros», o al final.
                val otros = db.query("SELECT sortOrder FROM categories WHERE name = 'Otros'").use { if (it.moveToFirst()) it.getInt(0) else null }
                if (otros != null) { db.execSQL("UPDATE categories SET sortOrder = sortOrder + 1 WHERE sortOrder >= ?", arrayOf(otros)); otros }
                else db.query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM categories").use { it.moveToFirst(); it.getInt(0) }
            }
            db.execSQL("INSERT INTO categories (name, iconKey, sortOrder, archived) VALUES ('Combustible', 'LocalGasStation', ?, 0)", arrayOf(order))
        }
        db.execSQL("UPDATE categories SET iconKey = 'DirectionsBus' WHERE name = 'Transporte' AND iconKey = 'LocalGasStation'")
    }
}
