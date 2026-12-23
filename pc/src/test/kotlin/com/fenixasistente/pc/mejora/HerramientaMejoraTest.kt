package com.fenixasistente.pc.mejora

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class HerramientaMejoraTest {
    @get:Rule val tmp = TemporaryFolder()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun cerrar() = alcance.cancel()

    private fun accion(t: String, i: Idioma = Idioma.ES) = atajoMejora(t, i)?.texto("accion")
    private fun pedido(t: String, i: Idioma = Idioma.ES) = atajoMejora(t, i)?.texto("pedido")

    @Test fun ordenes() {
        assertEquals("mejórate: pon luces de Navidad en la bolita", pedido("Fénix, mejórate: pon luces de Navidad en la bolita"))
        assertEquals("mejorar", accion("Añade a tu interfaz un reloj"))
        assertEquals("mejorar", accion("upgrade yourself: add a clock", Idioma.EN))
        assertEquals("mejorar", accion("Migliorati: aggiungi un orologio", Idioma.IT))
        assertEquals("mejorar", accion("Améliore-toi : ajoute une horloge", Idioma.FR))
        assertEquals("deshacer", accion("Fénix, deshaz la última mejora"))
        assertEquals("deshacer", accion("undo the last upgrade", Idioma.EN))
        assertEquals("deshacer", accion("annulla l'ultimo miglioramento", Idioma.IT))
        assertEquals("deshacer", accion("annule la dernière amélioration", Idioma.FR))
        assertEquals("parar", accion("para la mejora"))
        assertEquals("parar", accion("stop the upgrade", Idioma.EN))
        assertEquals("parar", accion("Arrête l'amélioration", Idioma.FR))
        assertEquals("parar", accion("ferma il miglioramento", Idioma.IT))
    }

    @Test fun nombreDeFenixMalOido() {
        for (w in listOf("Fénix", "Fenix", "Phoenix", "Félix", "Feliz", "fénix")) {
            for (sep in listOf(",", ":", "")) {
                val a = atajoMejora("$w$sep mejórate: pon un reloj")
                assertEquals("$w$sep", "mejorar", a?.texto("accion"))
                assertEquals("mejórate: pon un reloj", a?.texto("pedido"))
            }
            assertEquals("deshacer", accion("$w, deshaz la última mejora"))
            assertEquals("parar", accion("$w para la mejora"))
        }
        assertEquals("mejorar", accion("Phoenix, improve yourself add a clock", Idioma.EN))
    }

    @Test fun mejorateConRuidoDeWhisper() {
        assertEquals("mejorar", accion("Fénix mejora te y ponte un reloj"))
        assertEquals("mejora te y ponte un reloj", pedido("Fénix mejora te y ponte un reloj"))
        assertEquals("Mejórate a ti mismo, añade un reloj.", pedido("Mejórate a ti mismo, añade un reloj."))
        assertEquals("mejorar", accion("MEJORATE. Pon un botón de pausa"))
        assertEquals("mejorar", accion("Agrégate otro botón"))
        assertEquals("Mejórate, pon un botón de pausa", pedido("Fénix, Mejórate, pon un botón de pausa"))
        assertEquals("mejorar", accion("mejorate: ponle un reloj"))
        assertEquals("mejorar", accion("Añádete un reloj"))
        assertEquals("mejorar", accion("anadete un reloj"))
        assertEquals("mejorar", accion("Agrégate un botón para apagar"))
        assertEquals("mejorar", accion("Upgrade yourself add a clock", Idioma.EN))
    }

    @Test fun disparadorSoloPideQueMejorar() {
        for (w in listOf("", "Fénix, ")) {
            for (f in listOf("mejórate", "Mejórate.", "mejórate,", "mejórate a ti mismo")) {
                val a = atajoMejora(w + f)
                assertEquals(f, "mejorar", a?.texto("accion")); assertNull(f, a?.texto("pedido"))
            }
        }
        assertNull(atajoMejora("migliorati", Idioma.IT)?.texto("pedido")); assertEquals("mejorar", accion("migliorati", Idioma.IT))
        assertEquals("mejorar", accion("ajoute-toi", Idioma.FR)); assertNull(atajoMejora("ajoute-toi", Idioma.FR)?.texto("pedido"))
        assertEquals("mejorar", accion("improve yourself", Idioma.EN)); assertNull(atajoMejora("Improve yourself.", Idioma.EN)?.texto("pedido"))
    }

    @Test fun relleno_y_frasesDeOtraCosaNoDisparan() {
        for (f in listOf("mejórate pronto", "mejórate mucho", "mejórate ya", "mejórate por favor", "mejórate rápido", "mejórate amigo",
            "mejórate hermano", "ponte el abrigo", "ponte un recordatorio", "ponte una alarma", "agrégate al grupo", "agrégate a la lista", "ponte un reloj"))
            assertNull(f, atajoMejora(f))
        assertNull(atajoMejora("migliorati presto", Idioma.IT))
        assertNull(atajoMejora("améliore-toi vite", Idioma.FR))
        assertNull(atajoMejora("you should improve yourself", Idioma.EN))
        assertNull(atajoMejora("improve yourself soon", Idioma.EN))
        assertEquals("mejorar", accion("agrégate un reloj"))
    }

    @Test fun trasYoConHaceFaltaUnPedido() {
        for (f in listOf("mejórate con el tiempo", "mejórate y descansa", "mejórate y cuídate", "mejórate con calma", "mejórate y ponte bien"))
            assertNull(f, atajoMejora(f))
        assertNull(atajoMejora("migliorati con calma", Idioma.IT))
        assertNull(atajoMejora("migliorati e riposa", Idioma.IT))
        assertNull(atajoMejora("améliore-toi avec le temps", Idioma.FR))
        assertNull(atajoMejora("améliore-toi et repose-toi", Idioma.FR))
        assertNull(atajoMejora("improve yourself with time", Idioma.EN))
        assertNull(atajoMejora("improve yourself and rest", Idioma.EN))
        assertEquals("mejorar", accion("mejórate y pon un reloj"))
        assertEquals("mejorar", accion("mejórate con un botón de silencio"))
        assertEquals("mejorar", accion("mejórate y la bolita que brille"))
        assertEquals("mejorar", accion("upgrade yourself and add a clock", Idioma.EN))
        assertEquals("mejorar", accion("improve yourself with a mute button", Idioma.EN))
        assertEquals("mejorar", accion("migliorati con un pulsante", Idioma.IT))
        assertEquals("mejorar", accion("améliore-toi avec un bouton", Idioma.FR))
    }

    @Test fun ejecutarSinPedidoPreguntaYNoEmpieza() = runBlocking {
        val (h, m) = herramienta()
        val q = ResultadoHerramienta.Ok("¿Qué quieres que mejore?")
        assertEquals(q, h.ejecutar(args("accion" to "mejorar")))
        assertEquals(q, h.ejecutar(args("accion" to "mejorar", "pedido" to "")))
        assertEquals(q, h.ejecutar(args("accion" to "mejorar", "pedido" to "mejórate")))
        assertEquals(q, h.ejecutar(args("accion" to "mejorar", "pedido" to "Fénix, mejórate a ti mismo.")))
        assertEquals(q, h.ejecutar(args("accion" to "mejorar", "pedido" to "mejórate pronto mamá")))
        assertTrue(!m.trabajando)
    }

    @Test fun soloConPedidoClaro() {
        for (f in listOf("actualízate con las noticias", "mejórate pronto mamá", "mejórate mi amor", "agrégate más tarde", "actualízate"))
            assertNull(f, atajoMejora(f))
        assertNull(atajoMejora("aggiungiti al gruppo", Idioma.IT))
        assertNull(atajoMejora("aggiornati", Idioma.IT))
        assertNull(atajoMejora("mets-toi à jour", Idioma.FR))
        assertNull(atajoMejora("update yourself", Idioma.EN))
        assertEquals("mejorar", accion("aggiungiti un orologio", Idioma.IT))
        assertEquals("Fénix, mejórate: luces en la bolita".substringAfter(", "), pedido("Fénix, mejórate: luces en la bolita"))
        assertEquals("mejórate y pon un reloj", pedido("mejórate y pon un reloj"))
        assertEquals("mejorar", accion("Phoenix mejora te para que hables más bajo"))
        assertEquals("upgrade yourself: add a clock", pedido("upgrade yourself: add a clock", Idioma.EN))
        assertEquals("mejorar", accion("migliorati e aggiungi un orologio", Idioma.IT))
        assertEquals("mejorar", accion("améliore-toi et ajoute une horloge", Idioma.FR))
    }

    @Test fun noSaltaConOtrasFrases() {
        assertNull(atajoMejora("¿te puedes mejorar?"))
        assertNull(atajoMejora("mejora la foto"))
        assertNull(atajoMejora("para"))
        assertNull(atajoMejora("para la música"))
        assertNull(atajoMejora("abre la calculadora"))
        assertNull(atajoMejora("me mejoré mucho"))
        assertNull(atajoMejora("feliz navidad"))
        assertNull(atajoMejora("Fénix, feliz navidad"))
        assertNull(atajoMejora("ponte las pilas"))
        assertNull(atajoMejora("¿puedes mejorarte?"))
        assertNull(atajoMejora("can you improve yourself?", Idioma.EN))
    }

    @Test fun ejemplosYDescripcionGuianAlModelo() {
        val h = herramienta().first
        assertEquals("mejorarse", h.nombre)
        assertEquals(setOf("pedido"), h.opcionales)
        assertTrue(h.descripcion.length < 400)
        assertTrue(h.ejemplos.size in 3..5)
        assertTrue(h.ejemplos.all { (_, json) -> "\"accion\"" in json })
        assertTrue(h.ejemplos.any { (_, json) -> "\"mejorar\"" in json && "\"pedido\"" in json })
        assertTrue(h.ejemplos.any { (f, _) -> "clock" in f })
    }

    @Test fun atajoEnRespetaIdiomas() {
        val h = herramienta().first
        assertEquals("mejorar", h.atajoEn("Fénix, mejórate: pon un reloj", setOf(Idioma.ES))?.args?.texto("accion"))
        assertNull(h.atajoEn("upgrade yourself: add a clock", setOf(Idioma.ES)))
        assertEquals(setOf(Idioma.EN), h.atajoEn("upgrade yourself: add a clock", setOf(Idioma.ES, Idioma.EN))?.idiomas)
    }

    // ── Con un Mejorador real (repo temporal y claude de mentira) ──
    private fun git(dir: File, vararg a: String) {
        val p = ProcessBuilder(listOf("git") + a).directory(dir).redirectErrorStream(true).start()
        val s = p.inputStream.bufferedReader().readText()
        check(p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0) { "git ${a.joinToString(" ")}: $s" }
    }

    private fun herramienta(guion: String = "sleep 30", idioma: IdiomaActual = IdiomaActual()): Pair<HerramientaMejora, Mejorador> {
        val origen = tmp.newFolder("origen.git")
        git(origen, "-c", "init.defaultBranch=main", "init", "-q", "--bare")
        val repo = tmp.newFolder("f-nix")
        git(repo, "-c", "init.defaultBranch=main", "init", "-q")
        git(repo, "config", "user.name", "Prueba")
        git(repo, "config", "user.email", "prueba@ejemplo.invalid")
        git(repo, "config", "commit.gpgsign", "false")
        File(repo, "LEEME.md").writeText("Fénix\n")
        git(repo, "add", "LEEME.md")
        git(repo, "commit", "-qm", "inicio")
        git(repo, "remote", "add", "origin", origen.path)
        git(repo, "push", "-q", "origin", "main")
        val m = Mejorador(
            repo, tmp.newFolder("datos"), alcance,
            idioma = idioma,
            libre = { true }, alPaso = {}, anunciar = {}, reiniciar = {},
            home = tmp.newFolder(),
            comandoClaude = listOf("sh", "-c", guion, "claude"),
            usarCaja = false, esperaLibreMs = 10,
        )
        return HerramientaMejora(m, idioma) to m
    }

    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    private suspend fun HerramientaMejora.pregunta(vararg p: Pair<String, String>) =
        (ejecutar(args(*p)) as ResultadoHerramienta.Confirmar).accion

    @Test fun mejorarPreguntaAntesDeEmpezar() = runBlocking {
        val (h, m) = herramienta()
        val a = h.pregunta("accion" to "mejorar", "pedido" to "pon un reloj.")
        assertTrue(!m.trabajando)
        assertEquals("Mejora: pon un reloj", a.resumen)
        assertEquals("Entendí que quieres que me mejore así: pon un reloj. ¿La hago?", a.lectura)
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertEquals("Empiezo; te aviso cuando termine.", a.ejecutar())
        assertTrue(m.trabajando)
        assertEquals(ResultadoHerramienta.Ok("Paré la mejora."), h.ejecutar(args("accion" to "parar")))
    }

    /** Las órdenes por atajo («mejórate: …») en los cuatro idiomas también preguntan; «para la mejora», no. */
    @Test fun losAtajosTambienPreguntan() = runBlocking {
        val idioma = IdiomaActual()
        val (h, m) = herramienta(idioma = idioma)
        for ((i, frase, limpio) in listOf(
            Triple(Idioma.ES, "Fénix, mejórate: pon un reloj", "pon un reloj"),
            Triple(Idioma.IT, "Migliorati: aggiungi un orologio", "aggiungi un orologio"),
            Triple(Idioma.FR, "Améliore-toi : ajoute une horloge", "ajoute une horloge"),
            Triple(Idioma.EN, "Upgrade yourself: add a clock", "add a clock"),
        )) {
            idioma.valor = i
            val r = h.ejecutar(h.atajoEn(frase, setOf(i))!!.args)
            assertTrue("$i $r", r is ResultadoHerramienta.Confirmar)
            val a = (r as ResultadoHerramienta.Confirmar).accion
            assertTrue(a.resumen, a.resumen.endsWith(": $limpio"))
            assertTrue(a.lectura, ": $limpio. " in a.lectura)
            assertTrue(!m.trabajando)
        }
        idioma.valor = Idioma.ES
        assertEquals(ResultadoHerramienta.Ok("No estoy trabajando en ninguna mejora."),
            h.ejecutar(h.atajoEn("para la mejora", setOf(Idioma.ES))!!.args))
    }

    @Test fun laLecturaVaSinElDisparador() = runBlocking {
        val (h, _) = herramienta()
        for ((pedido, limpio) in listOf(
            "mejora te y ponte un reloj" to "ponte un reloj",
            "Mejórate a ti mismo, añade un reloj." to "añade un reloj",
            "Fénix, mejórate con un botón de silencio" to "con un botón de silencio",
            "upgrade yourself and add a clock" to "add a clock",
            "Añade a tu interfaz un reloj" to "Añade a tu interfaz un reloj",
        )) assertEquals("Mejora: $limpio", h.pregunta("accion" to "mejorar", "pedido" to pedido).resumen)
    }

    @Test fun conUnaMejoraEnCursoNoPregunta() = runBlocking {
        val idioma = IdiomaActual()
        val (h, m) = herramienta(idioma = idioma)
        val pendiente = h.pregunta("accion" to "mejorar", "pedido" to "pon un reloj")
        m.empezar("otra cosa")
        for ((i, frase) in listOf(
            Idioma.ES to "Ya estoy trabajando en otra mejora.", Idioma.IT to "Sto già lavorando a un altro miglioramento.",
            Idioma.FR to "Je travaille déjà sur une autre amélioration.", Idioma.EN to "I'm already working on another upgrade.",
        )) {
            idioma.valor = i
            assertEquals(ResultadoHerramienta.Ok(frase), h.ejecutar(args("accion" to "mejorar", "pedido" to "pon un reloj")))
        }
        // Un «sí» a una pregunta de antes tampoco empieza otra.
        idioma.valor = Idioma.ES
        assertEquals("Ya estoy trabajando en otra mejora.", pendiente.ejecutar())
        m.parar()
        Unit
    }

    @Test fun deshacerPreguntaAntes() = runBlocking {
        val (h, _) = herramienta()
        val a = h.pregunta("accion" to "deshacer")
        assertEquals("¿Deshago la última mejora?", a.lectura)
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertEquals("No hay ninguna mejora que deshacer.", a.ejecutar())
    }

    @Test fun mejorarSinPedidoEsError() = runBlocking {
        val (h, _) = herramienta()
        assertTrue(h.ejecutar(args("accion" to "baila")) is ResultadoHerramienta.Error)
    }
}
