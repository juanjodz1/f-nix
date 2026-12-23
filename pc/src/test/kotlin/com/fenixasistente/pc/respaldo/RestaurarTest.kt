package com.fenixasistente.pc.respaldo

import com.fenixasistente.pc.archivos.PapeleraSistema
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RestaurarTest {
    @get:Rule val tmp = TemporaryFolder()

    private val hoy = LocalDate.of(2026, 12, 22)

    /** Mueve a una carpeta aparte en vez de usar `gio trash`, y apunta lo que recibió. */
    private inner class PapeleraFalsa(private val funciona: Boolean = true) : PapeleraSistema {
        val recibidos = mutableListOf<String>()

        override suspend fun mandar(f: File): Boolean {
            if (!funciona) return false
            recibidos += f.name
            val cubo = File(tmp.root, "papelera").apply { mkdirs() }
            Files.move(f.toPath(), File(cubo, "${recibidos.size}-${f.name}").toPath())
            return true
        }
    }

    private fun archivo(base: File, ruta: String, texto: String): File =
        File(base, ruta).also { it.parentFile.mkdirs(); it.writeText(texto) }

    private fun fuentes(): Fuentes = Fuentes(
        File(tmp.root, "casa/vault"),
        File(tmp.root, "conf/datos.json"),
        File(tmp.root, "conf/ajustes.json"),
    )

    /** Fuentes con una nota "viejo" y su copia ya hecha. */
    private fun conCopia(): Pair<Fuentes, File> {
        val f = fuentes()
        archivo(f.vault, "Notas/a.md", "viejo")
        archivo(f.datos.parentFile, "datos.json", "[1]")
        archivo(f.ajustes.parentFile, "ajustes.json", "{\"x\":1}")
        return f to hacerCopia(f, tmp.newFolder("usb"), hoy)
    }

    private fun zipAMano(vararg entradas: Pair<String, String>): File {
        val zip = tmp.newFile("a-mano.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            entradas.forEach { (nombre, texto) ->
                z.putNextEntry(ZipEntry(nombre))
                z.write(texto.toByteArray())
                z.closeEntry()
            }
        }
        return zip
    }

    private fun restaurarYa(zip: File, f: Fuentes, p: PapeleraSistema) = runBlocking { restaurar(zip, f, p) }

    /** Junto al vault no puede quedar la carpeta temporal. */
    private fun sinTemporales(f: Fuentes) = assertEquals(listOf(f.vault.name), f.vault.parentFile.list()!!.toList())

    @Test fun restauraYMandaLoQueSobraALaPapelera() {
        val (f, zip) = conCopia()
        archivo(f.vault, "Notas/a.md", "nuevo")
        archivo(f.vault, "Notas/b.md", "sobra")
        val papelera = PapeleraFalsa()

        restaurarYa(zip, f, papelera)

        assertEquals("viejo", File(f.vault, "Notas/a.md").readText())
        assertFalse(File(f.vault, "Notas/b.md").exists())
        assertEquals(listOf("b.md"), papelera.recibidos)
        sinTemporales(f)
    }

    @Test fun restauraLosContactosSoloLegiblesPorElUsuario() {
        val (f, _) = conCopia()
        val contactos = File(tmp.root, "conf/contactos.json")
        contactos.writeText("[1]")
        val zip = hacerCopia(f, tmp.newFolder("usb2"), hoy)
        contactos.delete()

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("[1]", contactos.readText())
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(contactos.toPath())))
    }

    @Test fun unaCopiaSinContactosNoTocaLosActuales() {
        val (f, zip) = conCopia()
        val contactos = File(tmp.root, "conf/contactos.json").also { it.writeText("[3]") }

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("[3]", contactos.readText())
    }

    @Test fun restauraDatosYAjustes() {
        val (f, zip) = conCopia()
        f.datos.writeText("[2]")
        f.ajustes.delete()

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("[1]", f.datos.readText())
        assertEquals("{\"x\":1}", f.ajustes.readText())
    }

    @Test fun rechazaRutasQueSalen() {
        val (f, _) = conCopia()
        archivo(f.vault, "Notas/b.md", "se queda")
        val malas = listOf(
            "../x", "/etc/x", "vault/../../x", "vault/..", "vault//etc/x", "vault/", "vault/./a", "otro.txt",
        )
        for (mala in malas) {
            // La entrada buena va primero: nada se escribe hasta haber validado todas.
            val zip = zipAMano("vault/Notas/a.md" to "malo", "datos.json" to "[9]", mala to "fuera")
            val papelera = PapeleraFalsa()

            assertThrows(mala, IllegalArgumentException::class.java) { restaurarYa(zip, f, papelera) }

            assertEquals("viejo", File(f.vault, "Notas/a.md").readText())
            assertEquals("se queda", File(f.vault, "Notas/b.md").readText())
            assertEquals("[1]", f.datos.readText())
            assertTrue(papelera.recibidos.isEmpty())
            assertFalse(File(tmp.root, "x").exists())
            assertFalse(File(tmp.root, "casa/x").exists())
            sinTemporales(f)
            zip.delete()
        }
    }

    @Test fun enlaceEnElVaultNoSeSigue() {
        val (f, zip) = conCopia()
        val fuera = archivo(tmp.root, "fuera.txt", "intacto")
        val nota = File(f.vault, "Notas/a.md").toPath()
        Files.delete(nota)
        Files.createSymbolicLink(nota, fuera.toPath())

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("intacto", fuera.readText())
        assertFalse(Files.isSymbolicLink(nota))
        assertEquals("viejo", nota.toFile().readText())
    }

    @Test fun carpetaEnlazadaEnElVaultNoSeSigue() {
        val (f, zip) = conCopia()
        val fuera = tmp.newFolder("fuera")
        archivo(fuera, "a.md", "intacto")
        archivo(fuera, "otro.md", "también")
        File(f.vault, "Notas").deleteRecursively()
        val notas = File(f.vault, "Notas").toPath()
        Files.createSymbolicLink(notas, fuera.toPath())

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("intacto", File(fuera, "a.md").readText())
        assertEquals("también", File(fuera, "otro.md").readText())
        assertFalse(Files.isSymbolicLink(notas))
        assertEquals("viejo", File(f.vault, "Notas/a.md").readText())
    }

    @Test fun cambiaArchivoPorCarpetaYCarpetaPorArchivo() {
        val (f, _) = conCopia()
        archivo(f.vault, "x/dentro.md", "sobra")
        archivo(f.vault, "y", "sobra")
        val zip = zipAMano("vault/x" to "archivo", "vault/y/z.md" to "en carpeta")

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("archivo", File(f.vault, "x").readText())
        assertEquals("en carpeta", File(f.vault, "y/z.md").readText())
    }

    @Test fun creaElVaultSiSeBorro() {
        val (f, zip) = conCopia()
        f.vault.parentFile.deleteRecursively()

        restaurarYa(zip, f, PapeleraFalsa())

        assertEquals("viejo", File(f.vault, "Notas/a.md").readText())
        sinTemporales(f)
    }

    @Test fun siLaPapeleraFallaNoSeEscribeNada() {
        val (f, zip) = conCopia()
        archivo(f.vault, "Notas/a.md", "nuevo")
        archivo(f.vault, "Notas/b.md", "sobra")
        f.datos.writeText("[2]")

        assertThrows(IOException::class.java) { restaurarYa(zip, f, PapeleraFalsa(funciona = false)) }

        assertEquals("nuevo", File(f.vault, "Notas/a.md").readText())
        assertEquals("sobra", File(f.vault, "Notas/b.md").readText())
        assertEquals("[2]", f.datos.readText())
        sinTemporales(f)
    }

    @Test fun copiaDanadaNoTocaNada() {
        val (f, _) = conCopia()
        archivo(f.vault, "Notas/b.md", "se queda")
        val texto = "contenido sin comprimir"
        val zip = tmp.newFile("rota.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.setLevel(0)
            z.putNextEntry(ZipEntry("vault/Notas/a.md"))
            z.write(texto.toByteArray())
            z.closeEntry()
        }
        val bytes = zip.readBytes()
        val donde = String(bytes, Charsets.ISO_8859_1).indexOf(texto)
        bytes[donde] = 'X'.code.toByte()
        zip.writeBytes(bytes)
        val papelera = PapeleraFalsa()

        assertThrows(IOException::class.java) { restaurarYa(zip, f, papelera) }

        assertEquals("viejo", File(f.vault, "Notas/a.md").readText())
        assertTrue(papelera.recibidos.isEmpty())
        sinTemporales(f)
    }
}
