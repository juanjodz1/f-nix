package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.datos.AlmacenJson
import com.fenixasistente.pc.pantalla.Captura
import com.fenixasistente.pc.pantalla.ResultadoCaptura
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import com.fenixasistente.pc.web.Busqueda
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class PcIdiomasTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun en(i: Idioma) = IdiomaActual(Idioma.entries.toSet()).also { it.valor = i }
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private fun accion(t: String, i: Idioma) = atajoVolumen(t, i)?.let { it.texto("accion") to (it.texto("nivel") ?: it.texto("cantidad")) }

    // ---------- Volumen ----------

    @Test fun volumenEnCuatroIdiomas() {
        assertEquals("subir" to null, accion("volume up", Idioma.EN))
        assertEquals("subir" to null, accion("turn it up", Idioma.EN))
        assertEquals("bajar" to null, accion("turn the volume down please", Idioma.EN))
        assertEquals("silenciar" to null, accion("mute", Idioma.EN))
        assertEquals("activar" to null, accion("unmute the sound", Idioma.EN))
        assertEquals("fijar" to "30", accion("set the volume to 30", Idioma.EN))
        assertEquals("subir" to "20", accion("turn the volume up 20", Idioma.EN))
        assertEquals("subir" to null, accion("monte le son", Idioma.FR))
        assertEquals("bajar" to null, accion("baisse le volume", Idioma.FR))
        assertEquals("silenciar" to null, accion("coupe le son", Idioma.FR))
        assertEquals("activar" to null, accion("remets le son", Idioma.FR))
        assertEquals("fijar" to "40", accion("mets le volume à 40", Idioma.FR))
        assertEquals("subir" to null, accion("alza il volume", Idioma.IT))
        assertEquals("bajar" to null, accion("abbassa il volume per favore", Idioma.IT))
        assertEquals("silenciar" to null, accion("togli l'audio", Idioma.IT))
        assertEquals("activar" to null, accion("rimetti l'audio", Idioma.IT))
        assertEquals("fijar" to "70", accion("metti il volume al 70", Idioma.IT))
    }

    @Test fun volumenNoRobaFrasesNormales() {
        assertNull(atajoVolumen("what is the volume of a cube?", Idioma.EN))
        assertNull(atajoVolumen("the volume of this book is huge", Idioma.EN))
        assertNull(atajoVolumen("le volume de la sphère est grand", Idioma.FR))
        assertNull(atajoVolumen("je monte les escaliers", Idioma.FR))
        assertNull(atajoVolumen("il volume del libro è grande", Idioma.IT))
        assertNull(atajoVolumen("alza la mano", Idioma.IT))
    }

    @Test fun volumenDiceSusFrases() = runBlocking {
        val sink = "@DEFAULT_AUDIO_SINK@"
        val c = ComandosFalsos(mapOf(
            "wpctl get-volume $sink" to ok("Volume: 0.45 [MUTED]"),
            "wpctl set-volume -l 1.0 $sink 10%+" to ok(), "wpctl set-mute $sink 0" to ok(), "wpctl set-mute $sink 1" to ok(),
        ))
        assertEquals(ResultadoHerramienta.Ok("Volume at 45%."), HerramientaVolumen(c, en(Idioma.EN)).ejecutar(args("accion" to "subir")))
        assertEquals(ResultadoHerramienta.Ok("The volume is at 45%, muted."),
            HerramientaVolumen(c, en(Idioma.EN)).ejecutar(args("accion" to "consultar")))
        assertEquals(ResultadoHerramienta.Ok("Muted."), HerramientaVolumen(c, en(Idioma.EN)).ejecutar(args("accion" to "silenciar")))
        assertEquals(ResultadoHerramienta.Ok("Volume à 45 %."), HerramientaVolumen(c, en(Idioma.FR)).ejecutar(args("accion" to "subir")))
        assertEquals(ResultadoHerramienta.Ok("Volume al 45%."), HerramientaVolumen(c, en(Idioma.IT)).ejecutar(args("accion" to "subir")))
        assertEquals(ResultadoHerramienta.Error("I couldn't find wpctl: the volume needs PipeWire."),
            HerramientaVolumen(ComandosFalsos(), en(Idioma.EN)).ejecutar(args("accion" to "subir")))
    }

    @Test fun volumenAtajoEnDiceElIdioma() {
        assertEquals(setOf(Idioma.EN), HerramientaVolumen(ComandosFalsos()).atajoEn("volume up", Idioma.entries.toSet())?.idiomas)
        assertNull(HerramientaVolumen(ComandosFalsos()).atajoEn("volume up", setOf(Idioma.ES)))
    }

    // ---------- Pantalla ----------

    @Test fun pantallaEnCuatroIdiomas() {
        for ((f, i) in listOf(
            "What does this say?" to Idioma.EN, "what's on my screen" to Idioma.EN, "Explain this error" to Idioma.EN,
            "Qu'est-ce que ça dit ?" to Idioma.FR, "regarde mon écran" to Idioma.FR, "explique-moi cette erreur" to Idioma.FR,
            "Cosa dice questo?" to Idioma.IT, "cosa c'è sul mio schermo" to Idioma.IT, "spiegami questo errore" to Idioma.IT,
        )) assertEquals(f, f, atajoPantalla(f, i)?.texto("pregunta"))
    }

    @Test fun pantallaConFrasesSueltas() {
        for ((f, i) in listOf(
            "look at my screen and tell me what you think" to Idioma.EN, "what do you think about this video?" to Idioma.EN,
            "look at this" to Idioma.EN, "can you see my screen?" to Idioma.EN, "summarize this page" to Idioma.EN,
            "regarde l'écran" to Idioma.FR, "qu'est-ce que tu penses de cette vidéo ?" to Idioma.FR, "regarde ça" to Idioma.FR,
            "guarda lo schermo" to Idioma.IT, "cosa ne pensi di questo video?" to Idioma.IT, "guarda questo" to Idioma.IT,
        )) assertEquals(f, f, atajoPantalla(f, i)?.texto("pregunta"))
        for ((f, i) in listOf(
            "turn up the screen brightness" to Idioma.EN, "lock the screen" to Idioma.EN, "play this video" to Idioma.EN,
            "verrouille l'écran" to Idioma.FR, "blocca lo schermo" to Idioma.IT,
        )) assertNull(f, atajoPantalla(f, i))
    }

    @Test fun pantallaNoRobaFrasesNormales() {
        assertNull(atajoPantalla("what does the fox say", Idioma.EN))
        assertNull(atajoPantalla("explain quantum physics", Idioma.EN))
        assertNull(atajoPantalla("qu'est-ce que la photosynthèse ?", Idioma.FR))
        assertNull(atajoPantalla("lis-moi une histoire", Idioma.FR))
        assertNull(atajoPantalla("cosa dice la legge?", Idioma.IT))
        assertNull(atajoPantalla("spiegami la fotosintesi", Idioma.IT))
    }

    @Test fun pantallaDiceSusFrases() = runBlocking {
        fun h(c: ResultadoCaptura, i: Idioma, ver: String = "x") =
            HerramientaPantalla(Captura { c }, { p, _ -> if (ver == "eco") p else ver }, { it() }, idioma = en(i))
        val foto = java.io.ByteArrayOutputStream().also {
            javax.imageio.ImageIO.write(java.awt.image.BufferedImage(10, 10, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it)
        }.toByteArray()
        assertEquals(ResultadoHerramienta.Ok("What's on my screen?", ajeno = true), h(ResultadoCaptura.Ok(foto), Idioma.EN, "eco").ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Ok("I looked at the screen, but I didn't know what to say. Ask me another way."),
            h(ResultadoCaptura.Ok(foto), Idioma.EN, " ").ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Error("I couldn't take the screenshot: no hay portal."),
            h(ResultadoCaptura.Fallo("no hay portal"), Idioma.EN).ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Ok("Qu'y a-t-il sur mon écran ?", ajeno = true), h(ResultadoCaptura.Ok(foto), Idioma.FR, "eco").ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Ok("Cosa c'è sul mio schermo?", ajeno = true), h(ResultadoCaptura.Ok(foto), Idioma.IT, "eco").ejecutar(JsonObject(emptyMap())))
        val negada = h(ResultadoCaptura.Negada, Idioma.EN).ejecutar(JsonObject(emptyMap()))
        assertEquals(ResultadoHerramienta.Error(mensajePantallaNegada(Idioma.EN)), negada)
        assert(mensajePantallaNegada(Idioma.EN).startsWith("GNOME didn't let me see the screen."))
        assertEquals(MENSAJE_PANTALLA_NEGADA, mensajePantallaNegada(Idioma.ES))
    }

    // ---------- Música ----------

    private fun musica(t: String, i: Idioma) = atajoMusica(t, i)?.texto("accion")

    @Test fun musicaEnCuatroIdiomas() {
        assertEquals("pausar", musica("pause the music", Idioma.EN))
        assertEquals("pausar", musica("pause", Idioma.EN))
        assertEquals("reanudar", musica("resume the music", Idioma.EN))
        assertEquals("reanudar", musica("keep playing", Idioma.EN))
        assertEquals("siguiente", musica("next song", Idioma.EN))
        assertEquals("siguiente", musica("skip this song", Idioma.EN))
        assertEquals("anterior", musica("previous song", Idioma.EN))
        assertEquals("anterior", musica("go back a song", Idioma.EN))
        assertEquals("que_suena", musica("What song is this?", Idioma.EN))
        assertEquals("que_suena", musica("what's playing", Idioma.EN))
        assertEquals("pausar", musica("mets en pause", Idioma.FR))
        assertEquals("pausar", musica("arrête la musique", Idioma.FR))
        assertEquals("reanudar", musica("reprends la musique", Idioma.FR))
        assertEquals("siguiente", musica("chanson suivante", Idioma.FR))
        assertEquals("siguiente", musica("passe à la suivante", Idioma.FR))
        assertEquals("anterior", musica("chanson précédente", Idioma.FR))
        assertEquals("que_suena", musica("C'est quoi cette chanson ?", Idioma.FR))
        assertEquals("pausar", musica("metti in pausa", Idioma.IT))
        assertEquals("pausar", musica("ferma la musica", Idioma.IT))
        assertEquals("reanudar", musica("riprendi la musica", Idioma.IT))
        assertEquals("siguiente", musica("prossima canzone", Idioma.IT))
        assertEquals("siguiente", musica("salta questa canzone", Idioma.IT))
        assertEquals("anterior", musica("canzone precedente", Idioma.IT))
        assertEquals("que_suena", musica("Che canzone è questa?", Idioma.IT))
    }

    @Test fun musicaNoRobaFrasesNormales() {
        assertNull(musica("pause for a moment and think", Idioma.EN))
        assertNull(musica("next week I travel", Idioma.EN))
        assertNull(musica("pause café", Idioma.FR))
        assertNull(musica("la semaine suivante", Idioma.FR))
        assertNull(musica("pausa pranzo", Idioma.IT))
        assertNull(musica("la prossima settimana", Idioma.IT))
        assertNull(musica("stop", Idioma.IT)) // «stop» lo dice cualquiera: no es señal de italiano
    }

    @Test fun pausaEnEspanolEItalianoSeQuedaEnElActual() {
        val a = HerramientaMusica(ComandosFalsos()).atajoEn("pausa", setOf(Idioma.ES, Idioma.IT))!!
        assertEquals("pausar", a.args.texto("accion"))
        assertEquals(setOf(Idioma.ES, Idioma.IT), a.idiomas)
    }

    @Test fun musicaDiceSusFrases() = runBlocking {
        val spotify = "org.mpris.MediaPlayer2.spotify"
        val ruta = "--object-path /org/mpris/MediaPlayer2"
        val nombres = "gdbus call --session --dest org.freedesktop.DBus --object-path /org/freedesktop/DBus " +
            "--method org.freedesktop.DBus.ListNames"
        val prop = "gdbus call --session --dest $spotify $ruta --method org.freedesktop.DBus.Properties.Get org.mpris.MediaPlayer2.Player"
        val c = ComandosFalsos(mapOf(
            nombres to ok("(['$spotify'],)"),
            "$prop PlaybackStatus" to ok("(<'Playing'>,)"),
            "$prop Metadata" to ok("(<{'xesam:artist': <['Marc Anthony']>, 'xesam:title': <'Vivir Mi Vida'>}>,)"),
            "gdbus call --session --dest $spotify $ruta --method org.mpris.MediaPlayer2.Player.Pause" to ok("()"),
        ))
        assertEquals(ResultadoHerramienta.Ok("Now playing Vivir Mi Vida, by Marc Anthony.", ajeno = true),
            HerramientaMusica(c, en(Idioma.EN)).ejecutar(args("accion" to "que_suena")))
        assertEquals(ResultadoHerramienta.Ok("Paused."), HerramientaMusica(c, en(Idioma.EN)).ejecutar(args("accion" to "pausar")))
        assertEquals(ResultadoHerramienta.Ok("En pause."), HerramientaMusica(c, en(Idioma.FR)).ejecutar(args("accion" to "pausar")))
        assertEquals(ResultadoHerramienta.Ok("In pausa."), HerramientaMusica(c, en(Idioma.IT)).ejecutar(args("accion" to "pausar")))
        assertEquals(ResultadoHerramienta.Ok("Nothing is playing."),
            HerramientaMusica(ComandosFalsos(mapOf(nombres to ok("([],)"))), en(Idioma.EN)).ejecutar(args("accion" to "pausar")))
    }

    // ---------- Apps ----------

    @Test fun appsDiceSusFrases() = runBlocking {
        val c = tmp.newFolder("apps")
        val f = File(c, "spotify.desktop").apply { writeText("[Desktop Entry]\nType=Application\nName=Spotify") }
        val cmd = ComandosFalsos(mapOf("gio launch ${f.path}" to ok()))
        val h = HerramientaAbrirApp({ leerApps(listOf(c)) }, cmd, en(Idioma.EN))
        val a = h.atajoEn("open spotify", Idioma.entries.toSet())!!
        assertEquals(setOf(Idioma.EN), a.idiomas)
        assertEquals(ResultadoHerramienta.Ok("Opening Spotify."), h.ejecutar(a.args))
        assertEquals(ResultadoHerramienta.Error("I couldn't find the app tetris."), h.ejecutar(args("nombre" to "tetris")))
        assertEquals(ResultadoHerramienta.Ok("J'ouvre Spotify."), HerramientaAbrirApp({ leerApps(listOf(c)) }, cmd, en(Idioma.FR)).ejecutar(a.args))
        assertEquals(ResultadoHerramienta.Ok("Apro Spotify."), HerramientaAbrirApp({ leerApps(listOf(c)) }, cmd, en(Idioma.IT)).ejecutar(a.args))
    }

    // ---------- Web ----------

    private fun busca(t: String, i: Idioma) = atajoAbrirBusqueda(t, i)?.texto("consulta")

    @Test fun buscaEnCuatroIdiomas() {
        assertEquals("pizza near me", busca("search for pizza near me", Idioma.EN))
        assertEquals("minecraft tricks", busca("look up minecraft tricks on google", Idioma.EN))
        assertEquals("pizza pres de chez moi", busca("cherche pizza près de chez moi", Idioma.FR))
        assertEquals("astuces minecraft", busca("recherche astuces minecraft sur internet", Idioma.FR))
        assertEquals("pizza vicino a me", busca("cerca pizza vicino a me", Idioma.IT))
        assertEquals("trucchi minecraft", busca("cercami trucchi minecraft su google", Idioma.IT))
    }

    @Test fun buscaNoRobaFrasesNormales() {
        assertNull(busca("can you search for pizza?", Idioma.EN))
        assertNull(busca("I searched for pizza yesterday", Idioma.EN))
        assertNull(busca("je cherche mes clés", Idioma.FR))
        assertNull(busca("cherche à comprendre", Idioma.FR))
        assertNull(busca("cerca di dormire di più", Idioma.IT))
        assertNull(busca("cerco lavoro", Idioma.IT))
        assertNull(busca("Cerca de aquí hay un parque", Idioma.IT))
        assertNull(busca("cerca de mi casa abrieron una panadería", Idioma.IT))
    }

    @Test fun webDiceSusFrases() = runBlocking {
        val c = ComandosFalsos(mapOf("sh -c command -v firefox" to ok("/usr/bin/firefox"), "setsid -f firefox --search pizza" to ok()))
        assertEquals(ResultadoHerramienta.Ok("Done, I searched for it in Firefox."),
            HerramientaAbrirBusqueda(c, en(Idioma.EN)).ejecutar(args("consulta" to "pizza")))
        assertEquals(ResultadoHerramienta.Ok("Voilà, je l'ai cherché dans Firefox."),
            HerramientaAbrirBusqueda(c, en(Idioma.FR)).ejecutar(args("consulta" to "pizza")))
        assertEquals(ResultadoHerramienta.Ok("Fatto, l'ho cercato su Firefox."),
            HerramientaAbrirBusqueda(c, en(Idioma.IT)).ejecutar(args("consulta" to "pizza")))
        assertEquals(ResultadoHerramienta.Error("I couldn't find Firefox on this computer."),
            HerramientaAbrirBusqueda(ComandosFalsos(), en(Idioma.EN)).ejecutar(args("consulta" to "pizza")))
        assertEquals(ResultadoHerramienta.Error("I didn't find anything. Should I open it in Firefox? Say \"search for pizza\"."),
            HerramientaBuscarWeb(en(Idioma.EN)) { Busqueda.Ok(emptyList(), null) }.ejecutar(args("consulta" to "pizza")))
        assertEquals(ResultadoHerramienta.Error("Non ho trovato niente. Te lo apro su Firefox? Di' «cerca pizza»."),
            HerramientaBuscarWeb(en(Idioma.IT)) { Busqueda.Ok(emptyList(), null) }.ejecutar(args("consulta" to "pizza")))
    }

    // ---------- Recordatorio que suena ----------

    @Test fun recordatorioSuenaEnElIdioma() = runTest {
        val dao = AlmacenJson(File(tmp.root, "d.json")).recordatorios
        val avisos = mutableListOf<String>()
        val p = ProgramadorPc(dao, { _, texto -> avisos += texto }, backgroundScope, en(Idioma.EN), ahora = { testScheduler.currentTime })
        val r = Recordatorio(mensaje = "comprar pan", cuando = 1_000)
        p.programar(r.copy(id = dao.insertar(r)))
        advanceTimeBy(2_000); runCurrent()
        assertEquals(listOf("Reminder: comprar pan"), avisos)
    }

    @Test fun recordatorioPasadoEnElIdioma() = runTest {
        val dao = AlmacenJson(File(tmp.root, "d.json")).recordatorios
        dao.insertar(Recordatorio(mensaje = "llamar a mamá", cuando = 0))
        val avisos = mutableListOf<String>()
        advanceTimeBy(10_000)
        ProgramadorPc(dao, { _, texto -> avisos += texto }, backgroundScope, en(Idioma.FR), ahora = { testScheduler.currentTime })
            .rearmarAlIniciar()
        runCurrent()
        assertEquals(listOf("Tu as manqué : llamar a mamá"), avisos)
    }
}
