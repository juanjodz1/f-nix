package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.sistema.Comandos
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.Salida
import com.fenixasistente.pc.sistema.ok
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlegadaTest {
    private val vacio = JsonObject(emptyMap())

    @Test fun atajosDeLlegada() {
        assertEquals(vacio, atajoLlegada("Fénix, llegué"))
        assertEquals(vacio, atajoLlegada("Ya llegué a casa."))
        assertEquals(vacio, atajoLlegada("estoy en casa"))
        assertEquals("counter strike", atajoLlegada("Llegué, vamos a jugar Counter Strike")?.texto("juego"))
        assertEquals("hades", atajoLlegada("ya llegué y abre Hades")?.texto("juego"))
        assertEquals("hades", atajoLlegada("Sono a casa, giochiamo a Hades", Idioma.IT)?.texto("juego"))
        assertEquals("hades", atajoLlegada("Je suis rentrée, on joue à Hades", Idioma.FR)?.texto("juego"))
        assertEquals("hades", atajoLlegada("I'm home, let's play Hades", Idioma.EN)?.texto("juego"))
        assertEquals(vacio, atajoLlegada("I'm back", Idioma.EN))
    }

    @Test fun noSaltaConFrasesParecidas() {
        assertNull(atajoLlegada("¿Llegó el paquete?"))
        assertNull(atajoLlegada("llega a casa a las 5"))
        assertNull(atajoLlegada("cuando llegue a casa recuérdame sacar la basura"))
        assertNull(atajoLlegada("¿ya llegué?"))
        assertNull(atajoLlegada("I'm back", Idioma.ES))
        assertNull(atajoLlegada("llegué, vamos a jugar uno dos tres cuatro cinco seis"))
    }

    // ── La herramienta ──
    private val spotify = "org.mpris.MediaPlayer2.spotify"
    private val listNames = "gdbus call --session --dest org.freedesktop.DBus --object-path /org/freedesktop/DBus " +
        "--method org.freedesktop.DBus.ListNames"
    private val estado = "gdbus call --session --dest $spotify --object-path /org/mpris/MediaPlayer2 " +
        "--method org.freedesktop.DBus.Properties.Get org.mpris.MediaPlayer2.Player PlaybackStatus"
    private val play = listOf("gdbus", "call", "--session", "--dest", spotify, "--object-path", "/org/mpris/MediaPlayer2",
        "--method", "org.mpris.MediaPlayer2.Player.Play")
    private fun nombres(conSpotify: Boolean) = ok("(['org.freedesktop.DBus', ':1.7'${if (conSpotify) ", '$spotify'" else ""}],)")
    private val cs2 = JuegoSteam("730", "Counter-Strike 2")
    private val appSpotify = AppEscritorio("spotify", "Spotify", "/x/spotify.desktop")

    /** Comandos falsos donde ListNames muestra Spotify solo desde la llamada número [desde] (0 = nunca). */
    private class Bus(val falsos: ComandosFalsos, val desde: Int) : Comandos {
        var vecesListNames = 0
        override suspend fun correr(vararg args: String): Salida {
            if (args.last() == "org.freedesktop.DBus.ListNames") {
                vecesListNames++
                falsos.llamadas += args.toList()
                val esta = desde in 1..vecesListNames
                return ok("(['org.freedesktop.DBus'${if (esta) ", 'org.mpris.MediaPlayer2.spotify'" else ""}],)")
            }
            return falsos.correr(*args)
        }
    }

    private fun comandos(sonando: String = "Paused", conSpotify: Boolean = true) = ComandosFalsos(mapOf(
        listNames to nombres(conSpotify),
        estado to ok("(<'$sonando'>,)"),
        play.joinToString(" ") to ok(),
        "gio open steam://rungameid/730" to ok(),
        "gio open steam://rungameid/1145360" to ok(),
        "gio launch /x/spotify.desktop" to ok(),
        "gio launch /x/minecraft.desktop" to ok(),
    ))

    private var ms = 0L
    private var esperas = 0
    private fun herramienta(
        c: Comandos, apps: List<AppEscritorio> = listOf(appSpotify), juegos: List<JuegoSteam> = listOf(cs2),
        nombre: String = "Juan", hora: Int = 15, idioma: IdiomaActual = IdiomaActual(),
    ) = HerramientaLlegada(c, { apps }, { juegos }, { nombre }, idioma, hora = { hora }, ahora = { ms },
        esperar = { esperas++; ms += it })

    private fun juego(j: String) = JsonObject(mapOf("juego" to JsonPrimitive(j)))
    private fun texto(r: ResultadoHerramienta) = (r as ResultadoHerramienta.Ok).texto

    @Test fun saludaPoneSpotifyYAbreElJuego() = runBlocking {
        val c = comandos()
        assertEquals("¡Bienvenido, Juan! Buenas tardes. Puse Spotify y abrí Counter-Strike 2.",
            texto(herramienta(c).ejecutar(juego("counter strike"))))
        assertTrue(play in c.llamadas)
        assertTrue(listOf("gio", "open", "steam://rungameid/730") in c.llamadas)
    }

    @Test fun noTocaSpotifySiYaSuena() = runBlocking {
        val c = comandos(sonando = "Playing")
        herramienta(c).ejecutar(juego("counter strike"))
        assertFalse(play in c.llamadas)
    }

    @Test fun abreSpotifySiNoEstaYEspera() = runBlocking {
        val bus = Bus(comandos(), desde = 3)
        herramienta(bus).ejecutar(juego("counter strike"))
        assertTrue(listOf("gio", "launch", "/x/spotify.desktop") in bus.falsos.llamadas)
        assertEquals(2, esperas)
        assertTrue(play in bus.falsos.llamadas)
    }

    @Test fun sinSpotifyLoDiceYSigue() = runBlocking {
        val r = herramienta(comandos(conSpotify = false), apps = emptyList()).ejecutar(juego("counter strike"))
        assertEquals("¡Bienvenido, Juan! Buenas tardes. No encontré Spotify. Abrí Counter-Strike 2.", texto(r))
    }

    @Test fun noEsperaMasDe15Segundos() = runBlocking {
        val r = herramienta(Bus(comandos(), desde = 0)).ejecutar(juego("counter strike"))
        assertTrue(esperas in 1..30)
        assertTrue(texto(r), "No encontré Spotify." in texto(r))
    }

    @Test fun juegoQueNoEstaEnSteamSeBuscaEnApps() = runBlocking {
        val c = comandos()
        val r = herramienta(c, apps = listOf(appSpotify, AppEscritorio("mc", "Minecraft", "/x/minecraft.desktop")),
            juegos = emptyList()).ejecutar(juego("minecraft"))
        assertTrue(listOf("gio", "launch", "/x/minecraft.desktop") in c.llamadas)
        assertTrue(texto(r).endsWith("Puse Spotify y abrí Minecraft."))
    }

    @Test fun juegoQueNoExiste() = runBlocking {
        assertTrue(texto(herramienta(comandos()).ejecutar(juego("tetris"))).endsWith("No encontré tetris entre tus juegos."))
    }

    @Test fun siSteamFallaLoDice() = runBlocking {
        val r = herramienta(comandos(), juegos = listOf(JuegoSteam("9", "Portal 2"))).ejecutar(juego("portal"))
        assertTrue(texto(r), texto(r).endsWith("Puse Spotify. No pude abrir Portal 2."))
    }

    @Test fun sinJuegoPreguntaYEsperaRespuesta() = runBlocking {
        val c = comandos()
        val h = herramienta(c, juegos = listOf(cs2, JuegoSteam("1145360", "Hades")))
        assertEquals("¡Bienvenido, Juan! Buenas tardes. Puse Spotify. ¿A qué jugamos?", texto(h.ejecutar(vacio)))
        val a = h.atajoEn("Hades", setOf(Idioma.ES))
        assertNotNull(a)
        assertEquals("Abrí Hades.", texto(h.ejecutar(a!!.args)))
        assertTrue(listOf("gio", "open", "steam://rungameid/1145360") in c.llamadas)
        assertNull(h.atajoEn("Hades", setOf(Idioma.ES)))
    }

    @Test fun laEsperaCaducaALos30s() = runBlocking {
        val h = herramienta(comandos())
        h.ejecutar(vacio)
        ms += 30_001
        assertNull(h.atajoEn("Hades", setOf(Idioma.ES)))
    }

    @Test fun laEsperaNoTomaPreguntasNiFrasesLargas() = runBlocking {
        val h = herramienta(comandos())
        h.ejecutar(vacio)
        assertNull(h.atajoEn("¿qué hora es?", setOf(Idioma.ES)))
        assertNull(h.atajoEn("mejor recuérdame mañana sacar la basura temprano", setOf(Idioma.ES)))
    }

    @Test fun respuestaNegativaNoAbreNada() = runBlocking {
        val c = comandos()
        val h = herramienta(c)
        h.ejecutar(vacio)
        val antes = c.llamadas.size
        assertEquals("Vale.", texto(h.ejecutar(h.atajoEn("Nada, gracias.", setOf(Idioma.ES))!!.args)))
        assertEquals(antes, c.llamadas.size)
    }

    @Test fun buenosDiasYNochesSinNombre() = runBlocking {
        assertTrue(texto(herramienta(comandos(), nombre = "", hora = 8).ejecutar(juego("counter strike")))
            .startsWith("¡Bienvenido! Buenos días."))
        assertTrue(texto(herramienta(comandos(), hora = 22).ejecutar(juego("counter strike")))
            .startsWith("¡Bienvenido, Juan! Buenas noches."))
    }

    @Test fun enIngles() = runBlocking {
        val en = IdiomaActual(Idioma.entries.toSet()).also { it.valor = Idioma.EN }
        assertEquals("Welcome, Juan! Good afternoon. I put on Spotify and opened Counter-Strike 2.",
            texto(herramienta(comandos(), idioma = en).ejecutar(juego("counter strike"))))
    }

    @Test fun elAtajoDeLaHerramientaUsaLosCuatroIdiomas() {
        assertNotNull(herramienta(comandos()).atajoEn("I'm home", setOf(Idioma.ES, Idioma.EN)))
        assertNull(herramienta(comandos()).atajoEn("Hades", setOf(Idioma.ES)))
    }

    @Test fun enEsperaLasOrdenesNormalesSiguenSuCamino() = runBlocking {
        val h = herramienta(comandos(), apps = listOf(appSpotify, AppEscritorio("music", "Música", "/x/music.desktop")))
        h.ejecutar(vacio)
        assertNull(h.atajoEn("pausa la música", setOf(Idioma.ES)))
        assertNull(h.atajoEn("sube el volumen", setOf(Idioma.ES)))
        assertNotNull(h.atajoEn("counter strike", setOf(Idioma.ES)))
        assertNotNull(h.atajoEn("no", setOf(Idioma.ES)))
    }

    @Test fun respuestasConALoEncuentran() = runBlocking {
        val c = comandos()
        val h = herramienta(c)
        h.ejecutar(vacio)
        val a = h.atajoEn("A Counter Strike", setOf(Idioma.ES))
        assertNotNull(a)
        assertEquals("Abrí Counter-Strike 2.", texto(h.ejecutar(a!!.args)))
        assertEquals("counter", atajoLlegada("llegué, vamos a jugar al Counter")?.texto("juego"))
        assertTrue(texto(herramienta(comandos()).ejecutar(atajoLlegada("llegué, vamos a jugar al Counter")!!))
            .endsWith("abrí Counter-Strike 2."))
    }
}
