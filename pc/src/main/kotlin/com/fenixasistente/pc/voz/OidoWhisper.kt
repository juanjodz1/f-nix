package com.fenixasistente.pc.voz

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.pc.motor.ServidorLocal
import com.fenixasistente.pc.sistema.CanalAudio
import com.fenixasistente.pc.sistema.Microfono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.fenixasistente.app.activacion.FuenteAudio
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.io.IOException
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

const val MENSAJE_SIN_MICROFONO = "No pude usar el micrófono. Revisa que esté conectado y que PipeWire funcione."
/** Cuánto más que la espera de silencio se tolera un micrófono que no entrega nada. */
private const val MARGEN_MUDO_MS = 2_000L
private const val MENSAJE_SIN_WHISPER =
    "No pude arrancar el reconocimiento de voz. Mira ~/.local/share/fenix/whisper-server.log"

/** Frases que whisper «oye» en el silencio o el ruido: no son órdenes. Escritas ya normalizadas. */
private val ALUCINACIONES = setOf(
    "gracias por ver el video", "gracias por ver", "suscribete",
    "subtitulos realizados por la comunidad de amaraorg", "gracias", "muchas gracias", "musica", "adios",
    // Con el idioma automático, el ruido también sale en inglés, francés o italiano.
    "thank you", "thanks", "thank you so much", "thank you very much", "bye", "music",
    "merci", "merci beaucoup", "au revoir", "musique", "grazie", "grazie mille",
    // whisper recibe «Fénix» como pista: con casi silencio devuelve solo eso.
    "fenix",
)

/** Rasgos de los créditos de video que whisper inventa con ruido, en cualquiera de sus variantes. */
private fun pareceCreditos(n: String): Boolean =
    "amara" in n || "suscrib" in n || n.startsWith("gracias por ver") || n.startsWith("subtitul") ||
        n.startsWith("thanks for watching") || n.startsWith("thank you for watching") || n.startsWith("merci davoir regarde") ||
        n.startsWith("grazie per la visione") || n.startsWith("sottotitol") || n.startsWith("soustitr")

private fun normalizar(t: String): String =
    Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .replace(Regex("[^a-z0-9ñ ]"), "").replace(Regex("\\s+"), " ").trim()

/** Limpia lo que devuelve whisper; null si no queda nada que sea una orden (silencio, ruido, alucinación). */
fun limpiarTranscripcion(texto: String): String? {
    val t = texto.replace(Regex("\\[[^]]*]|\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()
    val n = normalizar(t)
    if (n.isEmpty() || n in ALUCINACIONES || pareceCreditos(n)) return null
    return t
}

/** «english» o «en» → [Idioma.EN]; lo que no sea uno de los cuatro (o «unknown») → null. */
fun idiomaDeWhisper(nombre: String?): Idioma? {
    val n = nombre?.trim()?.lowercase() ?: return null
    return Idioma.entries.firstOrNull { it.whisper == n || it.codigo == n }
}

/**
 * [Oido] del PC: graba una frase del micrófono (corta sola cuando dejas de hablar) y la pasa a whisper-server.
 * El servidor arranca a la vez que la grabación, así la carga ocurre mientras hablas.
 */
class OidoWhisper(
    private val microfono: Microfono,
    private val servidor: ServidorLocal,
    cliente: OkHttpClient,
    /** Con varios idiomas aceptados, whisper detecta el de cada frase; si no, todo en español como siempre. */
    private val idioma: IdiomaActual = IdiomaActual(),
) : Oido {
    private val cliente = cliente.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    @Volatile private var canal: CanalAudio? = null
    @Volatile private var llamada: Call? = null
    @Volatile private var cancelado = false

    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = escucharFrase(maxSilencioMs, null)

    override suspend fun escucharEn(maxSilencioMs: Long, idioma: Idioma): ResultadoOido = escucharFrase(maxSilencioMs, idioma)

    /** Con [forzado], whisper transcribe en ese idioma sin detectarlo. */
    private suspend fun escucharFrase(maxSilencioMs: Long, forzado: Idioma?): ResultadoOido = coroutineScope {
        cancelado = false
        val c = microfono.abrir() ?: return@coroutineScope ResultadoOido.Error(MENSAJE_SIN_MICROFONO)
        canal = c
        val puerto = async { servidor.asegurar() }
        // Vigía: si el micrófono abre pero no entrega nada (USB desconectado, PipeWire suspendido), la lectura se
        // queda bloqueada; al pasar el tiempo de espera sin un solo dato se cierra y se avisa.
        val ultimoDato = AtomicLong(System.currentTimeMillis())
        val fuente = FuenteAudio { b -> c.leer(b).also { if (it > 0) ultimoDato.set(System.currentTimeMillis()) } }
        val vigia = launch {
            while (true) {
                delay(250)
                if (System.currentTimeMillis() - ultimoDato.get() > maxSilencioMs + MARGEN_MUDO_MS) { c.close(); break }
            }
        }
        val grabacion = try { grabarFrase(fuente, maxSilencioMs) } finally { vigia.cancel(); c.close(); if (canal === c) canal = null }
        if (cancelado) { puerto.cancel(); return@coroutineScope ResultadoOido.Silencio }
        when (grabacion) {
            Grabacion.Silencio -> ResultadoOido.Silencio
            Grabacion.Fallo -> ResultadoOido.Error(MENSAJE_SIN_MICROFONO)
            is Grabacion.Frase -> {
                val p = puerto.await() ?: return@coroutineScope ResultadoOido.Error(MENSAJE_SIN_WHISPER)
                transcribir(p, grabacion.muestras, forzado)
            }
        }
    }

    private suspend fun transcribir(puerto: Int, muestras: ShortArray, forzado: Idioma?): ResultadoOido = withContext(Dispatchers.IO) {
        try {
            if (forzado != null) {
                val (texto, _) = pedir(puerto, muestras, forzado.codigo, detectar = false) ?: return@withContext fallo
                return@withContext resultado(texto, forzado)
            }
            if (!idioma.multilingue) {
                val (texto, _) = pedir(puerto, muestras, "es", detectar = false) ?: return@withContext fallo
                return@withContext resultado(texto, null)
            }
            val (texto, nombre) = pedir(puerto, muestras, "auto", detectar = true) ?: return@withContext fallo
            val detectado = idiomaDeWhisper(nombre)?.takeIf { it in idioma.aceptados }
            if (detectado != null) return@withContext resultado(texto, detectado)
            // Idioma raro (portugués por un español mal oído, «unknown»…): otra vez, en el idioma actual.
            val actual = idioma.valor
            val (otra, _) = pedir(puerto, muestras, actual.codigo, detectar = false) ?: return@withContext fallo
            resultado(otra, actual)
        } catch (e: IOException) {
            if (cancelado) ResultadoOido.Silencio else ResultadoOido.Error("Perdí el reconocimiento de voz: ${e.message ?: "sin detalle"}")
        }
    }

    /** Lo que se devuelve cuando el servidor respondió con error (el mensaje lo deja [pedir] en [ultimoFallo]). */
    private val fallo: ResultadoOido get() = ResultadoOido.Error("El reconocimiento de voz falló ($ultimoFallo).")
    @Volatile private var ultimoFallo = 0

    private fun resultado(texto: String, idioma: Idioma?): ResultadoOido {
        servidor.usado()
        return limpiarTranscripcion(texto)?.let { ResultadoOido.Texto(it, idioma) } ?: ResultadoOido.Silencio
    }

    /** Una petición a whisper-server: el texto y, con [detectar], el nombre del idioma que oyó. null si respondió con error. */
    private fun pedir(puerto: Int, muestras: ShortArray, lengua: String, detectar: Boolean): Pair<String, String?>? {
        val cuerpo = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "audio.wav", wav(muestras).toRequestBody("audio/wav".toMediaType()))
            .addFormDataPart("language", lengua)
            .addFormDataPart("response_format", if (detectar) "verbose_json" else "json")
            .apply { if (detectar) addFormDataPart("no_language_probabilities", "true") }
            .addFormDataPart("temperature", "0")
            .addFormDataPart("prompt", "Fénix")
            .build()
        val l = cliente.newCall(Request.Builder().url("http://127.0.0.1:$puerto${servidor.prefijo}/inference").post(cuerpo).build())
        llamada = l
        try {
            return l.execute().use { r ->
                if (r.code != 200) { ultimoFallo = r.code; return null }
                val o = Json.parseToJsonElement(r.body.string()).jsonObject
                (o["text"]?.jsonPrimitive?.content ?: "") to o["language"]?.jsonPrimitive?.content
            }
        } finally {
            llamada = null
        }
    }

    override fun cancelar() {
        cancelado = true
        canal?.close()
        llamada?.cancel()
    }
}
