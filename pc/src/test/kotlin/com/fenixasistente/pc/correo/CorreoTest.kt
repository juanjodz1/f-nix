package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.Salida
import com.fenixasistente.pc.sistema.ok
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CorreoTest {
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private fun idioma(i: Idioma = Idioma.ES) = IdiomaActual(Idioma.entries.toSet()).also { it.valor = i }

    private class CarteroFalso(val error: Exception? = null) : Cartero {
        val enviados = mutableListOf<Pair<Cuenta, Borrador>>()
        override fun enviar(cuenta: Cuenta, borrador: Borrador) {
            error?.let { throw it }
            enviados += cuenta to borrador
        }
    }

    private class LlaveroFalso(val secretos: Map<String, String>) : Llavero {
        override suspend fun leer(servicio: String) = secretos[servicio]
    }

    private val conCuenta = LlaveroFalso(mapOf(GMAIL_CUENTA to "yo@gmail.com", GMAIL_CLAVE to "abcd efgh ijkl mnop"))

    private fun herramienta(cartero: Cartero = CarteroFalso(), llavero: Llavero = conCuenta,
                            datos: List<String> = emptyList(), i: Idioma = Idioma.ES) =
        HerramientaEscribirCorreo(llavero, cartero, { datos }, idioma(i))

    private val enfermo = arrayOf("asunto" to "No podré ir hoy", "cuerpo" to "Hola, hoy estoy enfermo y no podré ir al trabajo.")

    // ---------- Atajo: frases de correo que no pasan por la decisión del modelo ----------

    private fun atajo(t: String, i: Idioma = Idioma.ES) = atajoCorreo(t, i)?.let { it["para"]?.toString()?.trim('"') to it["idea"]?.toString()?.trim('"') }

    @Test fun atajoEnEspanol() {
        assertEquals("yo" to "hola", atajo("Mándame un correo a mí mismo diciendo hola"))
        assertEquals("yo" to "hola, ¿cómo estás?", atajo("Mándame un correo a mí mismo diciendo hola, ¿cómo estás?"))
        assertEquals("yo" to "hola", atajo("Escríbeme un correo diciendo hola"))
        assertEquals("yo" to "hola", atajo("Fénix, envíame un email diciendo hola"))
        assertEquals("mi jefe" to "hoy no puedo ir porque estoy enfermo",
            atajo("Escríbele un correo a mi jefe diciendo que hoy no puedo ir porque estoy enfermo"))
        assertEquals("mi jefe" to "hoy no puedo ir", atajo("escríbele a mi jefe un correo que diga que hoy no puedo ir"))
        assertEquals("ana@x.co" to "llego tarde", atajo("manda un correo a ana@x.co diciendo que llego tarde"))
        assertEquals("mi jefe" to "estoy enfermo", atajo("mándale un mail a mi jefe para decirle que estoy enfermo"))
    }

    @Test fun atajoEnOtrosIdiomas() {
        assertEquals("yo" to "hello", atajo("Send me an email saying hello", Idioma.EN))
        assertEquals("my boss" to "I'm sick", atajo("send an email to my boss saying that I'm sick", Idioma.EN))
        assertEquals("yo" to "bonjour", atajo("envoie-moi un mail disant bonjour", Idioma.FR))
        assertEquals("mon chef" to "je suis malade", atajo("envoie un mail à mon chef pour dire que je suis malade", Idioma.FR))
        assertEquals("yo" to "ciao", atajo("mandami una email dicendo ciao", Idioma.IT))
        assertEquals("mio capo" to "sono malato", atajo("manda una mail al mio capo dicendo che sono malato", Idioma.IT))
    }

    @Test fun atajoNoTomaOtrasCosas() {
        for (f in listOf("anota que debo mandar un correo", "¿tengo correos nuevos?", "abre el correo", "mándame la ubicación",
            "escribe una nota diciendo hola")) assertNull(f, atajoCorreo(f, Idioma.ES))
    }

    @Test fun aMiUsaMiPropiaDireccion() = runBlocking {
        val r = herramienta().ejecutar(args("para" to "yo", "idea" to "hola"))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.resumen, accion.resumen.startsWith("Para: yo@gmail.com"))
        assertFalse("su propia dirección no es nueva", accion.resumen.contains("Dirección nueva"))
    }

    @Test fun conIdeaLoRedactaElModelo() = runBlocking {
        var pedido: String? = null
        val h = HerramientaEscribirCorreo(conCuenta, CarteroFalso(), { emptyList() }, idioma(),
            redactar = { idea, _ -> pedido = idea; "Asunto: Saludo\n\nHola,\n\n¿Cómo estás?\n\nUn abrazo." })
        val accion = (h.ejecutar(args("para" to "yo", "idea" to "hola, ¿cómo estás?")) as ResultadoHerramienta.Confirmar).accion
        assertEquals("hola, ¿cómo estás?", pedido)
        assertTrue(accion.resumen, accion.resumen.contains("Asunto: Saludo"))
        assertTrue(accion.resumen, accion.resumen.contains("¿Cómo estás?\n\nUn abrazo."))
    }

    @Test fun siElModeloFallaVaLaIdeaTalCual() = runBlocking {
        val h = HerramientaEscribirCorreo(conCuenta, CarteroFalso(), { emptyList() }, idioma(),
            redactar = { _, _ -> throw IllegalStateException("sin modelo") })
        val accion = (h.ejecutar(args("para" to "yo", "idea" to "hola, ¿cómo estás?")) as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.resumen, accion.resumen.contains("Hola, ¿cómo estás?"))
    }

    @Test fun leeLaRedaccionDelModelo() {
        assertEquals("Saludo" to "Hola.\n\nChao.", partirRedaccion("Asunto: Saludo\n\nHola.\n\nChao."))
        assertEquals("Sick" to "I'm sick.", partirRedaccion("Subject: Sick\nI'm sick."))
        assertNull(partirRedaccion("Hola sin asunto"))
        assertNull(partirRedaccion("Asunto: solo asunto"))
    }

    // ---------- Llavero ----------

    @Test fun llaveroLeeConSecretTool() = runBlocking {
        val c = ComandosFalsos(mapOf("secret-tool lookup aplicacion fenix servicio gmail-clave" to ok("  la-clave \n")))
        assertEquals("la-clave", LlaveroGnome(c).leer(GMAIL_CLAVE))
    }

    @Test fun llaveroSinSecretoDaNull() = runBlocking {
        val c = ComandosFalsos(mapOf("secret-tool lookup aplicacion fenix servicio gmail-clave" to Salida(1, "")))
        assertNull(LlaveroGnome(c).leer(GMAIL_CLAVE))
        assertNull(LlaveroGnome(ComandosFalsos()).leer(GMAIL_CLAVE)) // sin secret-tool instalado
    }

    @Test fun laCuentaNoMuestraLaClave() {
        assertFalse(Cuenta("yo@gmail.com", "secreta123").toString().contains("secreta123"))
    }

    // ---------- Escribir correo ----------

    @Test fun redactaYEsperaElSiAntesDeEnviar() = runBlocking {
        val cartero = CarteroFalso()
        val r = herramienta(cartero).ejecutar(args("para" to "jefe@empresa.com", *enfermo))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.resumen.contains("jefe@empresa.com"))
        assertTrue(accion.resumen.contains("No podré ir hoy"))
        assertTrue(accion.resumen.contains("hoy estoy enfermo"))
        assertTrue(accion.lectura, accion.lectura.contains("jefe arroba empresa punto com"))
        assertTrue(accion.lectura, accion.lectura.contains("¿Lo envío?"))
        assertTrue("nada se envía antes del sí", cartero.enviados.isEmpty())

        val dicho = accion.ejecutar()
        assertEquals(1, cartero.enviados.size)
        val (cuenta, b) = cartero.enviados.single()
        assertEquals(Cuenta("yo@gmail.com", "abcd efgh ijkl mnop"), cuenta)
        assertEquals(Borrador("jefe@empresa.com", "No podré ir hoy", "Hola, hoy estoy enfermo y no podré ir al trabajo."), b)
        assertTrue(dicho, dicho.contains("Enviado"))
    }

    @Test fun buscaLaDireccionEnLoQueRecuerda() = runBlocking {
        val datos = listOf("Vive en Cali", "El correo de mi jefe es Carlos.Ruiz@empresa.co")
        val r = herramienta(datos = datos).ejecutar(args("para" to "mi jefe", *enfermo))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.resumen, accion.resumen.contains("Carlos.Ruiz@empresa.co"))
        assertFalse("la dirección ya es conocida", accion.resumen.contains("nueva"))
    }

    @Test fun sinDireccionConocidaPideQueSeLaEnsene() = runBlocking {
        val r = herramienta(datos = listOf("Vive en Cali")).ejecutar(args("para" to "mi jefe", *enfermo))
        val m = (r as ResultadoHerramienta.Error).mensaje
        assertTrue(m, m.contains("No sé el correo de tu jefe"))
        assertTrue(m, m.contains("recuerda que el correo de"))
    }

    @Test fun dosDireccionesPosiblesNoAdivina() = runBlocking {
        val datos = listOf("El correo de mi jefe es a@x.co", "Mi jefe también usa b@y.co")
        val r = herramienta(datos = datos).ejecutar(args("para" to "jefe", *enfermo))
        assertTrue(r is ResultadoHerramienta.Error)
    }

    @Test fun direccionNuevaSeAvisaEnLaTarjeta() = runBlocking {
        val r = herramienta(datos = listOf("El correo de mi jefe es a@x.co")).ejecutar(args("para" to "otra@z.com", *enfermo))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.resumen, accion.resumen.contains("Dirección nueva"))
    }

    @Test fun direccionRotaEsError() = runBlocking {
        val r = herramienta().ejecutar(args("para" to "carlos@", *enfermo))
        assertTrue(r is ResultadoHerramienta.Error)
    }

    @Test fun sinCuerpoEsError() = runBlocking {
        val r = herramienta().ejecutar(args("para" to "a@x.co", "asunto" to "Hola"))
        assertTrue(r is ResultadoHerramienta.Error)
    }

    @Test fun sinGmailConfiguradoDiceComoHacerlo() = runBlocking {
        val r = herramienta(llavero = LlaveroFalso(emptyMap())).ejecutar(args("para" to "a@x.co", *enfermo))
        val m = (r as ResultadoHerramienta.Error).mensaje
        assertTrue(m, m.contains("configurar-gmail.fish"))
    }

    @Test fun claveRechazadaSeExplica() = runBlocking {
        val r = herramienta(CarteroFalso(ClaveRechazada())).ejecutar(args("para" to "a@x.co", *enfermo))
        val dicho = (r as ResultadoHerramienta.Confirmar).accion.ejecutar()
        assertTrue(dicho, dicho.contains("contraseña de aplicación"))
    }

    @Test fun otroFalloNoSeCallaNiDiceEnviado() = runBlocking {
        val r = herramienta(CarteroFalso(java.io.IOException("sin red"))).ejecutar(args("para" to "a@x.co", *enfermo))
        val dicho = (r as ResultadoHerramienta.Confirmar).accion.ejecutar()
        assertTrue(dicho, dicho.contains("No pude enviarlo"))
        assertFalse(dicho, dicho.contains("Enviado"))
    }

    @Test fun enIngles() = runBlocking {
        val r = herramienta(i = Idioma.EN).ejecutar(args("para" to "boss@work.com", "asunto" to "Sick", "cuerpo" to "I'm sick today."))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.lectura, accion.lectura.contains("boss at work dot com"))
        assertTrue(accion.lectura, accion.lectura.contains("Shall I send it?"))
    }

    @Test fun cuerpoLargoNoSeLeeEntero() = runBlocking {
        val largo = "Una frase bastante larga para el correo. ".repeat(20)
        val r = herramienta().ejecutar(args("para" to "a@x.co", "asunto" to "Informe", "cuerpo" to largo))
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(accion.lectura.length < 300)
        assertTrue(accion.resumen.contains(largo.trim()))
    }
}

/** El envío de verdad, contra un servidor SMTP de mentira en la propia máquina. */
class CarteroSmtpTest {
    private lateinit var servidor: GreenMail

    @Before fun arrancar() {
        servidor = GreenMail(ServerSetupTest.SMTP).also { it.start() }
        servidor.setUser("yo@gmail.com", "yo@gmail.com", "clave-buena")
    }

    @After fun parar() = servidor.stop()

    private fun cartero() = CarteroSmtp("127.0.0.1", ServerSetupTest.SMTP.port, ssl = false)

    @Test fun enviaConTildesYAsunto() {
        cartero().enviar(Cuenta("yo@gmail.com", "clave-buena"), Borrador("jefe@empresa.com", "No podré ir", "Estoy enfermo, señor."))
        val m = servidor.receivedMessages.single()
        assertEquals("No podré ir", m.subject)
        assertEquals("yo@gmail.com", m.from.single().toString())
        assertEquals("jefe@empresa.com", m.allRecipients.single().toString())
        assertTrue((m.content as String).contains("Estoy enfermo, señor."))
    }

    @Test fun claveMalaEsClaveRechazada() {
        try {
            cartero().enviar(Cuenta("yo@gmail.com", "otra"), Borrador("jefe@empresa.com", "a", "b"))
            fail("debía rechazar la clave")
        } catch (_: ClaveRechazada) { }
        assertTrue(servidor.receivedMessages.isEmpty())
    }
}
