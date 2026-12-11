package com.fenixasistente.pc.archivos

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDateTime

class PapeleraTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun restaurarIgnoraEntradasAnteriores() = runBlocking {
        val home = tmp.newFolder("home")
        val f = File(home, "a.txt").apply { writeText("viejo") }
        val papelera = PapeleraFalsa(tmp.newFolder("Trash")) { LocalDateTime.now().minusHours(2) }
        papelera.mandar(f)
        assertFalse(restaurarDePapelera(f, Instant.now().minusSeconds(60), papelera.carpeta))
        assertFalse(f.exists())
    }

    @Test fun restaurarDecodificaEspaciosYTildes() = runBlocking {
        val home = tmp.newFolder("home")
        val f = File(home, "Año Nuevo 🎉 + fiesta.jpg").apply { writeText("foto") }
        val papelera = PapeleraFalsa(tmp.newFolder("Trash"))
        val desde = Instant.now().minusSeconds(1)
        papelera.mandar(f)
        assertTrue(restaurarDePapelera(f, desde, papelera.carpeta))
        assertEquals("foto", f.readText())
        assertEquals(0, File(papelera.carpeta, "info").list()!!.size)
    }
}

