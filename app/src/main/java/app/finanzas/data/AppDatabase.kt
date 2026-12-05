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
}

@Database(
    entities = [
        MovementEntity::class, CategoryEntity::class, MerchantRuleEntity::class,
        FixedExpenseEntity::class, PiggyBankEntity::class, CategoryLimitEntity::class,
        SalaryEntity::class, RawNotificationEntity::class, LimitAlertEntity::class, AccountEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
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

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "finanzas.db").addMigrations(MIGRATION_3_4).build()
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
