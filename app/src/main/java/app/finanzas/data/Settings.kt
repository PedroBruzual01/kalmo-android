package app.finanzas.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private val Context.store by preferencesDataStore("settings")

/** Preferencias sencillas (horas de aviso, sueldo aproximado, PIN…). Lo que no es una lista va aquí, no en Room. */
class Settings(private val context: Context) {
    private object K {
        val reminder = intPreferencesKey("reminder_minutes")
        val weeklyDay = intPreferencesKey("weekly_day")
        val weeklyMinutes = intPreferencesKey("weekly_minutes")
        val salary = longPreferencesKey("salary_approx_cents")
        val savings = longPreferencesKey("savings_monthly_cents")
        val pinHash = stringPreferencesKey("pin_hash")
        val backupUri = stringPreferencesKey("backup_uri")
        val backupPassword = stringPreferencesKey("backup_password_enc")
        val streak = intPreferencesKey("streak_days")
        val lastClosed = longPreferencesKey("last_closed_day")
        val onboarded = intPreferencesKey("onboarded")
        val lastCycleStart = longPreferencesKey("last_cycle_start")
    }

    private val data: Flow<Preferences> get() = context.store.data

    val reminderTime: Flow<LocalTime> = data.map { LocalTime.ofSecondOfDay((it[K.reminder] ?: 22 * 60) * 60L) }
    val weeklySummary: Flow<Pair<DayOfWeek, LocalTime>> = data.map {
        DayOfWeek.of(it[K.weeklyDay] ?: 7) to LocalTime.ofSecondOfDay((it[K.weeklyMinutes] ?: (21 * 60 + 30)) * 60L)
    }
    val salaryApproxCents: Flow<Long> = data.map { it[K.salary] ?: 0L }
    val savingsMonthlyCents: Flow<Long> = data.map { it[K.savings] ?: 0L }
    val pinHash: Flow<String?> = data.map { it[K.pinHash] }
    val backupFolderUri: Flow<String?> = data.map { it[K.backupUri] }
    /** Contraseña de la copia cifrada con una clave del Keystore del móvil (ver backup/BackupPassword). */
    val backupPasswordEncrypted: Flow<String?> = data.map { it[K.backupPassword] }
    val streakDays: Flow<Int> = data.map { it[K.streak] ?: 0 }
    val lastClosedDay: Flow<LocalDate?> = data.map { p -> p[K.lastClosed]?.let(LocalDate::ofEpochDay) }
    val onboarded: Flow<Boolean> = data.map { (it[K.onboarded] ?: 0) == 1 }
    val lastCycleStart: Flow<LocalDate?> = data.map { p -> p[K.lastCycleStart]?.let(LocalDate::ofEpochDay) }

    suspend fun setReminderTime(t: LocalTime) = context.store.edit { it[K.reminder] = t.hour * 60 + t.minute }
    suspend fun setWeeklySummary(day: DayOfWeek, t: LocalTime) = context.store.edit {
        it[K.weeklyDay] = day.value; it[K.weeklyMinutes] = t.hour * 60 + t.minute
    }
    suspend fun setSalaryApproxCents(v: Long) = context.store.edit { it[K.salary] = v }
    suspend fun setSavingsMonthlyCents(v: Long) = context.store.edit { it[K.savings] = v }
    suspend fun setPinHash(v: String) = context.store.edit { it[K.pinHash] = v }
    suspend fun setBackupFolderUri(v: String) = context.store.edit { it[K.backupUri] = v }
    suspend fun setBackupPasswordEncrypted(v: String) = context.store.edit { it[K.backupPassword] = v }
    suspend fun setStreak(days: Int, lastClosed: LocalDate) = context.store.edit {
        it[K.streak] = days; it[K.lastClosed] = lastClosed.toEpochDay()
    }
    suspend fun setOnboarded() = context.store.edit { it[K.onboarded] = 1 }
    suspend fun setLastCycleStart(d: LocalDate) = context.store.edit { it[K.lastCycleStart] = d.toEpochDay() }

    suspend fun lastClosedDayNow(): LocalDate? = lastClosedDay.first()

    suspend fun snapshotSalary() = salaryApproxCents.first()
}
