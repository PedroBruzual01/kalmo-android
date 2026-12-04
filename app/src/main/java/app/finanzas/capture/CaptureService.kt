package app.finanzas.capture

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.finanzas.FinanzasApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Escucha las notificaciones del móvil (con permiso explícito del usuario) y pasa las de
 * Wallet y los bancos al canal de captura. El resto se ignora sin guardarse.
 */
class CaptureService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    /** Al (re)conectarse, procesa los avisos que siguen en el panel: los que llegaron mientras estaba desconectado. Repetidos no cuentan dos veces. */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::handle)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (!isWatched(sbn.packageName)) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        // Android reutiliza la misma clave al actualizar un aviso: el contenido forma parte de la clave
        // para que una repetición idéntica no cuente dos veces y un pago nuevo bajo la misma clave sí cuente.
        val key = "${sbn.key}|${(title + text).hashCode()}"
        val pipeline = (applicationContext as FinanzasApp).container.capture
        val container = (applicationContext as FinanzasApp).container
        scope.launch {
            pipeline.onNotification(sbn.packageName, title, text, Instant.ofEpochMilli(sbn.postTime), key)
            container.afterChange()
        }
    }

    /** HyperOS puede desconectar el servicio; se pide volver a conectarlo. */
    override fun onListenerDisconnected() {
        requestRebind(ComponentName(this, CaptureService::class.java))
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /**
         * shortcut: además de los paquetes conocidos por los intérpretes, se vigila cualquier app cuyo nombre
         * contenga wallet/revolut/sabadell para guardar ejemplos en bruto; se ajustará con los paquetes reales (Tarea 3).
         */
        fun isWatched(pkg: String): Boolean =
            pkg in Parsers.packages || listOf("wallet", "revolut", "sabadell").any { it in pkg.lowercase() }
    }
}
