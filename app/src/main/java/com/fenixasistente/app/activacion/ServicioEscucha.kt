package com.fenixasistente.app.activacion

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.IBinder
import android.provider.Settings
import com.fenixasistente.app.bolita.OverlayBolita
import kotlinx.coroutines.flow.collectLatest
import androidx.core.content.ContextCompat
import com.fenixasistente.app.FenixApp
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
 * Servicio en primer plano (tipo micrófono) que escucha «Fénix, despierta» aunque la pantalla esté apagada.
 * Solo puede arrancar con la app a la vista (regla de Android 14+): lo arranca el interruptor de Ajustes
 * o abrir la app con el interruptor activo.
 */
class ServicioEscucha : Service() {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as FenixApp
    private var detector: DetectorVosk? = null
    private var tono: ToneGenerator? = null
    private var bolita: OverlayBolita? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Avisos.crearCanales(this)
        startForeground(Avisos.ID_FIJA, Avisos.fija(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (intent?.action == ACCION_DETENER) {
            alcance.launch { app.ajustes.guardar(despertarVoz = false) }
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
                emit(esLlamada(audio.mode))
                delay(1000)
            }
        }.distinctUntilChanged()

        // Decide en todo momento si el detector debe tener el micrófono.
        var llamadaAntes = false
        alcance.launch {
            combine(app.ajustes.despertarVoz, app.conversador.ocupado, enLlamada) { activo, ocupado, llamada ->
                // Entra (o suena) una llamada: Fénix se calla. Durante la llamada el chat sigue funcionando.
                if (debeCallar(llamadaAntes, llamada, ocupado)) app.conversador.callar()
                llamadaAntes = llamada
                if (!activo) stopSelf()
                debeEscuchar(Situacion(activo, ModeloVosk.listo(app.dirVosk), llamada, ocupado))
            }.distinctUntilChanged().collect { escuchar -> if (escuchar) d.empezar() else d.parar() }
        }

        vigilarBolita()

        // Al oír la frase: tono, empezar a cargar el modelo y escuchar la pregunta.
        alcance.launch {
            d.detecciones.collect {
                app.conversador.precargar()
                tono()?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                delay(250)   // que el reconocedor no oiga el pitido
                app.conversador.activadoPorVoz()
            }
        }
    }

    /**
     * La bolita: sale al empezar una conversación si la pantalla está encendida y libre, la app de Fénix no está
     * a la vista y hay permiso; se va 4 s después de terminar.
     */
    private fun vigilarBolita() {
        val b = OverlayBolita(this, app.conversador, app.paleta).also { bolita = it }
        alcance.launch {
            app.conversador.ocupado.collectLatest { ocupado ->
                if (ocupado) {
                    val pantalla = if (app.pantallaBloqueada()) Pantalla.APAGADA_O_BLOQUEADA else Pantalla.LIBRE
                    if (mostrarBolita(pantalla, app.appVisible.value, Settings.canDrawOverlays(this@ServicioEscucha))) b.mostrar()
                } else if (b.visible) {
                    delay(4000)
                    b.ocultar()
                }
            }
        }
        // Si se abre la app (p. ej. tocando la bolita), la bolita sobra.
        alcance.launch { app.appVisible.collect { if (it) b.ocultar() } }
    }

    private fun tono(): ToneGenerator? = tono ?: crearSeguro { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }?.also { tono = it }

    override fun onDestroy() {
        bolita?.ocultar()
        detector?.cerrar()
        tono?.release()
        alcance.cancel()
        _vivo.value = false
        super.onDestroy()
    }

    companion object {
        const val ACCION_DETENER = "com.fenixasistente.app.DETENER_ESCUCHA"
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
