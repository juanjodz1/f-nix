package com.jarvis.movil.asistente

import com.jarvis.movil.llm.LlamaNativo
import com.jarvis.movil.llm.ModeloInfo
import com.jarvis.movil.llm.MotorLlama
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * El asistente completo con el modelo real en el PC (ver LlamaNativoIntegracionTest para las variables).
 * Comprueba que la gramática es válida para llama.cpp y que el modelo elige la herramienta correcta.
 */
class AsistenteIntegracionTest {
    private val modelo = System.getenv("JARVIS_MODELO")

    private fun asistente(vararg h: HerramientaFalsa): Asistente {
        assumeTrue(!modelo.isNullOrEmpty() && System.getProperty("jarvis.libHost") != null)
        val motor = MotorLlama(LlamaNativo, { File(modelo!!) }, { ModeloInfo("m", "m", "m", "", 0, "") }, kotlinx.coroutines.GlobalScope)
        return Asistente(motor, h.toList(), memoria = { emptyList() }, hayInternet = { true })
    }

    private val herramientas = arrayOf(
        HerramientaFalsa("calcular", mapOf("expresion" to "operación matemática"),
            resultado = com.jarvis.movil.herramientas.ResultadoHerramienta.Ok("15 por 23 es 345."),
            ejemplos = listOf("¿Cuánto es 12 por 7?" to """{"expresion": "12*7"}""")),
        HerramientaFalsa("linterna", mapOf("encender" to "si o no"),
            resultado = com.jarvis.movil.herramientas.ResultadoHerramienta.Ok("Linterna encendida."),
            ejemplos = listOf("Apaga la linterna" to """{"encender": "no"}""")),
        HerramientaFalsa("recordatorio", mapOf("mensaje" to "qué recordar", "minutos" to "dentro de cuántos minutos", "hora" to "a qué hora, HH:mm"), setOf("minutos", "hora"),
            resultado = com.jarvis.movil.herramientas.ResultadoHerramienta.Ok("Te lo recuerdo a las 15:25."),
            ejemplos = listOf("Recuérdame a las 5 de la tarde llamar a mamá" to """{"mensaje": "llamar a mamá", "hora": "17:00"}""")),
        HerramientaFalsa("anotar", mapOf("texto" to "lo que hay que anotar"),
            resultado = com.jarvis.movil.herramientas.ResultadoHerramienta.Ok("Anotado."),
            ejemplos = listOf("Anota que debo comprar pan" to """{"texto": "comprar pan"}""")),
    )

    private fun usada(pregunta: String): Pair<String?, String> = runBlocking {
        val ev = asistente(*herramientas).turno(pregunta).toList()
        val h = ev.filterIsInstance<EventoTurno.UsandoHerramienta>().firstOrNull()?.nombre
        val t = ev.filterIsInstance<EventoTurno.Fragmento>().joinToString("") { it.texto }
        println("«$pregunta» → herramienta=$h · respuesta=«$t»")
        h to t
    }

    @Test fun preguntaLibreRespondeConTexto() { val (h, t) = usada("¿Quién eres?"); assertEquals(null, h); assertTrue(t.isNotBlank()) }
    @Test fun horaSeRespondeSinHerramienta() { val (h, t) = usada("¿Qué hora es?"); assertEquals(null, h); assertTrue(t.isNotBlank()) }
    @Test fun anotarUsaAnotar() { assertEquals("anotar", usada("Anota que mañana tengo médico").first) }
    @Test fun linternaNoRepiteMarcas() { assertTrue(!usada("Prende la linterna").second.contains("CONTENIDO")) }
    @Test fun cuentaUsaCalcular() { assertEquals("calcular", usada("¿Cuánto es 15 por 23?").first) }
    @Test fun linternaUsaLinterna() { assertEquals("linterna", usada("Enciende la linterna").first) }
    @Test fun recordatorioUsaRecordatorio() { assertEquals("recordatorio", usada("Recuérdame en 10 minutos sacar la ropa").first) }
}
