package com.fenixasistente.pc.correo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate

class ContactosTest {
    @get:Rule val tmp = TemporaryFolder()
    private val hoy = LocalDate.of(2026, 12, 23)
    private fun archivo() = File(tmp.root, "fenix/contactos.json")
    private fun c(nombre: String, correo: String) = Contacto(nombre, correo, hoy)
    private fun modo(f: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath()))

    @Test fun correoDictadoPorVoz() {
        assertEquals("mama@gmail.com", correoDictado("mamá arroba gmail punto com"))
        assertEquals("juan.perez@hotmail.es", correoDictado("juan punto perez arroba hotmail punto es"))
        assertEquals("juan.perez@gmail.com", correoDictado("juan.perez@gmail.com"))
        assertEquals("juan.perez@gmail.com", correoDictado("Juan.Perez@gmail.com."))
        assertEquals("ana@ejemplo.it", correoDictado("ana chiocciola ejemplo punto it"))
        assertEquals("ana@ejemplo.com", correoDictado("ana at ejemplo dot com"))
        assertEquals("ana@ejemplo.fr", correoDictado("ana arobase ejemplo point fr"))
        assertEquals("ana_b-c@ejemplo.com", correoDictado("ana guion bajo b guion c arroba ejemplo punto com"))
        assertNull(correoDictado("hola"))
        assertNull(correoDictado("a@b"))
        assertNull(correoDictado("a@b.co y c@d.co"))
    }

    @Test fun guardaLeeYQuedaSoloParaElUsuario() {
        val contactos = Contactos(archivo())
        assertFalse(contactos.existe())
        assertTrue(contactos.todos().isEmpty())
        contactos.agregar(c("Mamá", "mama@ejemplo.com"))
        contactos.agregar(c("mi jefe", "jefe@ejemplo.com"))
        assertEquals(listOf(c("Mamá", "mama@ejemplo.com"), c("mi jefe", "jefe@ejemplo.com")), Contactos(archivo()).todos())
        assertEquals("rw-------", modo(archivo()))
        assertEquals("no quedan temporales", listOf("contactos.json"), archivo().parentFile.list()!!.toList())
    }

    @Test fun agregarReemplazaElMismoNombreYQuitarLoBorra() {
        val contactos = Contactos(archivo())
        contactos.agregar(c("mi mamá", "vieja@ejemplo.com"))
        contactos.agregar(c("Mamá", "nueva@ejemplo.com"))
        assertEquals(listOf(c("Mamá", "nueva@ejemplo.com")), contactos.todos())
        contactos.quitar("mama")
        assertTrue(contactos.todos().isEmpty())
        assertEquals("rw-------", modo(archivo()))
    }

    @Test fun buscaPorPalabrasYPrefiereElNombreExacto() {
        val contactos = Contactos(archivo())
        contactos.agregar(c("Mamá", "mama@ejemplo.com"))
        assertEquals(listOf("mama@ejemplo.com"), contactos.buscar("mi mamá").map { it.correo })
        contactos.agregar(c("la mamá de Ana", "otra@ejemplo.com"))
        assertEquals(listOf("mama@ejemplo.com"), contactos.buscar("mamá").map { it.correo })
        assertEquals(listOf("otra@ejemplo.com"), contactos.buscar("Ana").map { it.correo })
        contactos.agregar(c("jefe de obra", "obra@ejemplo.com"))
        contactos.agregar(c("jefe de ventas", "ventas@ejemplo.com"))
        assertEquals(2, contactos.buscar("mi jefe").size)
        assertTrue(contactos.buscar("papá").isEmpty())
        assertTrue("solo relleno no busca", contactos.buscar("mi").isEmpty())
    }

    @Test fun archivoRotoSeApartaYSeLeeVacio() {
        archivo().parentFile.mkdirs()
        archivo().writeText("{ esto no es json")
        val contactos = Contactos(archivo())
        assertTrue(contactos.todos().isEmpty())
        assertEquals("{ esto no es json", File(archivo().path + ".roto").readText())
        assertFalse(archivo().exists())
    }

    @Test fun unaFechaQueFaltaOEstaMalNoRompeLaLista() {
        archivo().parentFile.mkdirs()
        archivo().writeText(
            """[{"nombre":"a","correo":"a@ejemplo.com"},{"nombre":"b","correo":"b@ejemplo.com","desde":"ayer"},""" +
                """{"nombre":"c","correo":"c@ejemplo.com","desde":"2026-12-23"}]""",
        )
        assertEquals(listOf("a", "b", "c"), Contactos(archivo()).todos().map { it.nombre })
        assertTrue(archivo().exists())
        assertFalse(File(archivo().path + ".roto").exists())
    }

    @Test fun unaDireccionInvalidaEnElArchivoNoSeUsa() {
        archivo().parentFile.mkdirs()
        archivo().writeText(
            """[{"nombre":"a","correo":"no es","desde":"2026-12-23"},{"nombre":"b","correo":"b@ejemplo.com","desde":"2026-12-23"}]""",
        )
        assertEquals(listOf("b"), Contactos(archivo()).todos().map { it.nombre })
    }
}
