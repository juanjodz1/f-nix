package com.fenixasistente.pc.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class EscanerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private fun basura(f: File) = motivoBasura(f, casa.zonas, casa.ahora)
    private fun escanear(maxArchivos: Int = 200_000) =
        Escaner(casa.zonas, ahora = { casa.ahora }, maxArchivos = maxArchivos).escanear()

    @Test fun aMediasEsBasura() {
        assertEquals(Motivo.A_MEDIAS, basura(casa.archivo("Descargas/peli.mkv.part")))
        assertEquals(Motivo.A_MEDIAS, basura(casa.archivo("Descargas/juego.zip.crdownload")))
        assertNull(basura(casa.archivo("Descargas/peli.mkv")))
    }

    @Test fun vacioEsBasura() {
        assertEquals(Motivo.VACIO, basura(casa.archivo("Documentos/nada.txt", "")))
        assertNull(basura(casa.archivo("Documentos/algo.txt", "hola")))
    }

    @Test fun carpetaVaciaEsBasuraPeroConOcultoNo() {
        assertEquals(Motivo.CARPETA_VACIA, basura(casa.dir("Documentos/vacia")))
        casa.archivo("Documentos/con-oculto/.keep")
        assertNull(basura(File(casa.documentos, "con-oculto")))
    }

    @Test fun temporalYTildeFinal() {
        assertEquals(Motivo.TEMPORAL, basura(casa.archivo("Documentos/a.tmp")))
        assertEquals(Motivo.TEMPORAL, basura(casa.archivo("Documentos/informe.odt~")))
        assertNull(basura(casa.archivo("Documentos/temporada.txt")))
    }

    @Test fun zipConCarpetaHermanaEsBasura() {
        casa.dir("Descargas/juego")
        assertEquals(Motivo.YA_DESCOMPRIMIDO, basura(casa.archivo("Descargas/juego.zip")))
        casa.dir("Descargas/fotos")
        assertEquals(Motivo.YA_DESCOMPRIMIDO, basura(casa.archivo("Descargas/fotos.tar.gz")))
    }

    @Test fun zipSinCarpetaNo() = assertNull(basura(casa.archivo("Descargas/otro.zip")))

    @Test fun instaladorViejoSoloEnDescargas() {
        assertEquals(Motivo.INSTALADOR_VIEJO, basura(casa.archivo("Descargas/setup.exe", dias = 31)))
        assertEquals(Motivo.INSTALADOR_VIEJO, basura(casa.archivo("Descargas/App.AppImage", dias = 31)))
        assertNull(basura(casa.archivo("Documentos/setup.exe", dias = 31)))
        assertNull(basura(casa.archivo("Descargas/nuevo.deb", dias = 5)))
    }

    @Test fun capturaVieja() {
        assertEquals(Motivo.CAPTURA_VIEJA, basura(casa.archivo("Imágenes/Capturas de pantalla/c1.png", dias = 31)))
        assertEquals(Motivo.CAPTURA_VIEJA, basura(casa.archivo("Imágenes/Screenshots/c2.png", dias = 31)))
        assertNull(basura(casa.archivo("Imágenes/Capturas de pantalla/c3.png", dias = 5)))
        assertNull(basura(casa.archivo("Imágenes/viaje.png", dias = 31)))
    }

    @Test fun repetidosPorContenidoNoPorNombre() {
        casa.archivo("Documentos/a.txt", "igual")
        casa.archivo("Documentos/sub/b.txt", "igual")
        casa.archivo("Escritorio/a.txt", "distinto")
        val e = escanear()
        assertEquals(1, e.hallazgos.size)
        assertEquals(Motivo.REPETIDO, e.hallazgos[0].motivo)
        assertEquals(5L, e.bytes)
    }

    @Test fun seQuedaLaDeDocumentos() {
        val descargas = casa.archivo("Descargas/foto.jpg", "IMAGEN", dias = 1)
        val documentos = casa.archivo("Documentos/foto (1).jpg", "IMAGEN", dias = 0)
        val vacia = casa.archivo("Escritorio/vacia.jpg", "")
        val e = escanear()
        assertEquals(2, e.hallazgos.size)
        val rep = e.hallazgos.single { it.motivo == Motivo.REPETIDO }
        assertEquals(descargas.canonicalFile, rep.archivo.canonicalFile)
        assertEquals(documentos.canonicalFile, rep.quedaCon!!.canonicalFile)
        assertEquals(vacia.canonicalFile, e.hallazgos.single { it.motivo == Motivo.VACIO }.archivo.canonicalFile)
    }

    @Test fun sinPreferenciaGanaSinMarcaDeCopia() {
        val original = casa.archivo("Documentos/carta.txt", "texto", dias = 0)
        casa.archivo("Documentos/carta (1).txt", "texto", dias = 5)
        casa.archivo("Documentos/carta - copia.txt", "texto", dias = 9)
        val e = escanear()
        assertEquals(2, e.hallazgos.size)
        assertTrue(e.hallazgos.all { it.quedaCon!!.canonicalFile == original.canonicalFile })
    }

    @Test fun marcasDeCopia() {
        assertTrue(tieneMarcaDeCopia("foto (1).jpg"))
        assertTrue(tieneMarcaDeCopia("carta - copia.txt"))
        assertTrue(tieneMarcaDeCopia("informe copy.pdf"))
        assertTrue(!tieneMarcaDeCopia("copiadora.pdf"))
    }

    @Test fun saltaSinPermisoYEnlaceRoto() {
        casa.archivo("Documentos/bien.txt", "uno")
        val cerrada = casa.dir("Documentos/cerrada")
        casa.archivo("Documentos/cerrada/x.txt", "dos")
        Files.createSymbolicLink(File(casa.documentos, "roto").toPath(), File(casa.home, "no-existe").toPath())
        cerrada.setReadable(false); cerrada.setExecutable(false)
        try {
            escanear() // no debe lanzar
            assumeTrue("como root se puede leer igual", !cerrada.canRead())
        } finally {
            cerrada.setReadable(true); cerrada.setExecutable(true)
        }
    }

    @Test fun noEntraEnRepoNiOcultas() {
        casa.dir("Documentos/repo/.git")
        casa.archivo("Documentos/repo/a.tmp")
        casa.archivo("Documentos/.oculta/b.tmp")
        assertEquals(emptyList<Hallazgo>(), escanear().hallazgos)
    }

    @Test fun enlaceNoCuentaComoRepetido() {
        val real = casa.archivo("Documentos/real.txt", "contenido")
        Files.createSymbolicLink(File(casa.escritorio, "enlace.txt").toPath(), real.toPath())
        assertEquals(emptyList<Hallazgo>(), escanear().hallazgos)
    }

    @Test fun topeDeArchivosMarcaIncompleto() {
        (1..5).forEach { casa.archivo("Documentos/n$it.txt", "contenido $it") }
        assertTrue(escanear(maxArchivos = 3).incompleto)
        assertTrue(!escanear().incompleto)
    }
}
