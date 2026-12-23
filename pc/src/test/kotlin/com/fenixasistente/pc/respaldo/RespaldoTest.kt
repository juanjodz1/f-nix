package com.fenixasistente.pc.respaldo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class RespaldoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val hoy = LocalDate.of(2026, 12, 22)

    private fun archivo(base: File, ruta: String, texto: String): File =
        File(base, ruta).also { it.parentFile.mkdirs(); it.writeText(texto) }

    private fun fuentes(): Fuentes {
        val vault = tmp.newFolder("vault")
        archivo(vault, "Notas/a.md", "nota a")
        archivo(vault, "Sobre mí.md", "soy yo")
        archivo(vault, ".obsidian/app.json", "{}")
        val datos = archivo(tmp.root, "conf/datos.json", "[1]")
        val ajustes = archivo(tmp.root, "conf/ajustes.json", "{\"x\":1}")
        return Fuentes(vault, datos, ajustes)
    }

    @Test fun copiaContieneLosContactos() {
        val f = fuentes()
        archivo(tmp.root, "conf/contactos.json", "[2]")

        val zip = hacerCopia(f, tmp.newFolder("usb"), hoy)

        assertEquals("[2]", contenido(zip)["contactos.json"])
    }

    private fun contenido(zip: File): Map<String, String> = ZipFile(zip).use { z ->
        z.entries().asSequence().associate { it.name to z.getInputStream(it).readBytes().decodeToString() }
    }

    @Test fun nombreDeLaCopia() {
        assertEquals("Fénix-2026-12-22.zip", nombreCopia(hoy))
    }

    @Test fun copiaContieneVaultDatosYAjustes() {
        val usb = tmp.newFolder("usb")

        val zip = hacerCopia(fuentes(), usb, hoy)

        assertEquals(File(usb, "Fénix-2026-12-22.zip"), zip)
        assertEquals(
            mapOf(
                "vault/Notas/a.md" to "nota a",
                "vault/Sobre mí.md" to "soy yo",
                "vault/.obsidian/app.json" to "{}",
                "datos.json" to "[1]",
                "ajustes.json" to "{\"x\":1}",
            ),
            contenido(zip),
        )
        assertEquals(listOf("Fénix-2026-12-22.zip"), usb.list()!!.toList())
    }

    @Test fun sinDatosNiAjustesCopiaSoloElVault() {
        val f = fuentes()
        f.datos.delete()
        f.ajustes.delete()

        val zip = hacerCopia(f, tmp.newFolder("usb"), hoy)

        assertEquals(setOf("vault/Notas/a.md", "vault/Sobre mí.md", "vault/.obsidian/app.json"), contenido(zip).keys)
    }

    @Test fun enlaceSimbolicoNoEntra() {
        val f = fuentes()
        val fuera = tmp.newFolder("fuera-del-vault")
        val secreto = archivo(fuera, "secreto.txt", "clave")
        Files.createSymbolicLink(File(f.vault, "fuera").toPath(), fuera.toPath())
        Files.createSymbolicLink(File(f.vault, "secreto-suelto.md").toPath(), secreto.toPath())

        val zip = hacerCopia(f, tmp.newFolder("usb"), hoy)

        val dentro = contenido(zip)
        assertTrue(dentro.keys.none { "secreto" in it || "fuera" in it })
        assertTrue(dentro.values.none { it == "clave" })
    }

    // La carpeta elegida puede ser ella misma un enlace (p. ej. a otro disco): si no se resolviera,
    // la copia saldría sin una sola nota.
    @Test fun vaultQueEsUnEnlaceSeCopiaEntero() {
        val f = fuentes()
        val enlace = File(tmp.root, "enlace-al-vault")
        Files.createSymbolicLink(enlace.toPath(), f.vault.toPath())

        val zip = hacerCopia(f.copy(vault = enlace), tmp.newFolder("usb"), hoy)

        assertEquals("nota a", contenido(zip)["vault/Notas/a.md"])
    }

    // Sin permisos (las pruebas corren como root): el fallo se provoca con /proc/self/mem, un archivo
    // normal que da error al leerlo, así el zip revienta con el vault ya escrito.
    @Test fun falloDejaLaCopiaBuenaIntacta() {
        // Es cosa de Linux: donde no exista, esta forma de provocar el fallo no sirve.
        Assume.assumeTrue(File("/proc/self/mem").exists())
        val f = fuentes()
        val usb = tmp.newFolder("usb")
        val buena = hacerCopia(f, usb, hoy)
        val antes = buena.readBytes()

        assertThrows(Exception::class.java) { hacerCopia(f.copy(datos = File("/proc/self/mem")), usb, hoy) }

        assertArrayEquals(antes, buena.readBytes())
        assertEquals(listOf("Fénix-2026-12-22.zip"), usb.list()!!.toList())
    }

    @Test fun datosYAjustesQueSonEnlacesNoEntran() {
        val f = fuentes()
        val secreto = archivo(tmp.root, "fuera/clave.txt", "clave")
        f.datos.delete()
        f.ajustes.delete()
        Files.createSymbolicLink(f.datos.toPath(), secreto.toPath())
        Files.createSymbolicLink(f.ajustes.toPath(), secreto.toPath())

        val dentro = contenido(hacerCopia(f, tmp.newFolder("usb"), hoy))

        assertFalse("datos.json" in dentro)
        assertFalse("ajustes.json" in dentro)
        assertTrue(dentro.values.none { it == "clave" })
    }

    @Test fun sinVaultNoHaceUnaCopiaVaciaQueTapeLaBuena() {
        val f = fuentes()
        val usb = tmp.newFolder("usb")
        val antes = hacerCopia(f, usb, hoy).readBytes()
        f.vault.deleteRecursively()

        assertThrows(Exception::class.java) { hacerCopia(f, usb, hoy) }

        assertArrayEquals(antes, File(usb, "Fénix-2026-12-22.zip").readBytes())
        assertEquals(listOf("Fénix-2026-12-22.zip"), usb.list()!!.toList())
    }

    @Test fun noCreaLaCarpeta() {
        val f = fuentes()

        assertThrows(Exception::class.java) { hacerCopia(f, File(tmp.root, "no/existe"), hoy) }

        assertFalse(File(tmp.root, "no").exists())
    }

    @Test fun copiasEnSoloListaLasBuenasDeNuevaAVieja() {
        val usb = tmp.newFolder("usb")
        listOf(
            "Fénix-2026-12-20.zip", "Fénix-2026-12-22.zip", "Fénix-2025-01-01.zip",
            "Fénix-2026-12-21.zip.tmp", "Fénix-2026-13-40.zip", "otro.txt", "foto.zip",
        ).forEach { archivo(usb, it, "x") }
        File(usb, "Fénix-2026-12-19.zip").mkdir()

        val copias = copiasEn(usb)

        assertEquals(
            listOf(hoy, LocalDate.of(2026, 12, 20), LocalDate.of(2025, 1, 1)),
            copias.map { it.fecha },
        )
        assertEquals(File(usb, "Fénix-2026-12-22.zip"), copias.first().archivo)
        assertEquals(emptyList<Copia>(), copiasEn(File(tmp.root, "no-existe")))
    }

    @Test fun podarGuarda7Mas4Semanales() {
        val usb = tmp.newFolder("usb")
        (0L until 40L).forEach { archivo(usb, nombreCopia(hoy.minusDays(it)), "x") }
        archivo(usb, "x.zip.tmp", "a medias")
        archivo(usb, "otro.txt", "mío")

        podar(usb, hoy)

        // Diarias: del 16 al 22 de diciembre (2026-12-22 es martes). De las demás, la más nueva
        // de cada semana ISO: el 15 (resto de la semana del 14) y los domingos 13, 6 y 29 de noviembre.
        val diarias = (0L until 7L).map { nombreCopia(hoy.minusDays(it)) }
        val semanales = listOf(
            LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 13),
            LocalDate.of(2026, 12, 6), LocalDate.of(2026, 11, 29),
        ).map(::nombreCopia)
        assertEquals((diarias + semanales + "otro.txt").sorted(), usb.list()!!.sorted())
    }

    private fun zipCon(carpeta: File, nombre: String, texto: String): File = File(carpeta, nombre).also {
        ZipOutputStream(it.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("vault/a.md"))
            z.write(texto.toByteArray())
            z.closeEntry()
        }
    }

    @Test fun sincronizarCopiaSoloLasQueFaltan() {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        val nombres = (0L until 3L).map { nombreCopia(hoy.minusDays(it)) }
        nombres.forEach { zipCon(a, it, "de a: $it") }
        archivo(b, nombres[1], "ya estaba")

        assertEquals(2, sincronizar(a, b))

        assertEquals(nombres.sorted(), b.list()!!.sorted())
        assertEquals("de a: ${nombres[0]}", contenido(File(b, nombres[0]))["vault/a.md"])
        assertEquals("ya estaba", File(b, nombres[1]).readText())
        assertEquals(0, sincronizar(a, b))
    }

    @Test fun sincronizarSaltaLaCopiaRotaYSigue() {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        archivo(a, nombreCopia(hoy), "esto no es un zip")
        zipCon(a, nombreCopia(hoy.minusDays(1)), "buena")

        assertEquals(1, sincronizar(a, b))

        assertEquals(listOf(nombreCopia(hoy.minusDays(1))), b.list()!!.toList())
    }

    // Si pasara las que la poda va a quitar, cada día volvería a copiarlas en la USB para borrarlas.
    @Test fun sincronizarNoPasaLoQueLaPodaQuitaria() {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        (0L until 40L).forEach { zipCon(a, nombreCopia(hoy.minusDays(it)), "x") }

        assertEquals(11, sincronizar(a, b))
        podar(b, hoy)

        assertEquals(11, b.list()!!.size)
        assertEquals(0, sincronizar(a, b))
    }

    @Test fun sincronizarNoPasaUnaViejaQueElDestinoYaDescartaria() {
        val a = tmp.newFolder("a")
        val b = tmp.newFolder("b")
        (0L until 7L).forEach { zipCon(b, nombreCopia(hoy.minusDays(it)), "x") }
        (1L..4L).forEach { zipCon(b, nombreCopia(hoy.minusWeeks(it + 1)), "x") }
        zipCon(a, nombreCopia(hoy.minusWeeks(30)), "vieja")

        assertEquals(0, sincronizar(a, b))
    }

    @Test fun lasCopiasDeAntesDeRecuperarNiSeListanNiSePodan() {
        val usb = tmp.newFolder("usb")
        val antes = "Fénix-antes-de-recuperar-2020-01-01-101010.zip"
        archivo(usb, antes, "x")
        (0L until 40L).forEach { archivo(usb, nombreCopia(hoy.minusDays(it)), "x") }

        assertTrue(copiasEn(usb).none { it.archivo.name == antes })
        podar(usb, hoy)

        assertTrue(File(usb, antes).exists())
        assertEquals(12, usb.list()!!.size)
    }

    @Test fun sincronizarNoCreaElDestino() {
        val a = tmp.newFolder("a")
        archivo(a, nombreCopia(hoy), "x")

        assertThrows(Exception::class.java) { sincronizar(a, File(tmp.root, "no/existe")) }

        assertFalse(File(tmp.root, "no").exists())
    }

    @Test fun carpetaUsableSoloSiEsCarpetaQueExiste() {
        assertFalse(carpetaUsable(null))
        assertFalse(carpetaUsable(File(tmp.root, "no/existe")))
        assertFalse(File(tmp.root, "no").exists())
        assertFalse(carpetaUsable(tmp.newFile("archivo")))
        assertTrue(carpetaUsable(tmp.newFolder("usb")))
    }
}
