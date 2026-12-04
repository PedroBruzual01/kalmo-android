package app.finanzas.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** Próxima vez (estrictamente después de `now`) que toca `time`, opcionalmente solo un día de la semana. */
fun nextTrigger(now: ZonedDateTime, time: LocalTime, day: DayOfWeek? = null): ZonedDateTime {
    var candidate = now.with(time).withSecond(0).withNano(0)
    if (day != null) candidate = candidate.with(TemporalAdjusters.nextOrSame(day))
    if (!candidate.isAfter(now)) candidate = if (day != null) candidate.plusWeeks(1) else candidate.plusDays(1)
    return candidate.with(time) // con cambio de hora, vuelve a fijar la hora local
}

/**
 * Programa el repaso nocturno y el resumen semanal con alarmas exactas.
 * Se vuelve a llamar al arrancar el móvil, al cambiar la hora y tras cada disparo.
 */
class Scheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun schedule(reminder: LocalTime, weekly: Pair<DayOfWeek, LocalTime>, now: ZonedDateTime = ZonedDateTime.now()) {
        set(AlarmReceiver.REVIEW, nextTrigger(now, reminder))
        set(AlarmReceiver.WEEKLY, nextTrigger(now, weekly.second, weekly.first))
    }

    private fun set(action: String, at: ZonedDateTime) {
        val pi = PendingIntent.getBroadcast(
            context, action.hashCode(),
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val millis = at.toInstant().toEpochMilli()
        // Sin el permiso de alarmas exactas, Android puede retrasar el aviso unos minutos: mejor eso que nada.
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
    }
}
