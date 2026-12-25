package com.jamonete.aediles.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jamonete.aediles.AedilesApplication
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sincronización en segundo plano: envía la cola pendiente y trae los cambios (y con ellos los
 * avisos, que se muestran como notificaciones) aunque la app esté cerrada. Periódica cada
 * 30 minutos y, además, en cuanto vuelve la red si quedaron cambios sin enviar.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main) {
        val graph = (applicationContext as AedilesApplication).graph
        val session = graph.ensureSession() ?: return@withContext Result.success()
        try {
            val sent = session.flushNow()
            session.syncNow()
            // Con los términos de uso por aceptar la cola espera a la persona, no a la red
            if (sent || session.termsPending.value) Result.success() else Result.retry()
        } catch (e: ApiException) {
            if (e.isTransient) Result.retry() else Result.success()
        }
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun enqueueWhenOnline(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniqueWork("flush", ExistingWorkPolicy.KEEP, request)
        }

        fun cancelAll(context: Context) = WorkManager.getInstance(context).cancelAllWork()
    }
}
