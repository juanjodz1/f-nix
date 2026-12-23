package com.fenixasistente.pc.voz

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.pc.motor.ProcesoServidor
import com.fenixasistente.pc.motor.ServidorLocal
import com.fenixasistente.pc.sistema.CanalAudio
import com.fenixasistente.pc.sistema.Microfono
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OidoWhisperTest {
    private val web = MockWebServer()
    private var respuesta = "{\"text\":\" Sube el volumen.\"}"
    /** Respuestas en orden para las primeras peticiones; después, [respuesta]. */
    private val respuestas = ArrayDeque<String>()
    private val cuerpos = mutableListOf<String>()
    private val rutas = java.util.Collections.synchronizedList(mutableListOf<String?>())

    init {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path.also { rutas += it }) {
                "/health", "/secreto/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> { cuerpos += request.body.readUtf8(); MockResponse().setBody(respuestas.removeFirstOrNull() ?: respuesta) }
            }
        }
    }

    @After fun cerrar() = web.shutdown()

    private class Canal(private val fuente: FuenteFalsa, private val tiempoReal: Boolean) : CanalAudio {
        @Volatile var cerrado = false
        override suspend fun leer(buffer: ShortArray): Int {
            if (cerrado) return -1
            if (tiempoReal) delay(30)
            return fuente.leer(buffer)
        }
        override fun close() { cerrado = true }
    }

    private val canales = mutableListOf<Canal>()
    private fun microfono(audio: ShortArray, alFinal: Int = 0, tiempoReal: Boolean = false) =
        Microfono { Canal(FuenteFalsa(audio, alFinal), tiempoReal).also { canales += it } }

    private fun servidor(prefijo: String = "") = ServidorLocal("whisper", { _ ->
        object : ProcesoServidor {
            override val vivo = true
            override val puerto = web.port
            override fun detener() {}
        }
    }, OkHttpClient(), GlobalScope, sondeoMs = 10, prefijo = prefijo)

    private fun oido(m: Microfono, idioma: IdiomaActual = IdiomaActual(), prefijo: String = "") =
        OidoWhisper(m, servidor(prefijo), OkHttpClient(), idioma)

    @Test fun conPrefijoTodoVaBajoLaRutaSecreta() = runBlocking {
        assertEquals(ResultadoOido.Texto("Sube el volumen."), oido(microfono(frase), prefijo = "/secreto").escuchar(5000))
        assertEquals(listOf("/secreto/health", "/secreto/inference"), rutas.toList())
    }
    private fun todos(i: Idioma = Idioma.ES) = IdiomaActual(Idioma.entries.toSet()).apply { valor = i }

    /** El valor de un campo del formulario multipart. */
    private fun campo(cuerpo: String, nombre: String): String? =
        Regex("name=\"$nombre\"[^\r]*\r\n(?:[^\r]+\r\n)*\r\n([^\r]*)\r\n").find(cuerpo)?.groupValues?.get(1)

    @Test fun idiomaDeWhisperReconoceNombres() {
        assertEquals(Idioma.EN, idiomaDeWhisper("english"))
        assertEquals(Idioma.FR, idiomaDeWhisper("French"))
        assertEquals(Idioma.IT, idiomaDeWhisper("it"))
        assertNull(idiomaDeWhisper("unknown"))
        assertNull(idiomaDeWhisper(null))
        assertNull(idiomaDeWhisper("portuguese"))
    }

    @Test fun multilingueMandaAutoYVerbose() = runBlocking {
        respuesta = "{\"text\":\" Hello there friend\",\"language\":\"english\"}"
        assertEquals(ResultadoOido.Texto("Hello there friend", Idioma.EN), oido(microfono(frase), todos()).escuchar(5000))
        val c = cuerpos.single()
        assertEquals("auto", campo(c, "language"))
        assertEquals("verbose_json", campo(c, "response_format"))
        assertEquals("true", campo(c, "no_language_probabilities"))
    }

    /** Para la respuesta a una pregunta: un «sí» corto no debe salir «See» por adivinar el idioma. */
    @Test fun escucharEnFuerzaElIdioma() = runBlocking {
        respuesta = "{\"text\":\" Sí.\"}"
        assertEquals(ResultadoOido.Texto("Sí.", Idioma.ES), oido(microfono(frase), todos(Idioma.EN)).escucharEn(5000, Idioma.ES))
        assertEquals("es", campo(cuerpos.single(), "language"))
    }

    @Test fun idiomaFueraDeLosCuatroVuelveATranscribir() = runBlocking {
        respuestas += "{\"text\":\" ola que tal\",\"language\":\"portuguese\"}"
        respuesta = "{\"text\":\" hola qué tal\"}"
        assertEquals(ResultadoOido.Texto("hola qué tal", Idioma.ES), oido(microfono(frase), todos()).escuchar(5000))
        assertEquals(2, cuerpos.size)
        assertEquals("es", campo(cuerpos[1], "language"))
    }

    @Test fun idiomaRaroSeQuedaElActual() = runBlocking {
        respuestas += "{\"text\":\" bonjour à tous\",\"language\":\"unknown\"}"
        respuesta = "{\"text\":\" bonjour à tous\"}"
        assertEquals(ResultadoOido.Texto("bonjour à tous", Idioma.FR), oido(microfono(frase), todos(Idioma.FR)).escuchar(5000))
        assertEquals("fr", campo(cuerpos[1], "language"))
    }

    @Test fun androidYMonolingueSiguenIgual() = runBlocking {
        val r = oido(microfono(frase)).escuchar(5000) as ResultadoOido.Texto
        assertNull(r.idioma)
        assertEquals("es", campo(cuerpos.single(), "language"))
        assertEquals("json", campo(cuerpos.single(), "response_format"))
    }

    @Test fun alucinacionesEnOtrosIdiomasSonSilencio() {
        for (t in listOf("Thank you.", "Thanks for watching!", "Thank you for watching.", "Merci.", "Merci d'avoir regardé !",
            "Sous-titres réalisés par la communauté d'Amara.org", "Grazie.", "Grazie per la visione!",
            "Sottotitoli creati dalla comunità Amara.org", "Bye.", "Au revoir.")) assertNull(t, limpiarTranscripcion(t))
        assertEquals("Thank you, now open Firefox.", limpiarTranscripcion("Thank you, now open Firefox."))
    }
    private val frase get() = silencio(0.3) + seno(1.0) + silencio(2.0)

    @Test fun transcribeLaFrase() = runBlocking {
        assertEquals(ResultadoOido.Texto("Sube el volumen."), oido(microfono(frase)).escuchar(5000))
        assertTrue(cuerpos.single().contains("name=\"language\""))
        assertTrue(cuerpos.single().contains("\r\n\r\nes\r\n"))
        assertTrue(canales.single().cerrado)
    }

    @Test fun alucinacionesSonSilencio() = runBlocking {
        for (t in listOf(" Gracias por ver el video.", "[Música]", " Subtítulos realizados por la comunidad de Amara.org", "  ")) {
            respuesta = "{\"text\":\"$t\"}"
            assertEquals(t, ResultadoOido.Silencio, oido(microfono(frase)).escuchar(5000))
        }
    }

    @Test fun variantesDeAlucinacionesSonSilencio() {
        for (t in listOf(
            "Subtítulos por la comunidad de Amara.org", "Subtitulado por la comunidad de Amara.org",
            "¡Gracias por ver! Suscríbete", "Muchas gracias.", "Gracias por ver el video, hasta la próxima",
            "Fénix.", " fénix ", "Subtítulos en español",
        )) assertNull(t, limpiarTranscripcion(t))
        // Una orden de verdad que nombra a Fénix o da las gracias pasa.
        assertEquals("Fénix, sube el volumen.", limpiarTranscripcion("Fénix, sube el volumen."))
        assertEquals("Gracias, ahora abre Firefox.", limpiarTranscripcion("Gracias, ahora abre Firefox."))
    }

    @Test fun limpiaLaTranscripcion() {
        assertEquals("Abre Firefox.", limpiarTranscripcion("  Abre Firefox. "))
        assertEquals("Pon música", limpiarTranscripcion("[Música] Pon música"))
        assertNull(limpiarTranscripcion(" ¡Gracias! "))
        assertNull(limpiarTranscripcion("..."))
        assertNull(limpiarTranscripcion("(aplausos)"))
    }

    @Test fun nadieHablaEsSilencio() = runBlocking {
        assertEquals(ResultadoOido.Silencio, oido(microfono(silencio(3.0))).escuchar(500))
        assertTrue(cuerpos.isEmpty())
    }

    @Test fun microfonoMudoDiceQuePasa() = runBlocking {
        val mudo = CanalMudo()
        val r = kotlinx.coroutines.withTimeout(10_000) { oido(Microfono { mudo }).escuchar(1000) }
        assertEquals(ResultadoOido.Error(MENSAJE_SIN_MICROFONO), r)
        assertTrue(mudo.cerrado)
    }

    @Test fun sinMicrofonoDiceQuePasa() = runBlocking {
        assertEquals(ResultadoOido.Error(MENSAJE_SIN_MICROFONO), oido(Microfono { null }).escuchar(1000))
    }

    @Test fun cancelarCierraElMicrofono() = runBlocking {
        val o = oido(microfono(ShortArray(0), alFinal = 0, tiempoReal = true))
        val r = async { o.escuchar(60_000) }
        delay(300)
        o.cancelar()
        assertEquals(ResultadoOido.Silencio, r.await())
        assertTrue(canales.single().cerrado)
        assertFalse(cuerpos.isNotEmpty())
    }
}
