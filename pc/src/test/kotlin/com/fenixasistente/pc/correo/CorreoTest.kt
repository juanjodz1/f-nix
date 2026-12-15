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
