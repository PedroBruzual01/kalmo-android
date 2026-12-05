package app.finanzas.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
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
    version = 3,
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
            Room.databaseBuilder(context, AppDatabase::class.java, "finanzas.db").build()
    }
}
