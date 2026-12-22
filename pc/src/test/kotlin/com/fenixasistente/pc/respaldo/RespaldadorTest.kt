package com.fenixasistente.pc.respaldo

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.archivos.PapeleraFalsa
import com.fenixasistente.pc.archivos.PapeleraSistema
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.zip.ZipFile

private const val SIN_USB = "La USB de respaldo no está conectada; guardé la copia de tus recuerdos en la PC."
private const val EN_USB = "Listo, copié tus recuerdos en la USB."
private const val DENTRO = "La carpeta de respaldo está dentro de tus notas; elige otra en Ajustes."
private const val FALLO = "No pude hacer la copia de tus recuerdos."

class RespaldadorTest {
    @get:Rule val tmp = TemporaryFolder()

    private var dia = LocalDate.of(2026, 12, 18)
    private var usb: File? = null
    private val idioma = IdiomaActual(Idioma.entries.toSet())
    private lateinit var fuentes: Fuentes
    private lateinit var planB: File
    private lateinit var nota: File

    @Before fun preparar() {
        fuentes = Fuentes(
            File(tmp.root, "casa/vault"),
            File(tmp.root, "conf/datos.json"),
            File(tmp.root, "conf/ajustes.json"),
        )
        planB = File(tmp.root, "datos/respaldos")
        nota = File(fuentes.vault, "a.md").also { it.parentFile.mkdirs(); it.writeText("día 18") }
    }

    private fun respaldador(papelera: PapeleraSistema = PapeleraFalsa(File(tmp.root, "papelera"))) =
        Respaldador({ fuentes }, { usb }, planB, idioma, papelera) { dia }

    private fun siToca(r: Respaldador) = runBlocking { r.siToca() }
    private fun copiarAhora(r: Respaldador) = runBlocking { r.copiarAhora() }
    private fun recuperar(r: Respaldador, c: Copia) = runBlocking { r.recuperar(c) }

    private fun nombres(carpeta: File) = carpeta.list().orEmpty().sorted()
    private fun zip(fecha: Int) = nombreCopia(LocalDate.of(2026, 12, fecha))
    private fun notaEn(zip: File) = ZipFile(zip).use { it.getInputStream(it.getEntry("vault/a.md")).readBytes().decodeToString() }

    /** Copias del 18 y del 20 en la USB; la nota queda con «hoy» y es el día 22. */
    private fun dosCopias(r: Respaldador) {
        siToca(r)
        dia = LocalDate.of(2026, 12, 20)
        nota.writeText("día 20")
        siToca(r)
        dia = LocalDate.of(2026, 12, 22)
        nota.writeText("hoy")
    }

    @Test fun copiaUnaVezPorDia() {
        usb = tmp.newFolder("usb")
        val r = respaldador()

        assertNull(siToca(r))
        nota.writeText("cambiada")
        assertNull(siToca(r))

        assertEquals(listOf(zip(18)), nombres(usb!!))
        assertEquals("día 18", notaEn(File(usb, zip(18))))
    }

    @Test fun variosDiasCerradoHaceUnaSola() {
        usb = tmp.newFolder("usb")
        dia = LocalDate.of(2026, 12, 10)
        val r = respaldador()
        siToca(r)
        dia = LocalDate.of(2026, 12, 15)

        siToca(r)

        assertEquals(listOf(zip(10), zip(15)), nombres(usb!!))
    }

    @Test fun usbNoMontadaNoSeCreaYVaAlPlanB() {
        usb = File(tmp.root, "media/USB/Fénix")
        val r = respaldador()

        assertEquals(SIN_USB, siToca(r))
        assertNull(siToca(r))

        assertFalse(File(tmp.root, "media").exists())
        assertEquals(listOf(zip(18)), nombres(planB))
    }

    @Test fun sinUsbElegidaAvisaUnaVezPorDia() {
        val r = respaldador()

        assertEquals(SIN_USB, siToca(r))
        dia = dia.plusDays(1)
        assertEquals(SIN_USB, siToca(r))
    }

    @Test fun usbVuelveYSeSincroniza() {
        usb = File(tmp.root, "media/usb")
        val r = respaldador()
        siToca(r)
        usb!!.mkdirs()
        dia = dia.plusDays(1)

        assertNull(siToca(r))

        assertEquals(listOf(zip(18), zip(19)), nombres(usb!!))
    }

    @Test fun usbQueVuelveElMismoDiaRecibeLaCopiaDelPlanB() {
        usb = File(tmp.root, "media/usb")
        val r = respaldador()
        siToca(r)
        usb!!.mkdirs()

        assertNull(siToca(r))

        assertEquals(listOf(zip(18)), nombres(usb!!))
    }

    // Las pruebas corren como root (los permisos no frenan nada): la escritura en la USB falla porque
    // donde iría el zip hay un directorio y el renombrado final revienta.
    @Test fun usbQueFallaUsaElPlanB() {
        usb = tmp.newFolder("usb")
        File(usb, zip(18)).mkdir()

        assertEquals(SIN_USB, siToca(respaldador()))

        assertEquals(listOf(zip(18)), nombres(planB))
        assertEquals(listOf(zip(18)), nombres(usb!!))
        assertTrue(File(usb, zip(18)).isDirectory)
    }

    @Test fun copiarAhoraReemplazaLaDeHoy() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        siToca(r)
        nota.writeText("cambiada")

        assertEquals(EN_USB, copiarAhora(r))

        assertEquals("cambiada", notaEn(File(usb, zip(18))))
    }

    @Test fun copiarAhoraSinUsbLoDiceSiempre() {
        val r = respaldador()
        siToca(r)

        assertEquals(SIN_USB, copiarAhora(r))
        assertEquals(SIN_USB, copiarAhora(r))
    }

    @Test fun siFallaTodoLoDiceSinElMensajeDeLaExcepcionYUnaVezPorDia() {
        fuentes.vault.deleteRecursively()
        val r = respaldador()

        assertEquals(FALLO, siToca(r))
        assertNull(siToca(r))
        assertEquals(FALLO, copiarAhora(r))
    }

    @Test fun errorAlRecorrerElVaultNoSeEscapa() {
        // Files.walk envuelve sus errores en UncheckedIOException; cualquier RuntimeException igual.
        val r = Respaldador({ throw java.io.UncheckedIOException(java.io.IOException("roto")) }, { null }, planB, idioma,
            PapeleraFalsa(File(tmp.root, "papelera"))) { dia }

        assertEquals(FALLO, siToca(r))
        assertEquals(FALLO, copiarAhora(r))
    }

    @Test fun usbDentroDelVaultNoSeUsa() {
        usb = File(fuentes.vault, "respaldo").apply { mkdirs() }
        val r = respaldador()

        assertEquals(DENTRO, siToca(r))
        assertNull(siToca(r))

        assertEquals(emptyList<String>(), nombres(usb!!))
        assertEquals(listOf(zip(18)), nombres(planB))
        assertEquals(DENTRO, copiarAhora(r))
    }

    @Test fun usbQueEsUnEnlaceAlVaultNoSeUsa() {
        usb = File(tmp.root, "enlace").also { Files.createSymbolicLink(it.toPath(), fuentes.vault.toPath()) }

        assertEquals(DENTRO, siToca(respaldador()))

        assertEquals(listOf("a.md"), nombres(fuentes.vault))
    }

    @Test fun planBDentroDelVaultNoSeUsa() {
        planB = File(fuentes.vault, "respaldos")

        assertEquals(DENTRO, siToca(respaldador()))

        assertFalse(planB.exists())
    }

    @Test fun laFraseSaleEnElIdiomaActual() {
        idioma.valor = Idioma.EN

        assertEquals("The backup USB drive isn't connected; I saved the copy of your memories on the PC.", siToca(respaldador()))
    }

    @Test fun copiasUnaPorFechaYGanaLaUsb() {
        usb = tmp.newFolder("usb")
        planB.mkdirs()
        listOf(zip(18), zip(20)).forEach { File(usb, it).writeText("usb") }
        listOf(zip(19), zip(20)).forEach { File(planB, it).writeText("pc") }

        assertEquals(
            listOf(File(usb, zip(20)), File(planB, zip(19)), File(usb, zip(18))),
            respaldador().copias().map { it.archivo },
        )
    }

    @Test fun copiaParaEligeLaMasNuevaAnterior() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        dosCopias(r)

        fun para(n: Int) = r.copiaPara(LocalDate.of(2026, 12, n))?.fecha?.dayOfMonth

        assertEquals(18, para(19))
        assertEquals(20, para(25))
        assertNull(para(10))
    }

    @Test fun recuperarGuardaAntesElEstadoActual() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        dosCopias(r)

        recuperar(r, r.copiaPara(LocalDate.of(2026, 12, 18))!!)

        assertEquals("día 18", nota.readText())
        assertEquals("hoy", notaEn(File(usb, zip(22))))
    }

    // La copia previa se guarda como la de hoy: sin apartar antes la elegida, se restauraría lo de ahora.
    @Test fun recuperarLaDeHoyRestauraLaElegidaYNoLaPrevia() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        siToca(r)
        nota.writeText("estropeada")

        recuperar(r, r.copiaPara(dia)!!)

        assertEquals("día 18", nota.readText())
        assertEquals("estropeada", notaEn(File(usb, zip(18))))
    }

    @Test fun recuperarConElVaultBorradoNoPisaLaCopiaDeHoy() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        siToca(r)
        fuentes.vault.deleteRecursively()

        recuperar(r, r.copiaPara(dia)!!)

        assertEquals("día 18", nota.readText())
        assertEquals("día 18", notaEn(File(usb, zip(18))))
    }

    @Test fun recuperarQueFallaDiceQueLaCopiaDeAntesEstaGuardada() {
        usb = tmp.newFolder("usb")
        val r = respaldador(papelera = { false })
        dosCopias(r)
        File(fuentes.vault, "sobra.md").writeText("x")

        assertThrows(RecuperacionFallida::class.java) { recuperar(r, r.copiaPara(LocalDate.of(2026, 12, 18))!!) }

        assertEquals("hoy", notaEn(File(usb, zip(22))))
        assertEquals("No pude recuperar tus recuerdos; tu copia de antes está guardada.", r.fraseFalloRecuperar())
    }

    @Test fun sinCopiaPreviaNoSeRestaura() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        dosCopias(r)
        val elegida = r.copiaPara(LocalDate.of(2026, 12, 18))!!
        // La USB ya no admite la copia y la carpeta del plan B no se puede crear.
        File(usb, zip(22)).mkdir()
        planB.parentFile.mkdirs()
        planB.writeText("un archivo donde iría la carpeta")

        val fallo = assertThrows(java.io.IOException::class.java) { recuperar(r, elegida) }

        assertFalse(fallo is RecuperacionFallida)

        assertEquals("hoy", nota.readText())
        assertEquals("No pude recuperar tus recuerdos; no cambié nada.", r.fraseSinCambios())
    }

    @Test fun borraLosRestosDeUnaRestauracionCortada() {
        usb = tmp.newFolder("usb")
        val r = respaldador()
        val fuera = File(tmp.newFolder("fuera"), "intacto.txt").also { it.writeText("x") }
        fun resto() = File(fuentes.vault.parentFile, ".fenix-restaurar-123").also {
            File(it, "vault").mkdirs()
            File(it, "vault/a.md").writeText("a medias")
            Files.createSymbolicLink(File(it, "enlace").toPath(), fuera.parentFile.toPath())
        }

        val uno = resto()
        siToca(r)
        assertFalse(uno.exists())

        val dos = resto()
        recuperar(r, r.copiaPara(dia)!!)
        assertFalse(dos.exists())
        assertEquals("x", fuera.readText())
        assertEquals(listOf("vault"), nombres(fuentes.vault.parentFile))
    }
}
