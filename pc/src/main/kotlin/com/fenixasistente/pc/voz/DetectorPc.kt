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
import com.fenixasistente.app.activacion.nivelDb
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File

private const val MUESTRAS_POR_TROZO = 480   // 30 ms a 16 kHz

/** «fénix(0.83) despierta(0.95)» a partir del JSON de Vosk; el texto si no trae palabras; null si no oyó nada. */
fun resumirVosk(json: String): String? = runCatching {
    val o = Json.parseToJsonElement(json).jsonObject
    val palabras = o["result"]?.jsonArray?.map {
        val w = it.jsonObject
        "%s(%.2f)".format(java.util.Locale.ROOT, w["word"]?.jsonPrimitive?.content, w["conf"]?.jsonPrimitive?.doubleOrNull ?: 0.0)
    }
    if (!palabras.isNullOrEmpty()) palabras.joinToString(" ") else o["text"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
}.getOrNull()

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

/** setlocale de la biblioteca de C. */
private interface BibliotecaC : com.sun.jna.Library {
    fun setlocale(categoria: Int, idioma: String?): String?
}

private const val LC_NUMERIC = 1   // glibc

/**
 * Vosk arma su JSON con la configuración regional de C: con el sistema en español escribe «"conf" : 0,95» (coma
 * decimal), que no es JSON, y cada resultado se perdía en silencio. Los números de C pasan a llevar punto; el resto
 * del idioma (fechas, textos) no cambia, y Java no usa esta configuración para sus números.
 */
fun numerosConPunto() {
    runCatching { com.sun.jna.Native.load("c", BibliotecaC::class.java).setlocale(LC_NUMERIC, "C") }
}

/** Vosk de verdad con la gramática cerrada de «Fénix, despierta». El modelo se carga una vez. */
class FabricaVosk(
    private val carpeta: File,
    private val registro: (String) -> Unit = {},
    private val gramatica: String = GRAMATICA,
) : FabricaReconocedor {
    private var modelo: Model? = null

    override fun crear(): Reconocedor? {
        numerosConPunto()
        val m = modelo ?: runCatching {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(carpeta.absolutePath)
        }.onFailure { registro("Vosk: no pude cargar el modelo de ${carpeta.path}: $it") }
            .getOrNull()?.also { modelo = it; registro("Vosk: modelo cargado") } ?: return null
        val r = runCatching { Recognizer(m, 16_000f, gramatica).apply { setWords(true) } }
            .onFailure { registro("Vosk: no pude crear el reconocedor: $it") }.getOrNull() ?: return null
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
    /** Para el archivo vosk.log: si cargó, si abrió el micrófono y qué oyó (con la seguridad de cada palabra). */
    private val registro: (String) -> Unit = {},
    /** Cada cuánto anota en el registro cuánto audio llegó y a qué volumen. */
    private val cadaMsAudio: Long = 15_000,
    /** Lo que hay que oír, palabra por palabra. */
    private val frase: List<String> = FRASE,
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
        val canal = microfono.abrir() ?: run { registro("micrófono: no abre"); rec.close(); return Fin.FALLO }
        registro("escuchando «${frase.joinToString(" ")}» (sensibilidad ${sensibilidad()})")
        canalActual = canal
        val aceptador = AceptadorFrase(frase, sensibilidad().umbral)
        val puerta = PuertaSonido(muestrasPorTrozo = MUESTRAS_POR_TROZO)
        var detectado = false
        var fallo = false
        // Cuánto audio llega y a qué volumen: si el micrófono no entrega nada, aquí se ve (aunque la lectura se bloquee).
        val muestras = AtomicLong()
        val maxDb = AtomicInteger(-90)
        val minDb = AtomicInteger(0)
        val aperturas = AtomicInteger()
        val vigia = alcance.launch {
            while (true) {
                delay(cadaMsAudio)
                registro("audio: ${muestras.getAndSet(0)} muestras, volumen ${minDb.getAndSet(0)}…${maxDb.getAndSet(-90)} dB, " +
                    "sonido ${aperturas.getAndSet(0)} veces")
            }
        }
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
                val trozo = buf.copyOf(n)
                muestras.addAndGet(n.toLong())
                val db = nivelDb(trozo).toInt()
                maxDb.accumulateAndGet(db, ::maxOf); minDb.accumulateAndGet(db, ::minOf)
                for (t in puerta.procesar(trozo)) {
                    if (rec.aceptar(t)) {
                        val r = rec.resultado()
                        resumirVosk(r)?.let { registro("oí: $it") }
                        if (aceptador.acepta(r)) { detectado = true; break }
                    }
                }
                if (estabaAbierta && !puerta.abierta && !detectado) {
                    val r = rec.resultadoFinal()
                    resumirVosk(r)?.let { registro("oí: $it") }
                    detectado = aceptador.acepta(r)
                    rec.reiniciar()
                }
                if (!estabaAbierta && puerta.abierta) aperturas.incrementAndGet()
                estabaAbierta = puerta.abierta
            }
        } finally {
            vigia.cancel()
            canal.close()
            if (canalActual === canal) canalActual = null
            rec.close()
        }
        if (fallo) registro("micrófono: se cortó")
        if (detectado) registro("¡detectado!")
        return when { detectado -> Fin.DETECTADO; fallo -> Fin.FALLO; else -> Fin.CANCELADO }
    }
}
