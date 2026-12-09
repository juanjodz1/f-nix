package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.AceptadorFrase
import com.fenixasistente.app.activacion.DetectorFrase
import com.fenixasistente.app.activacion.FRASE
import com.fenixasistente.app.activacion.GRAMATICA
import com.fenixasistente.app.activacion.Lectura
import com.fenixasistente.app.activacion.PuertaSonido
import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.app.activacion.clasificarLectura
import com.fenixasistente.app.activacion.esperaReintento
import com.fenixasistente.pc.sistema.CanalAudio
import com.fenixasistente.pc.sistema.Microfono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

private const val MUESTRAS_POR_TROZO = 480   // 30 ms a 16 kHz

/** Lo que el detector necesita de Vosk; en las pruebas se usa uno falso. */
interface Reconocedor : AutoCloseable {
    /** true si Vosk cerró una frase (entonces [resultado] la trae). */
    fun aceptar(t: ShortArray): Boolean
    fun resultado(): String
    fun resultadoFinal(): String
    fun reiniciar()
}

fun interface FabricaReconocedor {
    /** null si el modelo no se pudo cargar. */
    fun crear(): Reconocedor?
}

/** Vosk de verdad con la gramática cerrada de «Fénix, despierta». El modelo se carga una vez. */
class FabricaVosk(private val carpeta: File) : FabricaReconocedor {
    private var modelo: Model? = null

    override fun crear(): Reconocedor? {
        val m = modelo ?: runCatching {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(carpeta.absolutePath)
        }.getOrNull()?.also { modelo = it } ?: return null
        val r = runCatching { Recognizer(m, 16_000f, GRAMATICA).apply { setWords(true) } }.getOrNull() ?: return null
        return object : Reconocedor {
            override fun aceptar(t: ShortArray) = r.acceptWaveForm(t, t.size)
            override fun resultado(): String = r.result
            override fun resultadoFinal(): String = r.finalResult
            override fun reiniciar() = r.reset()
            override fun close() = r.close()
        }
    }
}

/**
 * «Fénix, despierta» en el PC: igual que `DetectorVosk` del celular. El micrófono pasa por la [PuertaSonido]; con
 * sonido, Vosk escucha con la gramática cerrada. Al oír la frase **suelta el micrófono antes de avisar**, para que el
 * oído de la pregunta lo encuentre libre. Si el micrófono o el modelo fallan, reintenta con esperas crecientes.
 */
class DetectorPc(
    private val microfono: Microfono,
    private val fabrica: FabricaReconocedor,
    private val sensibilidad: () -> Sensibilidad,
    private val alcance: CoroutineScope,
    private val espera: (Int) -> Long = ::esperaReintento,
) : DetectorFrase {
    private val _detecciones = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val detecciones: Flow<Unit> = _detecciones
    @Volatile private var trabajo: Job? = null
    /** El micrófono abierto ahora: [parar] lo cierra, porque una lectura de `pw-record` bloqueada no se cancela sola. */
    @Volatile private var canalActual: CanalAudio? = null

    override fun empezar() {
        if (trabajo?.isActive == true) return
        trabajo = alcance.launch(Dispatchers.IO) {
            var intento = 0
            while (isActive) {
                when (escuchar()) {
                    Fin.DETECTADO -> { _detecciones.tryEmit(Unit); return@launch }
                    Fin.CANCELADO -> return@launch
                    Fin.FALLO -> { delay(espera(intento)); intento++ }
                }
            }
        }
    }

    override fun parar() {
        trabajo?.cancel()
        trabajo = null
        canalActual?.close()
    }

    private enum class Fin { DETECTADO, CANCELADO, FALLO }

    private suspend fun escuchar(): Fin {
        val rec = fabrica.crear() ?: return Fin.FALLO
        val canal = microfono.abrir() ?: run { rec.close(); return Fin.FALLO }
        canalActual = canal
        val aceptador = AceptadorFrase(FRASE, sensibilidad().umbral)
        val puerta = PuertaSonido(muestrasPorTrozo = MUESTRAS_POR_TROZO)
        var detectado = false
        var fallo = false
        try {
            val buf = ShortArray(MUESTRAS_POR_TROZO)
            var estabaAbierta = false
            while (currentCoroutineContext().isActive && !detectado) {
                val n = canal.leer(buf)
                when (clasificarLectura(n)) {
                    Lectura.DATOS -> Unit
                    Lectura.NADA -> continue
                    Lectura.FALLO -> { fallo = true; break }
                }
                for (t in puerta.procesar(buf.copyOf(n))) {
                    if (rec.aceptar(t) && aceptador.acepta(rec.resultado())) { detectado = true; break }
                }
                if (estabaAbierta && !puerta.abierta && !detectado) {
                    detectado = aceptador.acepta(rec.resultadoFinal())
                    rec.reiniciar()
                }
                estabaAbierta = puerta.abierta
            }
        } finally {
            canal.close()
            if (canalActual === canal) canalActual = null
            rec.close()
        }
        return when { detectado -> Fin.DETECTADO; fallo -> Fin.FALLO; else -> Fin.CANCELADO }
    }
}
