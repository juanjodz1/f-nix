package com.fenixasistente.pc.panel

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.panel.ASUNTO_PANEL
import com.fenixasistente.app.panel.enlaceDe
import com.fenixasistente.app.panel.leerPanel
import com.fenixasistente.pc.correo.ClaveRechazada
import com.fenixasistente.pc.correo.Cuenta
import com.fenixasistente.pc.correo.GMAIL_CLAVE
import com.fenixasistente.pc.correo.GMAIL_CUENTA
import com.fenixasistente.pc.correo.Llavero
import com.fenixasistente.pc.mejora.Fin
import com.fenixasistente.pc.mejora.Lanzador
import com.fenixasistente.pc.mejora.LanzadorReal
import com.fenixasistente.pc.mejora.ResultadoClaude
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Session
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate
import java.time.LocalDateTime

private const val BORRADOR = "FECHA: 2026-12-23\r\nPANEL: AbCdEfGhIjKlMnOp\r\n\r\nPARA LEER:\r\nHoy sale «La cinta»\r\n a las 6. Nada urgente.\r\n\r\n" +
    "DATOS:\r\n- Decisión: elegir ideas.\r\n- 497 vistas (22/12).\r\n"

class PanelTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private fun idioma(i: Idioma = Idioma.ES) = IdiomaActual(Idioma.entries.toSet()).also { it.valor = i }
    private fun llavero(vararg s: Pair<String, String>) = object : Llavero {
        override suspend fun leer(servicio: String) = mapOf(*s)[servicio]
    }
    private val conCuenta = llavero(GMAIL_CUENTA to "yo@gmail.com", GMAIL_CLAVE to "abcdefghijklmnop")

    private class LanzadorFalso(val fin: Fin) : Lanzador {
        val llamadas = mutableListOf<List<String>>()
        var entorno: Map<String, String> = emptyMap()
        var carpeta: File? = null
        override suspend fun correr(args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long, alLinea: (String) -> Unit): Fin {
            llamadas += args; this.entorno = entorno; carpeta = dir
            assertTrue(dir.list()!!.isEmpty())
            return fin
        }
    }

    private fun json(texto: String, error: Boolean = false) = """{"type":"result","is_error":$error,"result":${JsonPrimitive(texto)}}"""
    private val copia by lazy { CopiaPanel(File(tmp.root, "datos/panel.txt")) }
    private fun agentes(l: Lanzador, i: IdiomaActual = idioma(), reloj: () -> Long = { 0 }) = PreguntarAgente(
        l, i, mapOf("HOME" to "/casa", "PATH" to "/usr/bin", "ANTHROPIC_API_KEY" to "secreta"), ahora = { LocalDateTime.of(2026, 12, 23, 9, 0) }, reloj = reloj)

    private fun herramienta(
        buzon: BuzonPanel = BuzonPanel { BORRADOR }, lanzador: Lanzador = LanzadorFalso(Fin(0, json("Haz la idea uno."))),
        comandos: ComandosFalsos = ComandosFalsos(), llaves: Llavero = conCuenta, i: IdiomaActual = idioma(), dia: Int = 23,
    ) = HerramientaPanel(llaves, buzon, copia, agentes(lanzador, i), comandos, i) { LocalDate.of(2026, 12, dia) }

    // ---------- El texto del borrador ----------

    @Test fun leeElBorrador() {
        val p = leerPanel(BORRADOR)!!
        assertEquals(LocalDate.of(2026, 12, 23), p.fecha)
        assertEquals("https://claude.ai/artifact/AbCdEfGhIjKlMnOp", p.enlace)
        assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", p.leer)
        assertEquals("- Decisión: elegir ideas.\n- 497 vistas (22/12).", p.datos)
    }

    @Test fun borradorIncompletoNoVale() {
        for (t in listOf("", "hola", "FECHA: ayer\nPARA LEER:\nx", "PARA LEER:\nx", "FECHA: 2026-12-23\nPARA LEER:\n\nDATOS:\nx")) assertNull(t, leerPanel(t))
        assertEquals("", leerPanel("FECHA: 2026-12-23\nPARA LEER:\nx")!!.datos)
    }

    @Test fun elIdentificadorNoPuedeLlevarAOtroSitio() {
        for (t in listOf("https://malo.com/abcdefghij", "../../abcdefghijk", "abc", "abcdefghij klm", "--new-window x")) assertNull(t, enlaceDe(t))
    }

    @Test fun laCopiaSoloLaLeeElUsuario() {
        copia.guardar(BORRADOR)
        val f = File(tmp.root, "datos/panel.txt")
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())))
        assertEquals(listOf("panel.txt"), f.parentFile.list()!!.toList())
        assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", copia.leer()!!.leer)
    }

    // ---------- Frases ----------

    private fun accion(t: String, i: Idioma = Idioma.ES) = atajoPanel(t, i)?.texto("accion")

    @Test fun frasesParaAbrirYParaHoy() {
        for (t in listOf("Abre mi panel", "Fénix, muéstrame el panel.", "abre el panel de Juan por favor")) assertEquals(t, "abrir", accion(t))
        for (t in listOf("¿Qué tengo hoy?", "Fénix, ¿qué tengo para hoy?", "léeme mi panel", "dame el resumen del día")) assertEquals(t, "hoy", accion(t))
        assertEquals("abrir", accion("open my panel", Idioma.EN)); assertEquals("hoy", accion("What do I have today?", Idioma.EN))
        assertEquals("abrir", accion("apri il mio pannello", Idioma.IT)); assertEquals("hoy", accion("cosa ho oggi?", Idioma.IT))
        assertEquals("abrir", accion("ouvre mon panneau", Idioma.FR)); assertEquals("hoy", accion("qu'est-ce que j'ai aujourd'hui ?", Idioma.FR))
    }

    @Test fun frasesParaPreguntar() {
        fun p(t: String, i: Idioma = Idioma.ES) = atajoPanel(t, i)?.let { it.texto("agente") to it.texto("pregunta") }
        assertEquals("contenido" to "¿qué video hago mañana?", p("Pregúntale a Contenido ¿qué video hago mañana?"))
        assertEquals("datos" to "cómo van mis canales", p("Fénix, pregúntale a mi agente de datos, cómo van mis canales"))
        assertEquals("asistente" to "ordene mis pendientes", p("dile al asistente: ordene mis pendientes"))
        assertEquals("datos" to "how are my channels doing?", p("Ask data how are my channels doing?", Idioma.EN))
        assertEquals("contenido" to "un'idea per gennaio", p("chiedi a contenuti un'idea per gennaio", Idioma.IT))
        assertEquals("asistente" to "ma journée", p("demande à l'assistant ma journée", Idioma.FR))
    }

    @Test fun noTomaOtrasFrases() {
        for (t in listOf("abre el panel de control de sonido", "¿qué tiempo hace hoy?", "dile a mi jefe que llego tarde", "dile a Ana que los datos están listos",
            "¿qué recordatorios tengo hoy?", "pregúntale a contenido", "abre Spotify", "busca datos de Marte")) assertNull(t, atajoPanel(t))
    }

    // ---------- Abrir y leer ----------

    @Test fun abreElPanelYNoVuelveAGmailSiYaTieneElEnlace() = runBlocking {
        var lecturas = 0
        val url = "https://claude.ai/artifact/AbCdEfGhIjKlMnOp"
        val c = ComandosFalsos(mapOf("setsid -f firefox $url" to ok()))
        val h = herramienta({ lecturas++; BORRADOR }, comandos = c)
        repeat(2) { assertTrue(h.ejecutar(args("accion" to "abrir")) is ResultadoHerramienta.Ok) }
        assertEquals(1, lecturas)
        assertEquals(listOf("setsid", "-f", "firefox", url), c.llamadas.last())
    }

    @Test fun leeElDiaComoTextoAjeno() = runBlocking {
        val r = herramienta().ejecutar(args("accion" to "hoy")) as ResultadoHerramienta.Ok
        assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", r.texto)
        assertTrue(r.ajeno)
    }

    @Test fun siEsDeOtroDiaLoDice() = runBlocking {
        val r = herramienta(dia = 24).ejecutar(args("accion" to "hoy")) as ResultadoHerramienta.Ok
        assertTrue(r.texto, r.texto.startsWith("Ojo, esto es del 23/12. Hoy sale"))
    }

    @Test fun sinRedUsaLaUltimaCopia() = runBlocking {
        val caido = BuzonPanel { throw IOException("sin red") }
        assertTrue(herramienta(caido).ejecutar(args("accion" to "hoy")) is ResultadoHerramienta.Error)
        copia.guardar(BORRADOR)
        assertTrue(herramienta(caido).ejecutar(args("accion" to "hoy")) is ResultadoHerramienta.Ok)
    }

    @Test fun unBorradorDanadoNoPisaLaCopia() = runBlocking {
        copia.guardar(BORRADOR)
        assertTrue(herramienta({ "vacío" }).ejecutar(args("accion" to "hoy")) is ResultadoHerramienta.Ok)
        assertEquals(LocalDate.of(2026, 12, 23), copia.leer()!!.fecha)
    }

    @Test fun sinCuentaOConClaveMalaLoExplica() = runBlocking {
        val sin = herramienta(llaves = llavero()).ejecutar(args("accion" to "hoy")) as ResultadoHerramienta.Error
        assertTrue(sin.mensaje, "configurar-gmail.fish" in sin.mensaje)
        val mala = herramienta({ throw ClaveRechazada() }).ejecutar(args("accion" to "hoy")) as ResultadoHerramienta.Error
        assertTrue(mala.mensaje, "contraseña de aplicación" in mala.mensaje)
    }

    // ---------- Preguntar ----------

    private val aContenido = args("accion" to "preguntar", "agente" to "contenido", "pregunta" to "¿qué hago mañana?")

    @Test fun preguntaSinHerramientasNiClaves() = runBlocking {
        val l = LanzadorFalso(Fin(0, "aviso suelto\n" + json("Haz la idea uno.")))
        val h = herramienta(lanzador = l)
        assertEquals("Le pregunto a Contenido.", h.aviso(aContenido))
        val r = h.ejecutar(aContenido) as ResultadoHerramienta.Ok
        assertEquals("Haz la idea uno.", r.texto)
        assertTrue(r.ajeno)
        val a = l.llamadas.single()
        assertEquals("", a[a.indexOf("--tools") + 1])
        assertTrue(a.containsAll(listOf("--strict-mcp-config", "--safe-mode", "--no-session-persistence")))
        assertFalse(a.any { it.startsWith("--allowed") || "dangerously" in it })
        assertFalse("ANTHROPIC_API_KEY" in l.entorno)
        assertTrue(l.entorno["PATH"]!!.endsWith("/casa/.local/bin"))
        assertFalse(l.carpeta!!.exists())
        val pedido = a[a.indexOf("-p") + 1]
        for (t in listOf("agente de Contenido", "497 vistas", "¿qué hago mañana?", "2026-12-23 09:00")) assertTrue(t, t in pedido)
    }

    @Test fun recuerdaLoUltimoDiezMinutosYSoloDeEseAgente() = runBlocking {
        var t = 0L
        val l = LanzadorFalso(Fin(0, json("Un guion.")))
        val a = agentes(l, reloj = { t })
        val p = leerPanel(BORRADOR)!!
        fun ultimo() = l.llamadas.last().let { it[it.indexOf("-p") + 1] }
        a.preguntar(Agente.CONTENIDO, "dame un guion", p)
        a.preguntar(Agente.DATOS, "hola", p); assertFalse("dame un guion" in ultimo())
        a.preguntar(Agente.CONTENIDO, "más corto", p); assertTrue("dame un guion" in ultimo() && "Un guion." in ultimo())
        t = 11 * 60_000L
        a.preguntar(Agente.CONTENIDO, "otra cosa", p); assertFalse("dame un guion" in ultimo())
    }

    @Test fun losFallosDeClaudeSeExplican() = runBlocking {
        suspend fun dice(f: Fin, i: Idioma = Idioma.ES) =
            (herramienta(lanzador = LanzadorFalso(f), i = idioma(i)).ejecutar(aContenido) as ResultadoHerramienta.Error).mensaje
        assertTrue("LEEME" in dice(Fin(127, "")))
        assertTrue("Tardó demasiado" in dice(Fin(124, "")))
        assertTrue("entra con tu cuenta" in dice(Fin(1, json("Not logged in · Please run /login", true))))
        assertTrue("cupo" in dice(Fin(1, json("Claude usage limit reached", true))))
        assertTrue("took too long" in dice(Fin(124, ""), Idioma.EN))
        val sinAgente = herramienta().ejecutar(args("accion" to "preguntar", "pregunta" to "x")) as ResultadoHerramienta.Error
        assertTrue("¿A quién" in sinAgente.mensaje)
    }

    /** Con un proceso de verdad: comillas, saltos y acentos llegan enteros y la entrada está cerrada. */
    @Test fun elProcesoRecibeLaPreguntaEntera() = runBlocking {
        val falso = File(tmp.root, "claude").apply {
            writeText("#!/bin/sh\ncat\nprintf '%s' \"\$2\" > '${tmp.root}/pedido'\necho '${json("Sí.")}'\n"); setExecutable(true)
        }
        val a = PreguntarAgente(LanzadorReal(), idioma(), System.getenv(), listOf(falso.path))
        val r = a.preguntar(Agente.DATOS, "¿«a» \"b\" \$HOME `id`; y ñ?", leerPanel(BORRADOR)!!)
        assertEquals(ResultadoClaude.Hecho("Sí."), r)
        assertTrue(File(tmp.root, "pedido").readText().endsWith("Pregunta: ¿«a» \"b\" \$HOME `id`; y ñ?"))
        val nadie = PreguntarAgente(LanzadorReal(), idioma(), System.getenv(), listOf("no-existe-claude")).preguntar(Agente.DATOS, "x", leerPanel(BORRADOR)!!)
        assertTrue((nadie as ResultadoClaude.Fallo).detalle, "No encontré Claude Code" in nadie.detalle)
    }

    // ---------- Gmail por IMAP (servidor de mentira) ----------

    @Test fun leeSoloElBorradorDelPanelYNoLoToca() {
        val servidor = GreenMail(ServerSetupTest.IMAP).apply { start() }
        try {
            servidor.setUser("yo@gmail.com", "yo@gmail.com", "clave")
            val buzon = BuzonPanelImap("127.0.0.1", servidor.imap.port, ssl = false)
            val cuenta = Cuenta("yo@gmail.com", "clave")
            assertNull(buzon.leer(cuenta))
            fun correo(asunto: String, cuerpo: String) = MimeMessage(null as Session?).apply {
                setSubject(asunto, "UTF-8")
                setContent(MimeMultipart("alternative",
                    MimeBodyPart().apply { setText(cuerpo, "UTF-8") }, MimeBodyPart().apply { setContent("<p>html</p>", "text/html") }))
                saveChanges()
            }
            servidor.imap.createStore().use { a ->
                a.connect("127.0.0.1", servidor.imap.port, cuenta.correo, cuenta.clave)
                a.getFolder("INBOX").appendMessages(arrayOf(correo(ASUNTO_PANEL, "trampa")))
                val f = a.getFolder("Borradores"); f.create(Folder.HOLDS_MESSAGES)
                f.appendMessages(arrayOf(correo("Re: $ASUNTO_PANEL", "trampa"), correo(ASUNTO_PANEL, BORRADOR), correo("otro", "trampa")))
                assertEquals("Hoy sale «La cinta» a las 6. Nada urgente.", leerPanel(buzon.leer(cuenta)!!)!!.leer)
                f.open(Folder.READ_ONLY)
                assertEquals(3, f.messageCount)
                assertFalse(f.messages.any { it.isSet(Flags.Flag.SEEN) })
            }
            try { buzon.leer(Cuenta("yo@gmail.com", "mala")); fail("debía rechazar la clave") } catch (_: ClaveRechazada) {}
        } finally {
            servidor.stop()
        }
    }
}
