package app.finanzas.capture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.finanzas.MainActivity
import app.finanzas.R
import app.finanzas.data.AppDatabase
import app.finanzas.data.MovementEntity
import app.finanzas.data.AccountEntity
import app.finanzas.domain.formatEuros

object Channels {
    const val CAPTURE = "capturas"
    const val REMINDERS = "recordatorios"
    const val ALERTS = "avisos"

    fun create(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CAPTURE, "Pagos capturados", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(REMINDERS, "Repaso y resumen", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(ALERTS, "Límites", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }
}

/** Extras para abrir la app en un movimiento concreto (p. ej. "Cambiar" categoría). */
object Extras {
    const val MOVEMENT_ID = "movement_id"
    const val OPEN = "open"
    const val OPEN_REVIEW = "review"
    const val OPEN_ENTRY = "entry"
    const val OPEN_INCOME = "income"
}

fun canNotify(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun openAppIntent(context: Context, requestCode: Int, configure: Intent.() -> Unit = {}): PendingIntent =
    PendingIntent.getActivity(
        context, requestCode,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            configure()
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

/** Nombre de la cuenta para mostrar; sin cuenta conocida, "Tarjeta". */
fun accountLabel(key: String?, accounts: List<AccountEntity>): String =
    key?.let { k -> accounts.firstOrNull { it.key == k }?.name ?: k } ?: "Tarjeta"

/** Avisos con botones que permiten registrar un pago sin abrir la app. */
class PaymentNotifier(private val context: Context, private val db: AppDatabase) : Notifier {

    override suspend fun paymentCaptured(m: MovementEntity) {
        if (!canNotify(context)) return
        val category = m.categoryId?.let { db.categories().get(it)?.name } ?: "Sin categoría"
        val n = NotificationCompat.Builder(context, Channels.CAPTURE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${formatEuros(m.amountCents)} en ${m.merchant ?: "un comercio"}")
            .setContentText("$category · ${accountLabel(m.account, db.accounts().all())}")
            .setContentIntent(openAppIntent(context, m.id.toInt()) { putExtra(Extras.OPEN, Extras.OPEN_REVIEW) })
            .addAction(0, "Correcto", ActionReceiver.intent(context, ActionReceiver.CONFIRM, m.id))
            .addAction(0, "Cambiar", openAppIntent(context, -m.id.toInt()) { putExtra(Extras.MOVEMENT_ID, m.id) })
            .addAction(0, "Luego", ActionReceiver.intent(context, ActionReceiver.LATER, m.id))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(m.id.toInt(), n)
    }

    override suspend fun unexplained(m: MovementEntity, accountName: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, Channels.CAPTURE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Faltan ${formatEuros(m.amountCents)} en $accountName")
            .setContentText("Salieron sin aviso. ¿Qué fue?")
            .setContentIntent(openAppIntent(context, m.id.toInt()) { putExtra(Extras.OPEN, Extras.OPEN_REVIEW) })
            .addAction(0, "Fue un Bizum", ActionReceiver.intent(context, ActionReceiver.WAS_BIZUM, m.id))
            .addAction(0, "Otro gasto", openAppIntent(context, -m.id.toInt()) { putExtra(Extras.MOVEMENT_ID, m.id) })
            .addAction(0, "No es un gasto", ActionReceiver.intent(context, ActionReceiver.NOT_EXPENSE, m.id))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(m.id.toInt(), n)
    }

    override suspend fun incomeCaptured(m: MovementEntity) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, Channels.CAPTURE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Has recibido ${formatEuros(m.amountCents)}")
            .setContentText("${m.merchant ?: accountLabel(m.account, db.accounts().all())} · ¿Qué es?")
            .setContentIntent(openAppIntent(context, m.id.toInt()) {
                putExtra(Extras.OPEN, Extras.OPEN_REVIEW)
            })
            .addAction(0, "Ingreso extra", ActionReceiver.intent(context, ActionReceiver.INCOME_EXTRA, m.id))
            .addAction(0, "Devolución", openAppIntent(context, -m.id.toInt()) {
                putExtra(Extras.OPEN, Extras.OPEN_INCOME); putExtra(Extras.MOVEMENT_ID, m.id)
            })
            .addAction(0, "Ignorar", ActionReceiver.intent(context, ActionReceiver.INCOME_IGNORE, m.id))
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(m.id.toInt(), n)
    }

    override fun cancel(movementId: Long) = NotificationManagerCompat.from(context).cancel(movementId.toInt())
}

/** "Comer fuera al 80 %": se envía una vez por umbral y ciclo (ver budget/LimitAlerts). */
fun notifyLimit(context: Context, categoryName: String, threshold: Int, spentCents: Long, limitCents: Long, categoryId: Long) {
    if (!canNotify(context)) return
    val left = (limitCents - spentCents).coerceAtLeast(0)
    val text = if (threshold >= 100) "Has superado el límite de ${formatEuros(limitCents, decimals = false)}."
    else "Te quedan ${formatEuros(left, decimals = false)} en esta categoría."
    val n = NotificationCompat.Builder(context, Channels.ALERTS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("$categoryName al $threshold %")
        .setContentText(text)
        .setContentIntent(openAppIntent(context, 900_000 + categoryId.toInt()))
        .setAutoCancel(true)
        .build()
    @Suppress("MissingPermission")
    NotificationManagerCompat.from(context).notify(1_000_000 + categoryId.toInt() * 10 + threshold / 100, n)
}
