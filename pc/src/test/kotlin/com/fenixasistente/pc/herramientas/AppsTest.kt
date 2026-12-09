package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun escribir(carpeta: File, id: String, contenido: String) =
        File(carpeta, "$id.desktop").apply { parentFile.mkdirs(); writeText(contenido.trimIndent()) }

    @Test fun leeNombreEnEspanolYSaltaOcultas() {
        val c = tmp.newFolder("apps")
        escribir(c, "org.gnome.Calculator", """
            [Desktop Entry]
            Type=Application
            Name=Calculator
            Name[es]=Calculadora
            Exec=gnome-calculator
            [Desktop Action nueva]
            Name=Otra cosa
        """)
        escribir(c, "oculta", "[Desktop Entry]\nType=Application\nName=Oculta\nNoDisplay=true")
        escribir(c, "borrada", "[Desktop Entry]\nType=Application\nName=Borrada\nHidden=true")
        escribir(c, "enlace", "[Desktop Entry]\nType=Link\nName=Enlace")
        val apps = leerApps(listOf(c))
        assertEquals(listOf("Calculadora"), apps.map { it.nombre })
        assertEquals("org.gnome.Calculator", apps.single().id)
    }

    @Test fun laPrimeraCarpetaGana() {
        val local = tmp.newFolder("local"); val sistema = tmp.newFolder("sistema")
        escribir(local, "firefox", "[Desktop Entry]\nType=Application\nName=Mi Firefox")
        escribir(sistema, "firefox", "[Desktop Entry]\nType=Application\nName=Firefox")
        assertEquals(listOf("Mi Firefox"), leerApps(listOf(local, sistema)).map { it.nombre })
    }

    @Test fun carpetasEstandar() {
        val cs = carpetasDeApps(mapOf("HOME" to "/home/j", "XDG_DATA_DIRS" to "/usr/local/share:/usr/share"))
        assertEquals(File("/home/j/.local/share/applications"), cs.first())
        assertTrue(cs.contains(File("/usr/share/applications")))
        assertTrue(cs.contains(File("/var/lib/flatpak/exports/share/applications")))
    }

    @Test fun abreLaQueMasSeParece() = runBlocking {
        val c = tmp.newFolder("apps")
        val f = escribir(c, "spotify", "[Desktop Entry]\nType=Application\nName=Spotify")
        escribir(c, "firefox", "[Desktop Entry]\nType=Application\nName=Firefox")
        val cmd = ComandosFalsos(mapOf("gio launch ${f.path}" to ok()))
        val h = HerramientaAbrirApp({ leerApps(listOf(c)) }, cmd)
        val r = h.ejecutar(h.atajo("abre spotify")!!)
        assertEquals(ResultadoHerramienta.Ok("Abriendo Spotify."), r)
    }

    @Test fun appQueNoExiste() = runBlocking {
        val c = tmp.newFolder("apps")
        escribir(c, "firefox", "[Desktop Entry]\nType=Application\nName=Firefox")
        val h = HerramientaAbrirApp({ leerApps(listOf(c)) }, ComandosFalsos())
        assertEquals(ResultadoHerramienta.Error("No encontré la aplicación tetris."),
            h.ejecutar(JsonObject(mapOf("nombre" to JsonPrimitive("tetris")))))
    }

    @Test fun releeSiNoLaEncuentra() = runBlocking {
        val c = tmp.newFolder("apps")
        var lecturas = 0
        val h = HerramientaAbrirApp({ lecturas++; leerApps(listOf(c)) }, ComandosFalsos())
        h.ejecutar(JsonObject(mapOf("nombre" to JsonPrimitive("tetris"))))
        h.ejecutar(JsonObject(mapOf("nombre" to JsonPrimitive("tetris"))))
        assertEquals(3, lecturas)   // 1ª lectura + relectura por cada fallo
    }
}
