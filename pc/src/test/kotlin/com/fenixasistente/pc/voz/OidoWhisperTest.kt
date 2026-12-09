package com.fenixasistente.pc.voz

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
    private val cuerpos = mutableListOf<String>()

    init {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> { cuerpos += request.body.readUtf8(); MockResponse().setBody(respuesta) }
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

    private fun servidor() = ServidorLocal("whisper", { _ ->
        object : ProcesoServidor {
            override val vivo = true
            override val puerto = web.port
            override fun detener() {}
        }
    }, OkHttpClient(), GlobalScope, sondeoMs = 10)

    private fun oido(m: Microfono) = OidoWhisper(m, servidor(), OkHttpClient())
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
