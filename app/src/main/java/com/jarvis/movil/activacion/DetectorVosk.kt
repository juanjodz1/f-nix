package com.jarvis.movil.activacion

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

private const val TAG = "DetectorVosk"
private const val HZ = 16_000
private const val MUESTRAS_POR_TROZO = 480   // 30 ms

/**
 * Lee el micrófono, pasa el audio por la [PuertaSonido] y, cuando hay sonido, se lo da a Vosk con la [GRAMATICA].
 * Al oír «Oye Jarvis» suelta el micrófono **antes** de avisar: así el reconocedor de la pregunta lo encuentra libre.
 */
class DetectorVosk(
    private val carpetaModelo: File,
    private val sensibilidad: () -> Sensibilidad,
    private val alcance: CoroutineScope,
) : DetectorFrase {
    private val _detecciones = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val detecciones: Flow<Unit> = _detecciones

    private var modelo: Model? = null
    private var trabajo: Job? = null

    override fun empezar() {
        if (trabajo?.isActive == true) return
        trabajo = alcance.launch(Dispatchers.IO) { escuchar() }
    }

    override fun parar() {
        trabajo?.cancel()
        trabajo = null
    }

    fun cerrar() {
        parar()
        modelo?.close()
        modelo = null
    }

    @SuppressLint("MissingPermission")   // el servicio solo arranca con el permiso concedido
    private suspend fun escuchar() {
        val m = modelo ?: runCatching { Model(carpetaModelo.absolutePath) }
            .onFailure { Log.e(TAG, "no pude cargar el modelo", it) }.getOrNull()?.also { modelo = it } ?: return
        val minimo = AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, HZ, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimo, MUESTRAS_POR_TROZO * 2 * 4))
        if (mic.state != AudioRecord.STATE_INITIALIZED) { mic.release(); Log.e(TAG, "micrófono ocupado"); return }
        val rec = Recognizer(m, HZ.toFloat(), GRAMATICA).apply { setWords(true) }
        val aceptador = AceptadorFrase(listOf("oye", "jarvis"), sensibilidad().umbral)
        val puerta = PuertaSonido(muestrasPorTrozo = MUESTRAS_POR_TROZO)
        var detectado = false
        try {
            mic.startRecording()
            val buf = ShortArray(MUESTRAS_POR_TROZO)
            var estabaAbierta = false
            while (kotlin.coroutines.coroutineContext.isActive && !detectado) {
                val n = mic.read(buf, 0, buf.size)
                if (n <= 0) continue
                for (t in puerta.procesar(buf.copyOf(n))) {
                    if (rec.acceptWaveForm(t, t.size) && aceptador.acepta(rec.result)) { detectado = true; break }
                }
                // Al cerrarse la puerta, se le pide a Vosk lo que tenga y se empieza de cero.
                if (estabaAbierta && !puerta.abierta && !detectado) {
                    detectado = aceptador.acepta(rec.finalResult)
                    rec.reset()
                }
                estabaAbierta = puerta.abierta
            }
        } finally {
            runCatching { mic.stop() }
            mic.release()
            rec.close()
        }
        if (detectado) _detecciones.tryEmit(Unit)
    }
}
