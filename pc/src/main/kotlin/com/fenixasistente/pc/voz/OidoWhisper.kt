package com.fenixasistente.pc.voz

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
    // whisper recibe «Fénix» como pista: con casi silencio devuelve solo eso.
    "fenix",
)

/** Rasgos de los créditos de video que whisper inventa con ruido, en cualquiera de sus variantes. */
private fun pareceCreditos(n: String): Boolean =
    "amara" in n || "suscrib" in n || n.startsWith("gracias por ver") || n.startsWith("subtitul")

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

/**
 * [Oido] del PC: graba una frase del micrófono (corta sola cuando dejas de hablar) y la pasa a whisper-server.
 * El servidor arranca a la vez que la grabación, así la carga ocurre mientras hablas.
 */
class OidoWhisper(
    private val microfono: Microfono,
    private val servidor: ServidorLocal,
    cliente: OkHttpClient,
) : Oido {
    private val cliente = cliente.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    @Volatile private var canal: CanalAudio? = null
    @Volatile private var llamada: Call? = null
    @Volatile private var cancelado = false

    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = coroutineScope {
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
                transcribir(p, grabacion.muestras)
            }
        }
    }

    private suspend fun transcribir(puerto: Int, muestras: ShortArray): ResultadoOido = withContext(Dispatchers.IO) {
        val cuerpo = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "audio.wav", wav(muestras).toRequestBody("audio/wav".toMediaType()))
            .addFormDataPart("language", "es")
            .addFormDataPart("response_format", "json")
            .addFormDataPart("temperature", "0")
            .addFormDataPart("prompt", "Fénix")
            .build()
        val l = cliente.newCall(Request.Builder().url("http://127.0.0.1:$puerto/inference").post(cuerpo).build())
        llamada = l
        try {
            val texto = l.execute().use { r ->
                if (r.code != 200) return@withContext ResultadoOido.Error("El reconocimiento de voz falló (${r.code}).")
                Json.parseToJsonElement(r.body.string()).jsonObject["text"]?.jsonPrimitive?.content ?: ""
            }
            servidor.usado()
            limpiarTranscripcion(texto)?.let { ResultadoOido.Texto(it) } ?: ResultadoOido.Silencio
        } catch (e: IOException) {
            if (cancelado) ResultadoOido.Silencio else ResultadoOido.Error("Perdí el reconocimiento de voz: ${e.message ?: "sin detalle"}")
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
