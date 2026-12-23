package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.llm.MotorNoDisponible
import com.fenixasistente.pc.motor.SinVision
import com.fenixasistente.pc.pantalla.Captura
import com.fenixasistente.pc.pantalla.ModoPantalla
import com.fenixasistente.pc.pantalla.ResultadoCaptura
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class PantallaTest {
    private val foto = ByteArrayOutputStream().also {
        ImageIO.write(BufferedImage(2560, 1440, BufferedImage.TYPE_INT_RGB), "png", it)
    }.toByteArray()

    private fun pregunta(t: String) = JsonObject(mapOf("pregunta" to JsonPrimitive(t)))

    private fun herramienta(
        captura: ResultadoCaptura = ResultadoCaptura.Ok(foto),
        pasos: MutableList<String> = mutableListOf(),
        ver: suspend (String, ByteArray) -> String = { p, _ -> "Dice: hola ($p)" },
        modo: ModoPantalla? = null,
    ) = HerramientaPantalla(
        modo = modo,
        captura = Captura { pasos += "foto"; captura },
        ver = { p, png -> pasos += "ver"; ver(p, png) },
        esconder = { tomar -> pasos += "esconder"; try { tomar() } finally { pasos += "mostrar" } },
    )

    @Test fun atajoReconoceLasFrases() {
        for (f in listOf(
            "¿Qué dice esto?", "qué dice aquí", "¿Qué hay en mi pantalla?", "que hay en la pantalla", "¿Qué ves?",
            "Lee la pantalla", "mira mi pantalla", "Explícame esto", "explícame este error", "¿Qué es esto?",
            "Fénix, ¿qué dice esto?",
        )) {
            assertEquals(f, f, atajoPantalla(f)?.texto("pregunta"))
        }
    }

    @Test fun atajoReconoceFrasesSueltas() {
        // Las que Juan usó y Fénix no entendió (respondió que no podía ver la pantalla).
        for (f in listOf(
            "Mirame pantalla", "Mírame la pantalla", "¿Qué opinas sobre este video?", "mira esto", "Mírame esto",
            "mira la pantalla y dime qué opinas", "¿Qué ves en la pantalla?", "resúmeme esta página",
            "ayúdame con este ejercicio", "¿de qué trata este video?", "tradúceme lo que hay en la pantalla",
            "lee lo que dice la pantalla", "¿Puedes ver mi pantalla?", "ve la pantalla",
        )) {
            assertEquals(f, f, atajoPantalla(f)?.texto("pregunta"))
        }
    }

    @Test fun atajoIgnoraOtrasCosas() {
        for (f in listOf(
            "abre la pantalla de ajustes", "sube el brillo de la pantalla", "apaga la pantalla", "bloquea la pantalla",
            "toma una captura de pantalla", "cambia el fondo de pantalla", "pon el video en pantalla completa",
            "anota este mensaje", "borra este correo", "pon este video de salsa", "busca este video en youtube",
        )) {
            assertNull(f, atajoPantalla(f))
        }
    }

    @Test fun atajoIgnoraOtrasCosasDeAntes() {
        for (f in listOf("¿Qué hora es?", "pon música", "¿qué dice el clima?", "abre la pantalla de ajustes", "esto es todo")) {
            assertNull(f, atajoPantalla(f))
        }
    }

    @Test fun okDevuelveLoQueDiceElModelo() = runBlocking {
        val r = herramienta().ejecutar(pregunta("¿Qué dice esto?"))
        assertEquals(ResultadoHerramienta.Ok("Dice: hola (¿Qué dice esto?)", ajeno = true), r)
    }

    @Test fun alModeloLlegaLaFotoAchicada() = runBlocking {
        var ancho = 0
        herramienta(ver = { _, png -> ancho = ImageIO.read(png.inputStream()).width; "ok" }).ejecutar(pregunta("¿Qué es?"))
        assertEquals(1280, ancho)
    }

    @Test fun escondeMientrasCaptura() = runBlocking {
        val pasos = mutableListOf<String>()
        herramienta(pasos = pasos).ejecutar(pregunta("¿Qué ves?"))
        assertEquals(listOf("esconder", "foto", "mostrar", "ver"), pasos)
    }

    @Test fun negadaExplicaQueHacer() = runBlocking {
        val r = herramienta(ResultadoCaptura.Negada).ejecutar(pregunta("¿Qué ves?"))
        // GNOME recuerda el «No»: el mensaje dice cómo volver a dar permiso.
        assertTrue(r is ResultadoHerramienta.Error && "fish ~/f-nix/pc/permitir-pantalla.fish" in r.mensaje)
    }

    @Test fun falloDiceElMotivo() = runBlocking {
        val r = herramienta(ResultadoCaptura.Fallo("GNOME no respondió a tiempo")).ejecutar(pregunta("¿Qué ves?"))
        assertTrue(r is ResultadoHerramienta.Error && "GNOME no respondió a tiempo" in r.mensaje)
        assertTrue(!(r as ResultadoHerramienta.Error).mensaje.contains(".."))
    }

    @Test fun sinVisionDiceQueFalta() = runBlocking {
        val r = herramienta(ver = { _, _ -> throw SinVision() }).ejecutar(pregunta("¿Qué ves?"))
        assertTrue(r is ResultadoHerramienta.Error && "853 MB" in r.mensaje)
    }

    @Test fun motorCaidoLoDice() = runBlocking {
        val r = herramienta(ver = { _, _ -> throw MotorNoDisponible("se cayó") }).ejecutar(pregunta("¿Qué ves?"))
        assertEquals(ResultadoHerramienta.Error("se cayó"), r)
    }

    @Test fun sinPreguntaUsaUnaPorDefecto() = runBlocking {
        val r = herramienta().ejecutar(JsonObject(emptyMap()))
        assertTrue(r is ResultadoHerramienta.Ok && "pantalla" in r.texto)
    }

    @Test fun respuestaVaciaNoQuedaEnBlanco() = runBlocking {
        val r = herramienta(ver = { _, _ -> "  " }).ejecutar(pregunta("¿Qué ves?"))
        assertTrue(r is ResultadoHerramienta.Ok && r.texto.isNotBlank())
    }

    private fun modo() = ModoPantalla(kotlinx.coroutines.GlobalScope, duracionMs = 60_000)

    @Test fun modoActivoMandaCualquierFrase() {
        val m = modo().apply { activar() }
        assertEquals("¿y ahora?", herramienta(modo = m).atajo("¿y ahora?")?.texto("pregunta"))
        assertEquals("explícame la segunda línea", herramienta(modo = m).atajo("explícame la segunda línea")?.texto("pregunta"))
    }

    @Test fun modoApagadoNoToma() {
        assertNull(herramienta(modo = modo()).atajo("¿y ahora?"))
    }

    @Test fun modoActivoIgnoraVacio() {
        val m = modo().apply { activar() }
        assertNull(herramienta(modo = m).atajo("   "))
    }

    @Test fun respuestaBuenaActivaElModo() = runBlocking {
        val m = modo()
        herramienta(modo = m).ejecutar(pregunta("¿Qué dice esto?"))
        assertTrue(m.activo.value)
    }

    @Test fun errorApagaElModo() = runBlocking {
        for (h in listOf(
            herramienta(ResultadoCaptura.Negada, modo = modo().apply { activar() }),
            herramienta(ResultadoCaptura.Fallo("x"), modo = modo().apply { activar() }),
            herramienta(ver = { _, _ -> throw SinVision() }, modo = modo().apply { activar() }),
        )) {
            h.ejecutar(pregunta("¿y ahora?"))
        }
        val m = modo().apply { activar() }
        herramienta(ResultadoCaptura.Negada, modo = m).ejecutar(pregunta("¿y ahora?"))
        assertTrue(!m.activo.value)
        val m2 = modo().apply { activar() }
        herramienta(ver = { _, _ -> throw SinVision() }, modo = m2).ejecutar(pregunta("¿y ahora?"))
        assertTrue(!m2.activo.value)
    }
}
