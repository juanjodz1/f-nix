package com.fenixasistente.app.asistente

import com.fenixasistente.app.llm.LlamaNativo
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.MotorLlama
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
    companion object {
        private val modelo = System.getenv("FENIX_MODELO")
        // Un solo motor para todas las pruebas: cargar el modelo varias veces agota la memoria.
        private val motor by lazy {
            MotorLlama(LlamaNativo, { File(modelo!!) }, { ModeloInfo("m", "m", "m", "", 0, "") }, kotlinx.coroutines.GlobalScope)
        }
    }

    private fun asistente(vararg h: com.fenixasistente.app.herramientas.Herramienta): Asistente {
        assumeTrue(!modelo.isNullOrEmpty() && System.getProperty("fenix.libHost") != null)
        return Asistente(motor, h.toList(), memoria = { emptyList() }, hayInternet = { true },
            nombreUsuario = { System.getenv("FENIX_NOMBRE").orEmpty() })
    }

    /** La herramienta real (nombre, descripción, ejemplos, atajo) sin efectos: devuelve [r]. */
    private class ComoFalsa(real: com.fenixasistente.app.herramientas.Herramienta, private val r: com.fenixasistente.app.herramientas.ResultadoHerramienta) :
        com.fenixasistente.app.herramientas.Herramienta by real {
        override suspend fun ejecutar(args: kotlinx.serialization.json.JsonObject) = r
    }

    private val lectorFalso = com.fenixasistente.app.herramientas.LectorContactos {
        listOf(com.fenixasistente.app.herramientas.Contacto("Pedro Gómez", "3001112233"),
            com.fenixasistente.app.herramientas.Contacto("Mamá", "3004445566"))
    }
    private val accionesFalsas = object : com.fenixasistente.app.herramientas.AccionesComunicacion {
        override fun llamar(numero: String) = "Llamando."
        override fun abrirSms(numero: String, mensaje: String) = "sms"
        override fun abrirWhatsapp(numero: String, mensaje: String) = "wa"
    }

    private val herramientas = arrayOf<com.fenixasistente.app.herramientas.Herramienta>(
        com.fenixasistente.app.herramientas.HerramientaCalcular(),
        HerramientaFalsa("abrir_app", mapOf("nombre" to "nombre de la app"),
            resultado = com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("Abriendo WhatsApp."),
            ejemplos = listOf("Abre YouTube" to """{"nombre": "YouTube"}"""),
            conAtajo = { t -> com.fenixasistente.app.herramientas.atajoAbrirApp(t)?.let { kotlinx.serialization.json.JsonObject(mapOf("nombre" to kotlinx.serialization.json.JsonPrimitive(it))) } }),
        HerramientaFalsa("linterna", mapOf("encender" to "si o no"),
            resultado = com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("Linterna encendida."),
            ejemplos = listOf("Apaga la linterna" to """{"encender": "no"}"""),
            conAtajo = { t -> com.fenixasistente.app.herramientas.HerramientaLinterna.argsAtajo(t) }),
        com.fenixasistente.app.herramientas.HerramientaRecordatorio(com.fenixasistente.app.herramientas.RecordatorioDaoFalso(), { true }),
        com.fenixasistente.app.herramientas.HerramientaVerRecordatorios(com.fenixasistente.app.herramientas.RecordatorioDaoFalso()),
        ComoFalsa(com.fenixasistente.app.herramientas.HerramientaAlarma(android.content.ContextWrapper(null)),
            com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("Alarma puesta.")),
        com.fenixasistente.app.herramientas.HerramientaLlamar(lectorFalso, accionesFalsas),
        com.fenixasistente.app.herramientas.HerramientaSms(lectorFalso, accionesFalsas),
        com.fenixasistente.app.herramientas.HerramientaWhatsapp(lectorFalso, accionesFalsas),
        ComoFalsa(com.fenixasistente.app.herramientas.HerramientaClima(com.fenixasistente.app.herramientas.ClienteRed(), { "Cali" }),
            com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("En Cali: nublado, 24 grados.")),
        ComoFalsa(com.fenixasistente.app.herramientas.HerramientaNoticias(com.fenixasistente.app.herramientas.ClienteRed()),
            com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("Titular uno\nTitular dos", externo = true)),
        HerramientaFalsa("anotar", mapOf("texto" to "lo que hay que anotar"),
            resultado = com.fenixasistente.app.herramientas.ResultadoHerramienta.Ok("Anotado."),
            ejemplos = listOf("Anota que debo comprar pan" to """{"texto": "comprar pan"}""")),
        com.fenixasistente.app.herramientas.HerramientaLeerNotas(com.fenixasistente.app.herramientas.NotaDaoFalso()),
        com.fenixasistente.app.herramientas.HerramientaBorrarNota(com.fenixasistente.app.herramientas.NotaDaoFalso()),
        com.fenixasistente.app.herramientas.HerramientaRecordarDato(com.fenixasistente.app.herramientas.DatoDaoFalso()),
        com.fenixasistente.app.herramientas.HerramientaQueSabes(com.fenixasistente.app.herramientas.DatoDaoFalso()),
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
    @Test fun porcentajeUsaCalcularYAcierta() { assertTrue(usada("¿Cuánto es el 20 por ciento de 150?").second.contains("30")) }
    @Test fun abrirUsaAbrirApp() { assertEquals("abrir_app", usada("¿Puedes abrir YouTube?").first) }   // con «?» no hay atajo: decide el modelo
    @Test fun anotarUsaAnotar() { assertEquals("anotar", usada("Anota que mañana tengo médico").first) }
    @Test fun linternaNoRepiteMarcas() { assertTrue(!usada("Prende la linterna").second.contains("CONTENIDO")) }
    @Test fun cuentaUsaCalcular() { assertEquals("calcular", usada("¿Cuánto es 15 por 23?").first) }
    @Test fun linternaUsaLinterna() { assertEquals("linterna", usada("Enciende la linterna").first) }
    @Test fun alarmaUsaAlarma() { assertEquals("alarma", usada("Pon una alarma a las 6 y media de la mañana").first) }
    @Test fun verRecordatoriosConAtajo() { assertEquals("ver_recordatorios", usada("¿Qué recordatorios tengo?").first) }
    @Test fun llamarConAtajo() { assertEquals("llamar", usada("Llama a Pedro").first) }
    @Test fun whatsappUsaWhatsapp() { assertEquals("whatsapp", usada("Escríbele por WhatsApp a Pedro que ya voy").first) }
    @Test fun smsUsaSms() { assertEquals("enviar_sms", usada("Mándale un mensaje de texto a Pedro que diga hola").first) }
    @Test fun climaUsaClima() { assertEquals("clima", usada("¿Qué clima hace en Bogotá?").first) }
    @Test fun noticiasUsaNoticias() { assertEquals("noticias", usada("Dame las noticias de hoy").first) }

    @Test fun recordatorioOtroDia() {
        val (h, r) = usada("Recuérdame pasado mañana a las 9 de la mañana pagar el agua")
        assertEquals("recordatorio", h)
        assertTrue(r, r.startsWith("Te lo recuerdo el ") && r.contains("9:00 de la mañana"))
    }
    @Test fun recordatorioUsaRecordatorio() { assertEquals("recordatorio", usada("Recuérdame en 10 minutos sacar la ropa").first) }

    @Test
    fun secuenciaDeJuanEnLaMismaConversacion() = runBlocking {
        val a = asistente(*herramientas)
        val usadas = mutableListOf<String?>()
        for (frase in listOf("Enciende la linterna", "Apaga la linterna", "Abre la cámara", "Abre WhatsApp")) {
            val ev = a.turno(frase).toList()
            val h = ev.filterIsInstance<EventoTurno.UsandoHerramienta>().firstOrNull()?.nombre
            println("[secuencia] «$frase» → herramienta=$h · «${ev.filterIsInstance<EventoTurno.Fragmento>().joinToString("") { it.texto }}»")
            usadas += h
        }
        assertEquals(listOf("linterna", "linterna", "abrir_app", "abrir_app"), usadas)
    }

    /** Frases que no encajan en ningún atajo: las decide el modelo. */
    @Test
    fun notasYMemoriaSinAtajo() {
        val casos = listOf(
            "¿Me puedes leer lo que tengo anotado?" to "leer_notas",
            "Quiero que sepas que mi equipo es el América" to "recordar_dato",
            "¿Te acuerdas de cuál es mi equipo?" to "que_sabes",
        )
        val fallos = casos.mapNotNull { (frase, esperada) ->
            val (h, t) = usada(frase)
            println("[sin atajo] «$frase» → $h · «$t»")
            if (h != esperada) "$frase → $h (esperaba $esperada)" else null
        }
        assertTrue(fallos.joinToString("; "), fallos.isEmpty())
    }
}
