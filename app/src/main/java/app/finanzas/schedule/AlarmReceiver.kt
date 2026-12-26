package app.finanzas.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.finanzas.FinanzasApp
import app.finanzas.R
import app.finanzas.budget.dueCharges
import app.finanzas.capture.ActionReceiver
import app.finanzas.capture.Channels
import app.finanzas.capture.Extras
import app.finanzas.capture.canNotify
import app.finanzas.capture.openAppIntent
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Dispara el repaso de las 22:00 y el resumen del domingo, y deja programado el siguiente. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as FinanzasApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    REVIEW -> showReview(context, container)
                    WEEKLY -> showWeekly(context, container)
                }
                container.rolloverIfNewCycle()
                container.reschedule()
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun showReview(context: Context, container: app.finanzas.AppContainer) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        if (container.settings.lastClosedDayNow() == today || !canNotify(context)) return
        val ms = container.db.movements().range(today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant())
        val expenses = ms.filter { it.kind == Kind.EXPENSE }
        val registered = expenses.count { it.status == Status.CONFIRMED }
        val pendingCount = container.db.movements().pendingCount()
        val charges = container.db.let { dueCharges(it.fixedExpenses().all(), it.installments().all(), it.periodics().all(), it.movements().linkedCharges(), today).size }
        val n = NotificationCompat.Builder(context, Channels.REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Repaso del día")
            .setStyle(NotificationCompat.BigTextStyle().bigText(reviewText(registered, pendingCount, charges)))
            .setContentText(reviewText(registered, pendingCount, charges))
            .setContentIntent(openAppIntent(context, 700_001) { putExtra(Extras.OPEN, Extras.OPEN_REVIEW) })
            .addAction(0, "Nada más", ActionReceiver.intent(context, ActionReceiver.CLOSE_DAY, 0))
            .addAction(0, "Añadir", openAppIntent(context, 700_002) { putExtra(Extras.OPEN, Extras.OPEN_ENTRY) })
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(ActionReceiver.REVIEW_NOTIFICATION_ID, n)
    }

    private suspend fun showWeekly(context: Context, container: app.finanzas.AppContainer) {
        if (!canNotify(context)) return
        val zone = ZoneId.systemDefault()
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        fun range(from: LocalDate) = from.atStartOfDay(zone).toInstant() to from.plusDays(7).atStartOfDay(zone).toInstant()
        val (a, b) = range(monday)
        val (c, d) = range(monday.minusWeeks(1))
        val thisWeek = app.finanzas.budget.spentByCategory(container.db.movements().range(a, b))
        val lastWeek = app.finanzas.budget.spentByCategory(container.db.movements().range(c, d))
        val topId = thisWeek.maxByOrNull { it.value }?.key
        val top = topId?.let { container.db.categories().get(it)?.name }
        val (title, text) = weeklyText(thisWeek.values.sum(), lastWeek.values.sum(), top)
        val n = NotificationCompat.Builder(context, Channels.REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(context, 700_003))
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(WEEKLY_NOTIFICATION_ID, n)
    }

    companion object {
        const val REVIEW = "app.finanzas.REVIEW"
        const val WEEKLY = "app.finanzas.WEEKLY"
        const val WEEKLY_NOTIFICATION_ID = Int.MAX_VALUE - 2
    }
}

/** Tras reiniciar el móvil, cambiar la hora o actualizar la app, las alarmas se pierden: se reprograman. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as FinanzasApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { container.reschedule() } finally { pending.finish() }
        }
    }
}
