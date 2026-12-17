package com.mikel.kcalma.avisos

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mikel.kcalma.R
import com.mikel.kcalma.datos.Registro
import com.mikel.kcalma.widget.WidgetHoy
import java.time.LocalDate
import java.util.Locale

/**
 * Pasos de hoy en Hoy y en una notificación fija y silenciosa (propuesta #23). Las dos cosas se encienden y se apagan
 * desde Perfil. La notificación se pone al día al abrir la app y con cada lectura del podómetro (más o menos cada hora):
 * no hay ningún servicio en marcha, así que no gasta batería.
 */
object NotificacionPasos {
    const val OBJETIVO = 8_000L
    private const val CANAL = "pasos"
    private const val ID = 9_100

    private fun prefs(c: Context) = c.getSharedPreferences("pasos", Context.MODE_PRIVATE)

    fun enHoy(c: Context): Boolean = prefs(c).getBoolean("enHoy", true)
    fun ponerEnHoy(c: Context, si: Boolean) = prefs(c).edit().putBoolean("enHoy", si).apply()

    fun activada(c: Context): Boolean = prefs(c).getBoolean("notificacion", false)

    fun activar(c: Context, si: Boolean) {
        prefs(c).edit().putBoolean("notificacion", si).apply()
        if (si) actualizar(c, null) else NotificationManagerCompat.from(c).cancel(ID)
    }

    /**
     * Guarda los pasos de hoy (si llegan) y pone al día la notificación. Sin cifra nueva se usa la última guardada hoy:
     * desde el aviso del podómetro no se puede leer Health Connect, así que se queda la más alta de las dos.
     */
    fun actualizar(c: Context, pasos: Long?) {
        val p = prefs(c)
        val hoy = LocalDate.now().toString()
        val guardados = if (p.getString("fecha", null) == hoy) p.getLong("hoy", 0) else 0L
        val delMovil = com.mikel.kcalma.datos.Podometro(c).let { if (it.activado) it.pasosHoy() else 0L }
        val total = maxOf(guardados, pasos ?: 0L, delMovil)
        p.edit().putString("fecha", hoy).putLong("hoy", total).apply()
        if (!activada(c) || !Recordatorios.permisoNotificaciones(c)) return
        if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CANAL, "Pasos de hoy", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Tus pasos de hoy, fijos en la barra de notificaciones"
                setShowBadge(false)
            },
        )
        val pct = (total * 100 / OBJETIVO).toInt()
        val n = NotificationCompat.Builder(c, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("${miles(total)} pasos hoy")
            .setContentText(if (total >= OBJETIVO) "Objetivo de ${miles(OBJETIVO)} cumplido" else "Objetivo ${miles(OBJETIVO)} · $pct %")
            .setProgress(100, pct.coerceAtMost(100), false)
            .setContentIntent(WidgetHoy.abrir(c, null, 400))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW).build()
        runCatching { NotificationManagerCompat.from(c).notify(ID, n) }.onFailure { Registro.error("Notificación de pasos", it) }
    }

    fun miles(n: Long): String = "%,d".format(Locale.US, n).replace(',', '.')
}
