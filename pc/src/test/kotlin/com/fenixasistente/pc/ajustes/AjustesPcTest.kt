package com.fenixasistente.pc.ajustes

import org.junit.Assert.assertEquals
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
}
