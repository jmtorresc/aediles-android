package com.jamonete.aediles.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jamonete.aediles.AedilesApplication
import com.jamonete.aediles.R
import com.jamonete.aediles.core.AppNotification
import com.jamonete.aediles.ui.MainActivity
import com.jamonete.aediles.ui.common.notificationText
import kotlinx.coroutines.launch

/**
 * Notificaciones del sistema para los avisos (docs/diseno.md#android--material-3): canales
 * *Menciones*, *Recordatorios* y *Actividad de tarjetas*, con las acciones *Abrir* (al pulsar)
 * y *Marcar como leído*; las de vencimiento y los recordatorios personales, además, *Completar*
 * y *Posponer un día* ([CardActionReceiver]). Solo con datos que ya tiene la app: nada sensible
 * viaja por push.
 */
object Notifier {
    private const val MENTIONS = "mentions"
    private const val REMINDERS = "reminders"
    private const val ACTIVITY = "activity"
    const val EXTRA_CARD = "card_id"
    const val EXTRA_NOTIFICATION = "notification_id"
    const val ACTION_MARK_READ = "com.jamonete.aediles.MARK_READ"
    const val ACTION_COMPLETE = "com.jamonete.aediles.COMPLETE_CARD"
    const val ACTION_SNOOZE = "com.jamonete.aediles.SNOOZE_CARD"
    const val EXTRA_KIND = "kind"
    const val EXTRA_DUE = "due_at"
    const val EXTRA_INVITATION = "invitation"

    /** Avisos que se pueden completar o posponer desde la notificación. */
    private val ACTIONABLE = setOf("card_due_soon", "card_reminder")

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(MENTIONS, context.getString(R.string.channel_mentions), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(ACTIVITY, context.getString(R.string.channel_activity), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun post(context: Context, notification: AppNotification) {
        val granted = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val channel = when (notification.kind) {
            "card_mention", "card_reply" -> MENTIONS
            "card_due_soon", "card_reminder" -> REMINDERS
            else -> ACTIVITY
        }
        val code = notification.id.hashCode()
        val open = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_CARD, notification.card?.id)
                putExtra(EXTRA_NOTIFICATION, notification.id)
                // Las invitaciones se responden en la lista de avisos
                putExtra(EXTRA_INVITATION, notification.invitation != null)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val markRead = PendingIntent.getBroadcast(
            context, code,
            Intent(context, MarkReadReceiver::class.java).setAction(ACTION_MARK_READ).putExtra(EXTRA_NOTIFICATION, notification.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // En la pantalla de bloqueo solo se ve que hay un aviso, sin nombres ni texto
        val public = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_public))
            .build()
        // Con el bloqueo de la aplicación activado, tampoco con el teléfono desbloqueado: el aviso
        // no enseña el contenido ni deja actuar sobre la tarjeta; al abrirlo se pide desbloquear
        if (AppLock.protects(context)) {
            val discreet = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_public))
                .setAutoCancel(true)
                .setContentIntent(open)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(public)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(notification.id, 0, discreet) }
            return
        }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notificationText(context.resources, notification))
            .setContentText(notification.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.body))
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.mark_as_read), markRead)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setCategory(if (channel == REMINDERS) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_SOCIAL)
        val cardId = notification.card?.id
        if (cardId != null && notification.kind in ACTIONABLE) {
            fun action(action: String, request: Int) = PendingIntent.getBroadcast(
                context, code + request,
                Intent(context, CardActionReceiver::class.java).setAction(action)
                    .putExtra(EXTRA_CARD, cardId)
                    .putExtra(EXTRA_NOTIFICATION, notification.id)
                    .putExtra(EXTRA_KIND, notification.kind)
                    .putExtra(EXTRA_DUE, notification.dueAt),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, context.getString(R.string.complete_action), action(ACTION_COMPLETE, 1))
            builder.addAction(0, context.getString(R.string.snooze_one_day), action(ACTION_SNOOZE, 2))
        }
        runCatching { NotificationManagerCompat.from(context).notify(notification.id, 0, builder.build()) }
    }

    fun cancel(context: Context, notificationId: String) = NotificationManagerCompat.from(context).cancel(notificationId, 0)

    fun cancelAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()
}

/** Acción *Marcar como leído* de la notificación. */
class MarkReadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Notifier.ACTION_MARK_READ) return
        val id = intent.getStringExtra(Notifier.EXTRA_NOTIFICATION) ?: return
        Notifier.cancel(context, id)
        val pending = goAsync()
        val graph = (context.applicationContext as AedilesApplication).graph
        graph.scope.launch {
            try {
                graph.ensureSession()?.markRead(id)
                // Sin conexión queda pendiente de reenviar: guardado antes de que el sistema pare el proceso
                graph.awaitStored()
            } finally {
                pending.finish()
            }
        }
    }
}
