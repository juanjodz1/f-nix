package com.fenixasistente.pc.ajustes

import com.fenixasistente.app.activacion.Sensibilidad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AjustesPcTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun ajustesIdaYVuelta() {
        val f = File(tmp.root, "fenix/ajustes.json")
        assertEquals(AjustesPc(), cargar(f))
        val a = AjustesPc(nombre = "Juan", ciudad = "Cali", arrancarConSesion = true)
        guardar(f, a)
        assertEquals(a, cargar(f))
        f.writeText("{roto")
        assertEquals(AjustesPc(), cargar(f))
    }

    @Test fun ajustesViejosCarganConVoz() {
        val f = File(tmp.root, "ajustes.json")
        f.writeText("{\"nombre\":\"Juan\",\"ciudad\":\"Cali\",\"arrancarConSesion\":false}")
        val a = cargar(f)
        assertEquals("Juan", a.nombre)
        assertTrue(a.escucharFrase)
        assertEquals(Sensibilidad.MEDIA, a.sensibilidad)
        assertTrue(a.responderEnVoz)
    }

    @Test fun ajustesDeVozIdaYVuelta() {
        val f = File(tmp.root, "ajustes.json")
        val a = AjustesPc(escucharFrase = false, sensibilidad = Sensibilidad.ALTA, responderEnVoz = false)
        guardar(f, a)
        assertEquals(a, cargar(f))
        f.writeText("{\"sensibilidad\":\"RARA\"}")
        assertEquals(Sensibilidad.MEDIA, cargar(f).sensibilidad)
    }

    @Test fun autoarranqueApuntaAlRepo() {
        assertEquals(File("/home/x/.config/autostart/fenix.desktop"), archivoAutoarranque(File("/home/x")))
        val c = contenidoAutoarranque(File("/home/x/f-nix"))
        assertTrue(c, c.contains("Exec=fish /home/x/f-nix/pc/fenix.fish"))
        assertTrue(c, c.contains("Name=Fénix"))
        assertTrue(c, c.contains("X-GNOME-Autostart-enabled=true"))
    }

    @Test fun activarYDesactivarAutoarranque() {
        val home = tmp.newFolder("home")
        aplicarAutoarranque(true, home, File("/r"))
        assertTrue(archivoAutoarranque(home).exists())
        aplicarAutoarranque(false, home, File("/r"))
        assertTrue(!archivoAutoarranque(home).exists())
    }

    @Test fun modeloNubeIdaYVuelta() {
        val f = File(tmp.root, "ajustes.json")
        f.writeText("{\"nombre\":\"Juan\"}")
        assertEquals("claude-opus-5-5", cargar(f).modeloNube)
        val a = AjustesPc(modeloNube = "claude-haiku-5-5")
        guardar(f, a)
        assertEquals("claude-haiku-5-5", cargar(f).modeloNube)
    }

    @Test fun carpetaObsidianIdaYVuelta() {
        val f = File(tmp.root, "ajustes.json")
        f.writeText("{\"nombre\":\"Juan\"}")
        assertEquals("", cargar(f).carpetaObsidian)
        val casa = File("/home/juan")
        assertEquals(File(casa, "Obsidian/Fénix"), carpetaVault(AjustesPc(), casa))
        val a = AjustesPc(carpetaObsidian = "/home/juan/Notas Fénix")
        guardar(f, a)
        assertEquals("/home/juan/Notas Fénix", cargar(f).carpetaObsidian)
        assertEquals(File("/home/juan/Notas Fénix"), carpetaVault(a, casa))
        assertEquals(File(casa, "mi vault"), carpetaVault(AjustesPc(carpetaObsidian = "~/mi vault"), casa))
    }

    @Test fun carpetaRespaldoVaciaEsNull() {
        val casa = File("/home/juan")
        assertNull(carpetaRespaldo(AjustesPc(), casa))
        assertNull(carpetaRespaldo(AjustesPc(carpetaRespaldo = "   "), casa))
        assertEquals(casa, carpetaRespaldo(AjustesPc(carpetaRespaldo = "~"), casa))
        assertEquals(File(casa, "copias"), carpetaRespaldo(AjustesPc(carpetaRespaldo = "~/copias"), casa))
        assertEquals(File("/run/media/juan/USB/Fénix"), carpetaRespaldo(AjustesPc(carpetaRespaldo = " /run/media/juan/USB/Fénix "), casa))
    }

    @Test fun ajustesGuardanCarpetaRespaldo() {
        val f = File(tmp.root, "ajustes.json")
        f.writeText("{\"nombre\":\"Juan\"}")
        assertEquals("", cargar(f).carpetaRespaldo)
        guardar(f, AjustesPc(carpetaRespaldo = "/run/media/juan/USB/Fénix"))
        assertEquals("/run/media/juan/USB/Fénix", cargar(f).carpetaRespaldo)
    }

    @Test fun usarClaveApiApagadoPorDefectoYIdaYVuelta() {
        val f = File(tmp.root, "ajustes.json")
        f.writeText("{\"nombre\":\"Juan\"}")
        assertFalse(cargar(f).usarClaveApi)
        guardar(f, AjustesPc(usarClaveApi = true))
        assertTrue(cargar(f).usarClaveApi)
    }
}
