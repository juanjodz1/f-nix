package com.jarvis.movil.activacion

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.jarvis.movil.JarvisApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano (tipo micrófono) que escucha «Oye Jarvis» aunque la pantalla esté apagada.
 * Solo puede arrancar con la app a la vista (regla de Android 14+): lo arranca el interruptor de Ajustes
 * o abrir la app con el interruptor activo.
 */
class ServicioEscucha : Service() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as JarvisApp
    private var detector: DetectorVosk? = null
    private var tono: ToneGenerator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Avisos.crearCanales(this)
        startForeground(Avisos.ID_FIJA, Avisos.fija(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (intent?.action == ACCION_DETENER) {
            alcance.launch { app.ajustes.guardar(oyeJarvis = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (detector == null) arrancar()
        return START_NOT_STICKY   // si Android lo mata no puede volver solo; al abrir la app se reanuda
    }

    private fun arrancar() {
        val carpeta = ModeloVosk.carpetaModelo(app.dirVosk)
        if (carpeta == null || !ModeloVosk.listo(app.dirVosk)) { stopSelf(); return }
        var sensibilidad = Sensibilidad.MEDIA
        alcance.launch { app.ajustes.sensibilidad.collect { sensibilidad = it } }
        val d = DetectorVosk(carpeta, { sensibilidad }, alcance).also { detector = it }
        _vivo.value = true

        val audio = getSystemService(AudioManager::class.java)
        val enLlamada = flow {
            while (true) {
                emit(audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION)
                delay(1000)
            }
        }.distinctUntilChanged()

        // Decide en todo momento si el detector debe tener el micrófono.
        alcance.launch {
            combine(app.ajustes.oyeJarvis, app.conversador.ocupado, enLlamada) { activo, ocupado, llamada ->
                if (llamada && ocupado) app.conversador.callar()   // entra una llamada: Jarvis se calla
                if (!activo) stopSelf()
                debeEscuchar(Situacion(activo, ModeloVosk.listo(app.dirVosk), llamada, ocupado))
            }.distinctUntilChanged().collect { escuchar -> if (escuchar) d.empezar() else d.parar() }
        }

        // Al oír la frase: tono, empezar a cargar el modelo y escuchar la pregunta.
        alcance.launch {
            d.detecciones.collect {
                app.conversador.precargar()
                tono().startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                delay(250)   // que el reconocedor no oiga el pitido
                app.conversador.activadoPorVoz()
            }
        }
    }

    private fun tono() = tono ?: ToneGenerator(AudioManager.STREAM_MUSIC, 80).also { tono = it }

    override fun onDestroy() {
        detector?.cerrar()
        tono?.release()
        alcance.cancel()
        _vivo.value = false
        super.onDestroy()
    }

    companion object {
        const val ACCION_DETENER = "com.jarvis.movil.DETENER_ESCUCHA"
        private val _vivo = MutableStateFlow(false)
        /** true mientras el servicio está escuchando (o esperando a poder hacerlo). */
        val vivo: StateFlow<Boolean> = _vivo.asStateFlow()

        fun iniciar(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, ServicioEscucha::class.java))

        fun detener(context: Context) {
            context.stopService(Intent(context, ServicioEscucha::class.java))
        }
    }
}
