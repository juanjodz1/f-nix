package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumenTest {
    private val sink = "@DEFAULT_AUDIO_SINK@"
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test fun parsea() {
        assertEquals(45 to true, parsearVolumen("Volume: 0.45 [MUTED]"))
        assertEquals(100 to false, parsearVolumen("Volume: 1.00"))
        assertNull(parsearVolumen("basura"))
    }

    @Test fun atajos() {
        assertEquals("subir", atajoVolumen("sube el volumen")!!.texto("accion"))
        assertEquals("subir", atajoVolumen("Fénix, súbele al volumen")!!.texto("accion"))
        assertEquals("bajar", atajoVolumen("bájale al volumen")!!.texto("accion"))
        assertEquals("silenciar", atajoVolumen("silencia")!!.texto("accion"))
        assertEquals("activar", atajoVolumen("activa el sonido")!!.texto("accion"))
        assertEquals("fijar" to "30", atajoVolumen("pon el volumen en 30")!!.let { it.texto("accion") to it.texto("nivel") })
        assertEquals("fijar" to "70", atajoVolumen("volumen al 70%")!!.let { it.texto("accion") to it.texto("nivel") })
        assertNull(atajoVolumen("¿qué es el volumen de un cubo?"))
        assertNull(atajoVolumen("sube el volumen de la música y abre spotify por favor ahora mismo"))
    }

    @Test fun volumenNuncaPasaDeCien() = runBlocking {
        val c = ComandosFalsos(mapOf("wpctl get-volume $sink" to ok("Volume: 1.00")))
        HerramientaVolumen(c).ejecutar(args("accion" to "fijar", "nivel" to "150"))
        assertTrue(c.llamadas.toString(), c.llamadas.any { it == listOf("wpctl", "set-volume", "-l", "1.0", sink, "1.00") })
        HerramientaVolumen(c).ejecutar(args("accion" to "subir"))
        assertTrue(c.llamadas.toString(), c.llamadas.any { it == listOf("wpctl", "set-volume", "-l", "1.0", sink, "10%+") })
    }

    @Test fun subirDiceElNivelNuevo() = runBlocking {
        val c = ComandosFalsos(mapOf(
            "wpctl set-volume -l 1.0 $sink 10%+" to ok(), "wpctl set-mute $sink 0" to ok(),
            "wpctl get-volume $sink" to ok("Volume: 0.60"),
        ))
        assertEquals(ResultadoHerramienta.Ok("Volumen al 60 %."), HerramientaVolumen(c).ejecutar(args("accion" to "subir")))
    }

    @Test fun silenciarYConsultar() = runBlocking {
        val c = ComandosFalsos(mapOf("wpctl set-mute $sink 1" to ok(), "wpctl get-volume $sink" to ok("Volume: 0.30 [MUTED]")))
        assertEquals(ResultadoHerramienta.Ok("Silenciado."), HerramientaVolumen(c).ejecutar(args("accion" to "silenciar")))
        assertEquals(ResultadoHerramienta.Ok("El volumen está al 30 %, silenciado."),
            HerramientaVolumen(c).ejecutar(args("accion" to "consultar")))
    }

    @Test fun sinWpctlDiceQueFalta() = runBlocking {
        val r = HerramientaVolumen(ComandosFalsos()).ejecutar(args("accion" to "subir"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Error && r.mensaje.contains("PipeWire"))
    }

    /** «Súbele 20» es subir 20 puntos, no poner el volumen en 20 %. */
    @Test fun subirOBajarUnaCantidad() = runBlocking {
        fun par(t: String) = atajoVolumen(t)!!.let { it.texto("accion") to (it.texto("cantidad") ?: it.texto("nivel")) }
        assertEquals("subir" to "20", par("súbele 20 al volumen"))
        assertEquals("bajar" to "15", par("baja el volumen 15"))
        assertEquals("fijar" to "80", par("sube el volumen al 80"))
        assertEquals("fijar" to "30", par("pon el volumen en 30"))
        val c = ComandosFalsos(mapOf("wpctl get-volume $sink" to ok("Volume: 0.80")))
        HerramientaVolumen(c).ejecutar(args("accion" to "subir", "cantidad" to "20"))
        assertTrue(c.llamadas.toString(), c.llamadas.any { it == listOf("wpctl", "set-volume", "-l", "1.0", sink, "20%+") })
        HerramientaVolumen(c).ejecutar(args("accion" to "bajar", "cantidad" to "500"))
        assertTrue(c.llamadas.toString(), c.llamadas.any { it == listOf("wpctl", "set-volume", "-l", "1.0", sink, "100%-") })
    }
}
