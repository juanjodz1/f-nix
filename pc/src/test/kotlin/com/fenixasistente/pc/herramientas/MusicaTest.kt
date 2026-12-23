package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.Salida
import com.fenixasistente.pc.sistema.ok
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicaTest {
    private val spotify = "org.mpris.MediaPlayer2.spotify"
    private val firefox = "org.mpris.MediaPlayer2.firefox.instance_1_42"
    private val metadatos = "(<{'mpris:trackid': <'/com/spotify/track/2xyz'>, 'mpris:length': <uint64 250000000>, " +
        "'xesam:album': <'Marc Anthony 3.0'>, 'xesam:artist': <['Marc Anthony']>, 'xesam:title': <'Vivir Mi Vida'>}>,)"

    private fun listNames(vararg extra: String) = "gdbus call --session --dest org.freedesktop.DBus --object-path " +
        "/org/freedesktop/DBus --method org.freedesktop.DBus.ListNames" to
        ok("(['org.freedesktop.DBus', ':1.7', ${extra.joinToString(", ") { "'$it'" }}],)")

    private fun propiedad(rep: String, nombre: String) = "gdbus call --session --dest $rep --object-path /org/mpris/MediaPlayer2 " +
        "--method org.freedesktop.DBus.Properties.Get org.mpris.MediaPlayer2.Player $nombre"

    private fun metodo(rep: String, m: String) =
        "gdbus call --session --dest $rep --object-path /org/mpris/MediaPlayer2 --method org.mpris.MediaPlayer2.Player.$m"

    private fun accion(a: String) = JsonObject(mapOf("accion" to JsonPrimitive(a)))

    @Test fun encuentraReproductores() {
        assertEquals(listOf(spotify, firefox),
            reproductores("(['org.freedesktop.DBus', '$spotify', ':1.5', '$firefox', 'org.gnome.Shell'],)"))
    }

    @Test fun parseaMetadatos() {
        assertEquals("Vivir Mi Vida" to "Marc Anthony", parsearMetadatos(metadatos))
        assertEquals("Don't Stop" to null, parsearMetadatos("(<{'xesam:title': <\"Don't Stop\">}>,)"))
        assertEquals(null to null, parsearMetadatos("(<@a{sv} {}>,)"))
        // Salida real de gdbus con un reproductor simulado (dbus-run-session):
        assertEquals("Don't Stop Me Now" to "Queen", parsearMetadatos("(<{'xesam:title': <\"Don't Stop Me Now\">, " +
            "'xesam:artist': <['Queen']>, 'xesam:album': <'Jazz'>, 'mpris:length': <int64 209000000>}>,)"))
    }

    @Test fun prefiereElQueSuena() {
        assertEquals(firefox, elegirReproductor(mapOf(spotify to "Paused", firefox to "Playing")))
        assertEquals(spotify, elegirReproductor(mapOf(firefox to "Stopped", spotify to "Paused")))
        assertNull(elegirReproductor(emptyMap()))
    }

    @Test fun atajos() {
        assertEquals("pausar", atajoMusica("pausa la música")!!.texto("accion"))
        assertEquals("siguiente", atajoMusica("siguiente canción")!!.texto("accion"))
        assertEquals("que_suena", atajoMusica("¿qué canción es esta?")!!.texto("accion"))
        assertEquals("anterior", atajoMusica("pon la anterior")!!.texto("accion"))
        assertEquals("reanudar", atajoMusica("dale play")!!.texto("accion"))
        assertNull(atajoMusica("¿qué es la música clásica?"))
        assertNull(atajoMusica("abre spotify"))
    }

    @Test fun sinReproductoresDiceQueNoHayNada() = runBlocking {
        val c = ComandosFalsos(mapOf(listNames()))
        assertEquals(ResultadoHerramienta.Ok("No hay nada sonando."), HerramientaMusica(c).ejecutar(accion("pausar")))
        assertEquals(ResultadoHerramienta.Ok("No hay nada sonando."), HerramientaMusica(c).ejecutar(accion("que_suena")))
    }

    @Test fun queSuenaDiceTituloYArtista() = runBlocking {
        val c = ComandosFalsos(mapOf(
            listNames(spotify), propiedad(spotify, "PlaybackStatus") to ok("(<'Playing'>,)"),
            propiedad(spotify, "Metadata") to ok(metadatos),
        ))
        assertEquals(ResultadoHerramienta.Ok("Suena Vivir Mi Vida, de Marc Anthony.", ajeno = true), HerramientaMusica(c).ejecutar(accion("que_suena")))
    }

    @Test fun pausaElQueSuena() = runBlocking {
        val c = ComandosFalsos(mapOf(
            listNames(spotify, firefox),
            propiedad(spotify, "PlaybackStatus") to ok("(<'Paused'>,)"),
            propiedad(firefox, "PlaybackStatus") to ok("(<'Playing'>,)"),
            metodo(firefox, "Pause") to ok("()"),
        ))
        assertEquals(ResultadoHerramienta.Ok("Pausado."), HerramientaMusica(c).ejecutar(accion("pausar")))
        assertTrue(c.llamadas.any { it.joinToString(" ") == metodo(firefox, "Pause") })
    }

    @Test fun sinGdbus() = runBlocking {
        val r = HerramientaMusica(ComandosFalsos()).ejecutar(accion("pausar"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Error)
    }

    @Test fun falloDelReproductor() = runBlocking {
        val c = ComandosFalsos(mapOf(
            listNames(spotify), propiedad(spotify, "PlaybackStatus") to ok("(<'Playing'>,)"),
            metodo(spotify, "Next") to Salida(1, "Error: GDBus.Error"),
        ))
        assertEquals(ResultadoHerramienta.Error("El reproductor no me hizo caso."), HerramientaMusica(c).ejecutar(accion("siguiente")))
    }
}
