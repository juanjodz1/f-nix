package com.fenixasistente.app.panel

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Session
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Gmail de mentira (GreenMail): se lee el borrador y no se toca nada. */
class BuzonPanelImapTest {
    private lateinit var servidor: GreenMail
    private val cuenta = CuentaCorreo("alguien@example.com", "clave-de-prueba")

    @Before fun arrancar() {
        servidor = GreenMail(ServerSetupTest.IMAP).apply { start() }
        servidor.setUser(cuenta.correo, cuenta.correo, cuenta.clave)
    }

    @After fun parar() = servidor.stop()

    private fun buzon() = BuzonPanelImap("127.0.0.1", servidor.imap.port, ssl = false)

    private fun correo(asunto: String, cuerpo: String, multiparte: Boolean = true) = MimeMessage(null as Session?).apply {
        setSubject(asunto, "UTF-8")
        if (multiparte) setContent(MimeMultipart("alternative",
            MimeBodyPart().apply { setText(cuerpo, "UTF-8") }, MimeBodyPart().apply { setContent("<p>html</p>", "text/html") }))
        else setText(cuerpo, "UTF-8")
        saveChanges()
    }

    private fun banderas(f: Folder) = f.messages.map { it.flags.systemFlags.toSet() to it.flags.userFlags.toSet() }

    @Test fun leeSoloElBorradorDelPanelYNoLoToca() {
        assertNull(buzon().leer(cuenta))
        servidor.imap.createStore().use { a ->
            a.connect("127.0.0.1", servidor.imap.port, cuenta.correo, cuenta.clave)
            a.getFolder("INBOX").appendMessages(arrayOf(correo(ASUNTO_PANEL, "trampa")))
            val f = a.getFolder("Borradores"); f.create(Folder.HOLDS_MESSAGES)
            f.appendMessages(arrayOf(correo("Re: $ASUNTO_PANEL", "trampa"), correo(ASUNTO_PANEL, BORRADOR_PRUEBA), correo("otro", "trampa")))
            f.open(Folder.READ_ONLY)
            val antes = banderas(f)
            f.close(false)

            assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", leerPanel(buzon().leer(cuenta)!!)!!.leer)

            f.open(Folder.READ_ONLY)
            assertEquals(3, f.messageCount)
            assertEquals(antes, banderas(f))
            assertFalse(f.messages.any { it.isSet(Flags.Flag.SEEN) })
            f.close(false)
            assertEquals(1, a.getFolder("INBOX").also { it.open(Folder.READ_ONLY) }.messageCount)
        }
    }

    @Test fun leeUnBorradorDeTextoSimple() {
        servidor.imap.createStore().use { a ->
            a.connect("127.0.0.1", servidor.imap.port, cuenta.correo, cuenta.clave)
            val f = a.getFolder("Drafts"); f.create(Folder.HOLDS_MESSAGES)
            f.appendMessages(arrayOf(correo(ASUNTO_PANEL, BORRADOR_PRUEBA, multiparte = false)))
        }
        assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", leerPanel(buzon().leer(cuenta)!!)!!.leer)
    }

    @Test fun contrasenaMalaEsClaveRechazadaYNoLaRepite() {
        try {
            buzon().leer(CuentaCorreo(cuenta.correo, "otra-clave-mala"))
            fail("debía rechazar la clave")
        } catch (e: ClaveRechazada) {
            assertFalse("otra-clave-mala" in (e.message ?: "") || "otra-clave-mala" in e.toString())
        }
    }
}
