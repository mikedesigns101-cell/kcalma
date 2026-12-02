package com.mikel.kcalma.datos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mikel.kcalma.R
import com.mikel.kcalma.dominio.PuntoGps
import com.mikel.kcalma.dominio.Recorrido
import com.mikel.kcalma.dominio.Recorridos
import com.mikel.kcalma.dominio.TipoRecorrido
import com.mikel.kcalma.widget.WidgetHoy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Lo que se ve en directo mientras se graba una actividad. La pantalla lo lee; el servicio lo escribe. */
object Grabacion {
    /**
     * [senal]: el último punto del GPS llegó hace poco y con buena precisión.
     * [posicion]: dónde está ahora el usuario según el móvil (GPS o red), aunque aún no valga para el recorrido;
     * es la que se pinta como punto azul, con su margen de error.
     */
    data class EnDirecto(val recorrido: Recorrido, val puntos: List<PuntoGps>, val senal: Boolean, val posicion: PuntoGps? = null)

    val estado = MutableStateFlow<EnDirecto?>(null)
    /** La última actividad terminada desde el servicio (también desde la notificación). */
    val terminada = MutableStateFlow<Long?>(null)
}

/**
 * Servicio en primer plano que graba el recorrido con el GPS, también con la pantalla apagada. Se arranca siempre con la
 * app delante (no hace falta permiso de ubicación en segundo plano). Usa el GPS del móvil con LocationManager, sin
 * Google Play Services, como el escáner (ML Kit incluido en la APK): funciona en cualquier Android.
 */
class ServicioRecorrido : Service() {
    companion object {
        private const val EMPEZAR = "empezar"
        private const val REANUDAR = "reanudar"
        private const val PAUSA = "pausa"
        private const val SEGUIR = "seguir"
        private const val TERMINAR = "terminar"
        private const val TIPO = "tipo"
        private const val CANAL = "actividad"
        private const val AVISO = 4242
        /** Cada cuánto pide un punto al GPS (ms) y a partir de cuántos metros. */
        private const val CADA_MS = 2000L
        private const val CADA_M = 5f
        /** Margen de error máximo (m) de una posición para pintarla en el mapa; para el recorrido se pide mucho menos. */
        private const val POSICION_MAX = 150f

        fun hayPermiso(c: Context) =
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun gpsEncendido(c: Context) =
            runCatching { (c.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)

        private fun intent(c: Context, accion: String) = Intent(c, ServicioRecorrido::class.java).setAction(accion)

        /** Empieza a grabar. Llamarlo solo con la app delante y el permiso de ubicación precisa concedido. */
        fun empezar(c: Context, tipo: TipoRecorrido) =
            ContextCompat.startForegroundService(c, intent(c, EMPEZAR).putExtra(TIPO, tipo.name))

        /** Tras cerrar Android la app: vuelve a grabar la actividad que quedó a medias. */
        fun reanudar(c: Context) = ContextCompat.startForegroundService(c, intent(c, REANUDAR))

        fun pausar(c: Context) = c.startService(intent(c, PAUSA))
        fun seguir(c: Context) = c.startService(intent(c, SEGUIR))
        fun terminar(c: Context) = c.startService(intent(c, TERMINAR))
    }

    private lateinit var hilo: HandlerThread
    private lateinit var trabajo: Handler
    private lateinit var gps: LocationManager
    private val bd by lazy { Actividades.de(this) }

    // Estado de la actividad en curso (solo se toca desde el hilo [trabajo])
    private var rec: Recorrido? = null
    private val puntos = mutableListOf<PuntoGps>()
    private var metros = 0.0
    private var peso = 80.0
    private var escuchando = false
    private var senal = false
    private var posicion: PuntoGps? = null
    private var ultimoAviso = 0L
    private var ultimoKm = ""

    private val oyente = object : LocationListener {
        override fun onLocationChanged(l: Location) = punto(l)
        // Hasta Android 10 estos métodos no tienen cuerpo por defecto: sin ellos la app se cerraría
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { senal = false; publicar(); avisar(true) }
    }

    /** Ubicación por red (wifi y antenas): llega al instante y sirve para pintar dónde estás mientras el GPS afina. Nunca entra en el recorrido. */
    private val oyenteRed = object : LocationListener {
        override fun onLocationChanged(l: Location) = posicionNueva(l)
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    /** Guarda [l] como posición a pintar si es mejor o más reciente que la que hay. */
    private fun posicionNueva(l: Location, publicarYa: Boolean = true) {
        val precision = if (l.hasAccuracy()) l.accuracy else 999f
        if (precision > POSICION_MAX) return
        val p = PuntoGps(System.currentTimeMillis(), l.latitude, l.longitude, null, precision)
        val antes = posicion
        // Una de red no pisa a una de GPS más precisa y reciente
        if (antes != null && precision > antes.precision && p.t - antes.t < 15_000) return
        posicion = p
        if (publicarYa) publicar()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        hilo = HandlerThread("gps").apply { start() }
        trabajo = Handler(hilo.looper)
        gps = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        crearCanal()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val accion = intent?.action ?: REANUDAR
        if (accion == EMPEZAR || accion == REANUDAR) {
            // Android exige pasar a primer plano enseguida; sin permiso no se puede (y lanzaría una excepción)
            if (!hayPermiso(this) || !primerPlano(avisoProvisional())) { stopSelf(); return START_NOT_STICKY }
        }
        trabajo.post {
            runCatching {
                when (accion) {
                    EMPEZAR -> iniciar(TipoRecorrido.de(intent?.getStringExtra(TIPO)))
                    REANUDAR -> if (rec == null && !cargar()) cerrar()
                    else -> {
                        if (rec == null && !cargar()) { cerrar(); return@runCatching }
                        when (accion) { PAUSA -> pausar(); SEGUIR -> seguir(); TERMINAR -> terminar() }
                    }
                }
            }.onFailure { Registro.error("Actividad GPS ($accion)", it) }
        }
        return START_NOT_STICKY
    }

    private fun primerPlano(n: Notification): Boolean = runCatching {
        ServiceCompat.startForeground(
            this, AVISO, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
    }.onFailure { Registro.error("Actividad GPS: primer plano", it) }.isSuccess

    private fun iniciar(tipo: TipoRecorrido) {
        bd.empezar(tipo, System.currentTimeMillis())
        cargar()
    }

    /** Lee la actividad a medias de la base de datos (también tras cerrar Android la app). */
    private fun cargar(): Boolean {
        val r = bd.enCurso() ?: return false
        peso = runCatching { runBlocking { AlmacenPerfil(applicationContext).perfil.first()?.pesoKg } }.getOrNull() ?: 80.0
        rec = r
        puntos.clear(); puntos += bd.puntos(r.id)
        metros = Recorridos.distancia(puntos)
        if (r.enPausa) dejar() else escuchar()
        publicar(); avisar(true)
        return true
    }

    private fun escuchar() {
        if (escuchando) return
        escuchando = runCatching {
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, CADA_MS, CADA_M, oyente, hilo.looper); true
        }.onFailure { Registro.error("Actividad GPS: pedir puntos", it) }.getOrDefault(false)
        // Para pintar ya dónde estás: la última posición que conoce el móvil y, mientras el GPS afina, la de la red
        runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).mapNotNull { gps.getLastKnownLocation(it) }
                .filter { System.currentTimeMillis() - it.time < 10 * 60_000 }.minByOrNull { if (it.hasAccuracy()) it.accuracy else 999f }
                ?.let { posicionNueva(it) }
        }
        runCatching {
            if (gps.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                gps.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, oyenteRed, hilo.looper)
        }
    }

    private fun dejar() {
        runCatching { gps.removeUpdates(oyente) }
        runCatching { gps.removeUpdates(oyenteRed) }
        escuchando = false
        senal = false
    }

    private fun punto(l: Location) {
        val r = rec ?: return
        // Cualquier posición razonable mueve el punto azul, aunque no valga para el recorrido
        posicionNueva(l, publicarYa = false)
        if (r.enPausa) { publicar(); return }
        val ahora = System.currentTimeMillis()
        val p = PuntoGps(
            ahora, l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null,
            if (l.hasAccuracy()) l.accuracy else 99f, r.segmento,
        )
        senal = p.precision <= Recorridos.PRECISION_MAX
        val ultimo = puntos.lastOrNull()
        if (!Recorridos.aceptar(p, ultimo, r.tipo)) { publicar(); avisar(false); return }
        if (ultimo != null && ultimo.segmento == p.segmento) metros += Recorridos.metros(ultimo, p)
        puntos += p
        val desnivel = Recorridos.desnivel(puntos)
        val kcal = Recorridos.kcal(r.tipo, metros, r.segundosA(ahora), desnivel, peso)
        runCatching { bd.anadirPunto(r.id, p, metros, desnivel, kcal) }.onFailure { Registro.error("Actividad GPS: guardar punto", it) }
        rec = r.copy(metros = metros, desnivel = desnivel, kcal = kcal)
        publicar(); avisar(false)
    }

    private fun pausar() {
        val r = rec ?: return
        bd.pausar(r.id, System.currentTimeMillis())
        dejar()
        rec = bd.obtener(r.id)
        publicar(); avisar(true)
    }

    private fun seguir() {
        val r = rec ?: return
        bd.seguir(r.id, System.currentTimeMillis())
        rec = bd.obtener(r.id)
        escuchar()
        publicar(); avisar(true)
    }

    private fun terminar() {
        val r = rec ?: return
        dejar()
        bd.terminar(r.id, System.currentTimeMillis(), peso)
        rec = null
        Grabacion.estado.value = null
        Grabacion.terminada.value = r.id
        cerrar()
    }

    private fun cerrar() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun publicar() {
        val r = rec ?: return
        Grabacion.estado.value = Grabacion.EnDirecto(r.copy(metros = metros), puntos.toList(), senal, posicion ?: puntos.lastOrNull())
    }

    // ---------- Notificación fija: tiempo (cronómetro del sistema), km y botones Pausa / Terminar ----------

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CANAL, "Actividad en curso", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Tiempo y km mientras caminas, corres o vas en bici"
                setShowBadge(false)
            }
        )
    }

    private fun base() = NotificationCompat.Builder(this, CANAL)
        .setSmallIcon(R.drawable.ic_notificacion)
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
        .setCategory(NotificationCompat.CATEGORY_WORKOUT)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(WidgetHoy.abrir(this, "actividad", 4300))

    private fun avisoProvisional() = base().setContentTitle("Actividad en curso").setContentText("Preparando el GPS…").build()

    private fun accion(a: String, codigo: Int) =
        PendingIntent.getService(this, codigo, intent(this, a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Actualiza la notificación. Si no es [forzar], solo cuando cambian los km mostrados o cada 15 s. */
    private fun avisar(forzar: Boolean) {
        val r = rec ?: return
        val ahora = System.currentTimeMillis()
        val km = Recorridos.km(metros)
        if (!forzar && km == ultimoKm && ahora - ultimoAviso < 15_000) return
        ultimoKm = km; ultimoAviso = ahora
        val b = base().setContentTitle("${r.tipo.enCurso} · $km km")
        if (r.enPausa) {
            b.setContentText("En pausa · ${Recorridos.tiempo(r.segundos)}").setShowWhen(false)
                .addAction(0, "Seguir", accion(SEGUIR, 1))
        } else {
            b.setContentText(if (senal) "Toca para ver el mapa" else "Buscando señal del GPS…")
                .setUsesChronometer(true).setShowWhen(true).setWhen(ahora - r.segundosA(ahora) * 1000)
                .addAction(0, "Pausa", accion(PAUSA, 1))
        }
        b.addAction(0, "Terminar", accion(TERMINAR, 2))
        runCatching { NotificationManagerCompat.from(this).notify(AVISO, b.build()) }
    }

    override fun onDestroy() {
        trabajo.post { dejar() }
        hilo.quitSafely()
        // Si Android para el servicio a medias, la actividad sigue en la base de datos y se recupera al abrir la app
        Grabacion.estado.value = null
        super.onDestroy()
    }
}
