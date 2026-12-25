package com.jamonete.aediles.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jamonete.aediles.AedilesApplication
import com.jamonete.aediles.core.Snooze
import com.jamonete.aediles.ui.common.parseInstant
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * Acciones *Completar* y *Posponer un día* de las notificaciones de vencimiento y de los
 * recordatorios personales, también con la app cerrada. Se aplican en la réplica y se encolan
 * como cualquier cambio (funcionan sin conexión); WorkManager los envía en cuanto hay red.
 */
object CardActions {
    /** Aplica la acción en la réplica de la sesión (la cola se envía después). */
    fun apply(session: Session, action: String, cardId: String, kind: String?, dueAt: String?, now: Instant = Instant.now()) {
        when (action) {
            Notifier.ACTION_COMPLETE -> session.apply { completeCard(cardId, true) }
            Notifier.ACTION_SNOOZE -> if (kind == "card_reminder") {
                // El recordatorio vuelve mañana a esta hora
                session.apply { setReminder(cardId, now.plus(Duration.ofDays(1)).let { Instant.ofEpochSecond(it.epochSecond / 60 * 60) }.toString()) }
            } else {
                val due = parseInstant(session.replica.cards[cardId]?.dueAt ?: dueAt)
                val next = Snooze.next(Snooze.Option.Day, due, now, ZoneId.systemDefault())
                session.apply { updateCard(cardId, mapOf("due_at" to JsonPrimitive(next.toString()))) }
            }
        }
    }
}

/** Recibe la acción de la notificación: si la sesión ya está abierta, la aplica al momento. */
class CardActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action?.takeIf { it == Notifier.ACTION_COMPLETE || it == Notifier.ACTION_SNOOZE } ?: return
        val cardId = intent.getStringExtra(Notifier.EXTRA_CARD) ?: return
        val notificationId = intent.getStringExtra(Notifier.EXTRA_NOTIFICATION)
        val kind = intent.getStringExtra(Notifier.EXTRA_KIND)
        val dueAt = intent.getStringExtra(Notifier.EXTRA_DUE)
        notificationId?.let { Notifier.cancel(context, it) }
        val graph = (context.applicationContext as AedilesApplication).graph
        val session = graph.readySession()
        if (session == null) {
            // App cerrada: abrir la sesión puede tardar (red); lo hace un trabajo en segundo plano
            CardActionWorker.enqueue(context, action, cardId, notificationId, kind, dueAt)
            return
        }
        val pending = goAsync()
        graph.scope.launch {
            try {
                CardActions.apply(session, action, cardId, kind, dueAt)
                notificationId?.let { session.markRead(it) }
                // Guardado antes de que el sistema pueda parar el proceso; lo envía WorkManager si no hay red
                graph.awaitStored()
                session.flush()
                SyncWorker.enqueueWhenOnline(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** La acción de una notificación con la app cerrada: abre la sesión, la aplica y la envía. */
class CardActionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val action = inputData.getString(Notifier.EXTRA_KIND + "_action") ?: return@withContext Result.success()
        val cardId = inputData.getString(Notifier.EXTRA_CARD) ?: return@withContext Result.success()
        val graph = (applicationContext as AedilesApplication).graph
        val session = graph.ensureSession() ?: return@withContext Result.success()
        CardActions.apply(session, action, cardId, inputData.getString(Notifier.EXTRA_KIND), inputData.getString(Notifier.EXTRA_DUE))
        inputData.getString(Notifier.EXTRA_NOTIFICATION)?.let { session.markRead(it) }
        graph.awaitStored()
        val sent = runCatching { session.flushNow() }.getOrDefault(false)
        if (!sent) SyncWorker.enqueueWhenOnline(applicationContext)
        Result.success()
    }

    companion object {
        fun enqueue(context: Context, action: String, cardId: String, notificationId: String?, kind: String?, dueAt: String?) {
            val request = OneTimeWorkRequestBuilder<CardActionWorker>()
                .setInputData(
                    workDataOf(
                        Notifier.EXTRA_KIND + "_action" to action,
                        Notifier.EXTRA_CARD to cardId,
                        Notifier.EXTRA_NOTIFICATION to notificationId,
                        Notifier.EXTRA_KIND to kind,
                        Notifier.EXTRA_DUE to dueAt,
                    ),
                )
                .build()
            // Pulsar dos veces la misma acción no la repite
            WorkManager.getInstance(context).enqueueUniqueWork("card-action:$action:$cardId", ExistingWorkPolicy.KEEP, request)
        }
    }
}
