package com.fenixasistente.pc.voz

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.voz.Voz
import com.fenixasistente.pc.sistema.Rutas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/** Dice una frase en voz alta y vuelve cuando terminó de sonar. Si se cancela, se calla en el acto. */
fun interface Locutor {
    suspend fun hablar(texto: String, velocidad: Float, idioma: Idioma)
}

/**
 * [Voz] del PC: las frases suenan en orden, una a la vez; [callar] vacía la cola y corta la que suena.
 * Cada frase guarda el [idioma] que había al encolarla, así no cambia de voz a medio responder.
 */
class VozEnCola(
    private val locutor: Locutor,
    private val alcance: CoroutineScope,
    private val idioma: () -> Idioma = { Idioma.ES },
) : Voz {
    private class Frase(val texto: String, val generacion: Int, val idioma: Idioma)

    private val cola = Channel<Frase>(Channel.UNLIMITED)
    private val pendientes = MutableStateFlow(0)
    @Volatile private var generacion = 0
    @Volatile private var actual: Job? = null
    override var velocidad: Float = 1f

    init {
        alcance.launch {
            for (f in cola) {
                if (f.generacion == generacion) {
                    val j = alcance.launch { runCatching { locutor.hablar(f.texto, velocidad, f.idioma) } }
                    actual = j
                    j.join()
                    actual = null
                }
                pendientes.update { it - 1 }
            }
        }
    }

    override fun decir(frase: String) {
        pendientes.update { it + 1 }
        cola.trySend(Frase(frase, generacion, idioma()))
    }

    override suspend fun esperarFin() {
        pendientes.first { it <= 0 }
    }

    override fun callar() {
        generacion++
        actual?.cancel()
    }
}

/** `pw-play` para audio crudo mono de 16 bits a [muestreo] Hz. */
fun pwPlay(muestreo: Int): List<String> =
    listOf("pw-play", "--raw", "--rate", muestreo.toString(), "--channels", "1", "--format", "s16", "-")

val PW_PLAY = pwPlay(22050)

/** Un modelo de Piper y la frecuencia a la que suena (sale de su .onnx.json). */
data class ArchivoVoz(val onnx: File, val muestreo: Int)

/** Lee `audio.sample_rate` del .onnx.json de una voz; si no se puede, 22050. */
fun leerMuestreo(json: File): Int = runCatching {
    kotlinx.serialization.json.Json.parseToJsonElement(json.readText())
        .let { it as kotlinx.serialization.json.JsonObject }["audio"]
        .let { it as kotlinx.serialization.json.JsonObject }["sample_rate"]!!
        .let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() }
}.getOrDefault(22050)

/**
 * Piper escribe el audio crudo y `pw-play` lo suena. Al cancelar se matan los dos procesos.
 * Usa la voz del idioma; si falta, la española, y avisa con [alFaltar] una vez por idioma.
 */
class LocutorPiper(
    private val piper: File,
    private val voces: Map<Idioma, ArchivoVoz>,
    private val reproductor: (Int) -> List<String> = ::pwPlay,
    private val registro: File = File(Rutas.datos, "piper.log"),
    private val alFaltar: (Idioma) -> Unit = {},
) : Locutor {
    private val avisados = java.util.concurrent.ConcurrentHashMap.newKeySet<Idioma>()

    override suspend fun hablar(texto: String, velocidad: Float, idioma: Idioma) {
        val voz = voces[idioma] ?: run {
            if (avisados.add(idioma)) alFaltar(idioma)
            voces[Idioma.ES] ?: voces.values.firstOrNull() ?: throw IOException("No hay voces de Piper")
        }
        val (sintesis, salida) = withContext(Dispatchers.IO) {
            registro.parentFile?.mkdirs()
            val s = ProcessBuilder(
                piper.path, "--model", voz.onnx.path, "--output_raw", "-q",
                "--length_scale", "%.2f".format(java.util.Locale.ROOT, 1f / velocidad.coerceIn(0.5f, 2f)),
            ).redirectError(ProcessBuilder.Redirect.appendTo(registro)).start()
            val p = try {
                ProcessBuilder(reproductor(voz.muestreo)).redirectError(ProcessBuilder.Redirect.appendTo(registro))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            } catch (e: IOException) { s.destroyForcibly(); throw e }
            s to p
        }
        try {
            thread(isDaemon = true, name = "piper-texto") {
                runCatching { sintesis.outputStream.use { it.write((texto + "\n").toByteArray()) } }
            }
            thread(isDaemon = true, name = "piper-audio") {
                runCatching { salida.outputStream.use { o -> sintesis.inputStream.copyTo(o) } }
            }
            salida.onExit().await()
        } finally {
            sintesis.destroyForcibly()
            salida.destroyForcibly()
        }
    }
}

/** Habla solo si [activa] (el ajuste «Responder en voz alta»); si no, la respuesta queda solo escrita. */
class VozOpcional(private val base: Voz, private val activa: () -> Boolean) : Voz by base {
    override fun decir(frase: String) { if (activa()) base.decir(frase) }
}
