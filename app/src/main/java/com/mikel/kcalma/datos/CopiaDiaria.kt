package com.mikel.kcalma.datos

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Copia diaria de «Tu cuenta», por si la app lleva días sin pasar a segundo plano. */
class CopiaDiaria(contexto: Context, params: WorkerParameters) : CoroutineWorker(contexto, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val cuenta = Cuenta(app)
        if (!cuenta.vinculada) return Result.success()
        val repo = Repositorio(app)
        cuenta.copiar(AlmacenPerfil(app), repo.diario, repo.entrenos, forzar = true)
        return Result.success()
    }

    companion object {
        fun programar(contexto: Context) {
            val peticion = PeriodicWorkRequestBuilder<CopiaDiaria>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(contexto.applicationContext)
                .enqueueUniquePeriodicWork("cuenta-copia", ExistingPeriodicWorkPolicy.KEEP, peticion)
        }
    }
}
