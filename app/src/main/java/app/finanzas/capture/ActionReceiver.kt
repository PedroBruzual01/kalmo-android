package app.finanzas.capture

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import app.finanzas.FinanzasApp
import app.finanzas.budget.IncomeChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Botones de los avisos: actúan sin abrir la app. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val container = (context.applicationContext as FinanzasApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    CONFIRM -> container.movements.confirm(id, null)
                    LATER -> Unit // sigue pendiente; aparecerá en el repaso
                    INCOME_EXTRA -> container.movements.classifyIncome(id, IncomeChoice.EXTRA_TO_SAVINGS, null)
                    INCOME_IGNORE -> container.movements.classifyIncome(id, IncomeChoice.IGNORE, null)
                    WAS_BIZUM -> container.movements.markAsBizum(id)
                    NOT_EXPENSE -> container.movements.discard(id)
                    CLOSE_DAY -> {
                        container.closeDay()
                        NotificationManagerCompat.from(context).cancel(REVIEW_NOTIFICATION_ID)
                    }
                }
                if (id > 0) NotificationManagerCompat.from(context).cancel(id.toInt())
                container.afterChange()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val CONFIRM = "app.finanzas.CONFIRM"
        const val LATER = "app.finanzas.LATER"
        const val INCOME_EXTRA = "app.finanzas.INCOME_EXTRA"
        const val INCOME_IGNORE = "app.finanzas.INCOME_IGNORE"
        const val WAS_BIZUM = "app.finanzas.WAS_BIZUM"
        const val NOT_EXPENSE = "app.finanzas.NOT_EXPENSE"
        const val CLOSE_DAY = "app.finanzas.CLOSE_DAY"
        const val EXTRA_ID = "id"
        const val REVIEW_NOTIFICATION_ID = Int.MAX_VALUE - 1

        fun intent(context: Context, action: String, id: Long): PendingIntent =
            PendingIntent.getBroadcast(
                context, (action.hashCode() * 31 + id).toInt(),
                Intent(context, ActionReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
