package com.mikel.kcalma.ui.entreno

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Pitidos y vibración del entreno. Suenan por el volumen multimedia (el mismo que la música), no por el de
 * notificaciones: así se oyen con el móvil en silencio o en «No molestar» y, si hay música, esta baja un momento.
 */
internal object Sonido {
    private val principal = Handler(Looper.getMainLooper())

    /** Final de ronda, de descanso o de serie: vibración y [veces] pitidos (dos por defecto, para distinguirlo de la cuenta atrás). */
    fun fin(contexto: Context, veces: Int = 2) {
        vibrar(contexto, 400)
        pitar(contexto, veces, ToneGenerator.TONE_PROP_BEEP2, 220)
    }

    /** Cuenta atrás de los últimos segundos: un pitido corto, sin vibrar. */
    fun cuenta(contexto: Context) = pitar(contexto, 1, ToneGenerator.TONE_PROP_BEEP, 120)

    /** Solo vibración (cuando no toca pitar). */
    fun vibrar(contexto: Context, ms: Long = 350) {
        runCatching { contexto.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    private fun pitar(contexto: Context, veces: Int, tono: Int, ms: Int) {
        runCatching {
            val audio = contexto.getSystemService(AudioManager::class.java)
            // Pide paso a la música solo mientras pita: la baja y luego vuelve sola
            val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build()
            audio?.requestAudioFocus(foco)
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            val paso = ms + 130L
            repeat(veces) { i -> principal.postDelayed({ runCatching { tg.startTone(tono, ms) } }, i * paso) }
            principal.postDelayed({
                runCatching { tg.release() }
                runCatching { audio?.abandonAudioFocusRequest(foco) }
            }, veces * paso + 300)
        }
    }
}
