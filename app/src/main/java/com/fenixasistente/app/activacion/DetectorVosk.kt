package com.fenixasistente.app.activacion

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
import kotlinx.coroutines.delay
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
 * Al oír «Oye Fénix» suelta el micrófono **antes** de avisar: así el reconocedor de la pregunta lo encuentra libre.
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
        trabajo = alcance.launch(Dispatchers.IO) {
            // Si el micrófono o el modelo fallan, se reintenta con esperas crecientes en vez de quedarse sordo.
            var intento = 0
            while (isActive) {
                when (escuchar()) {
                    Fin.DETECTADO -> { _detecciones.tryEmit(Unit); return@launch }
                    Fin.CANCELADO -> return@launch
                    Fin.FALLO -> { delay(esperaReintento(intento)); intento++ }
                }
            }
        }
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

    private enum class Fin { DETECTADO, CANCELADO, FALLO }

    @SuppressLint("MissingPermission")   // el servicio solo arranca con el permiso concedido
    private suspend fun escuchar(): Fin {
        val m = modelo ?: runCatching { Model(carpetaModelo.absolutePath) }
            .onFailure { Log.e(TAG, "no pude cargar el modelo", it) }.getOrNull()?.also { modelo = it } ?: return Fin.FALLO
        val minimo = AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, HZ, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimo, MUESTRAS_POR_TROZO * 2 * 4))
        if (mic.state != AudioRecord.STATE_INITIALIZED) { mic.release(); Log.e(TAG, "micrófono ocupado"); return Fin.FALLO }
        val rec = Recognizer(m, HZ.toFloat(), GRAMATICA).apply { setWords(true) }
        val aceptador = AceptadorFrase(listOf("oye", "jarvis"), sensibilidad().umbral)
        val puerta = PuertaSonido(muestrasPorTrozo = MUESTRAS_POR_TROZO)
        var detectado = false
        var fallo = false
        try {
            mic.startRecording()
            val buf = ShortArray(MUESTRAS_POR_TROZO)
            var estabaAbierta = false
            while (kotlin.coroutines.coroutineContext.isActive && !detectado) {
                val n = mic.read(buf, 0, buf.size)
                when (clasificarLectura(n)) {
                    Lectura.DATOS -> Unit
                    Lectura.NADA -> continue
                    Lectura.FALLO -> { Log.e(TAG, "error del micrófono: $n"); fallo = true; break }
                }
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
        return when { detectado -> Fin.DETECTADO; fallo -> Fin.FALLO; else -> Fin.CANCELADO }
    }
}
