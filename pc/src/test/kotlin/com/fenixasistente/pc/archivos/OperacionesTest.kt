package com.fenixasistente.pc.archivos

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OperacionesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private val papelera by lazy { PapeleraFalsa(tmp.newFolder("Trash")) }
    private val registro by lazy { File(tmp.root, "datos/operaciones.json") }
    private fun ejecutor() = Ejecutor(registro, papelera, papelera.carpeta)
    private fun listo(p: Planeado) = (p as Planeado.Listo).pasos

    @Test fun destinoLibreNumera() {
        val d = casa.documentos
        assertEquals(File(d, "nuevo.txt"), destinoLibre(File(d, "nuevo.txt")))
        casa.archivo("Documentos/foto.jpg"); casa.archivo("Documentos/foto (2).jpg")
        assertEquals(File(d, "foto (3).jpg"), destinoLibre(File(d, "foto.jpg")))
        casa.archivo("Documentos/copia.tar.gz")
        assertEquals(File(d, "copia (2).tar.gz"), destinoLibre(File(d, "copia.tar.gz")))
        assertEquals(File(d, "nuevo (2).txt"), destinoLibre(File(d, "nuevo.txt"), setOf(File(d, "nuevo.txt"))))
    }

    @Test fun planMoverRechazaCarpetaDentroDeSiMisma() {
        val viaje = casa.dir("Imágenes/Viaje")
        casa.dir("Imágenes/Viaje/Día 1")
        assertTrue(planMover(viaje, File(viaje, "Día 1"), zonas = casa.zonas) is Planeado.Rechazado)
        assertTrue(planMover(viaje, viaje, zonas = casa.zonas) is Planeado.Rechazado)
    }

    @Test fun planMoverRechazaProtegidaYOculta() {
        casa.dir("Proyectos/repo/.git")
        assertTrue(planMover(File(casa.home, "Proyectos"), casa.documentos, zonas = casa.zonas) is Planeado.Rechazado)
        val oculto = casa.archivo(".config/x.conf")
        assertTrue(planMover(oculto, casa.documentos, zonas = casa.zonas) is Planeado.Rechazado)
        val a = casa.archivo("Documentos/a.txt")
        assertTrue(planMover(a, File(casa.home, ".local"), zonas = casa.zonas) is Planeado.Rechazado)
        assertTrue(planMover(a, File("/tmp"), zonas = casa.zonas) is Planeado.Rechazado)
    }

    @Test fun planMoverCreaDestinoQueFalta() {
        val a = casa.archivo("Descargas/factura.pdf")
        val pasos = listo(planMover(a, File(casa.documentos, "Facturas"), zonas = casa.zonas))
        assertEquals(Paso.CrearCarpeta(File(casa.documentos, "Facturas").path), pasos[0])
        assertEquals(File(casa.documentos, "Facturas/factura.pdf").path, (pasos[1] as Paso.Mover).destino)
    }

    @Test fun moverConNombreRaro() = runBlocking {
        val a = casa.archivo("Descargas/Año Nuevo 🎉 (copia).jpg", "foto")
        val inf = ejecutor().ejecutar(listo(planMover(a, casa.imagenes, zonas = casa.zonas)), "mover")
        assertEquals(1, inf.hechos)
        assertTrue(File(casa.imagenes, "Año Nuevo 🎉 (copia).jpg").exists())
        ejecutor().deshacer(casa.zonas)
        assertEquals("foto", a.readText())
    }

    @Test fun renombrarEnSuSitio() = runBlocking {
        val a = casa.archivo("Imágenes/foto1.jpg")
        ejecutor().ejecutar(listo(planMover(a, casa.imagenes, "playa.jpg", casa.zonas)), "renombrar")
        assertTrue(File(casa.imagenes, "playa.jpg").exists())
        assertFalse(a.exists())
    }

    @Test fun ejecutarSaltaSiElOrigenCambio() = runBlocking {
        val a = casa.archivo("Descargas/a.txt", "uno")
        val pasos = listo(planMover(a, casa.documentos, zonas = casa.zonas))
        casa.archivo("Descargas/a.txt", "uno cambiado", dias = 0)
        val inf = ejecutor().ejecutar(pasos, "mover")
        assertEquals(0, inf.hechos)
        assertEquals(listOf("a.txt"), inf.saltados)
        assertTrue(a.exists())
    }

    @Test fun ejecutarSaltaGrupoSiLaCopiaQueQuedaCambio() = runBlocking {
        val queda = casa.archivo("Documentos/foto.jpg", "IMG")
        val sobra = casa.archivo("Descargas/foto.jpg", "IMG")
        val paso = Paso.Papelera(sobra.path, firma(sobra), queda.path, firma(queda))
        queda.delete()
        val inf = ejecutor().ejecutar(listOf(paso), "limpieza")
        assertEquals(0, inf.hechos)
        assertTrue(sobra.exists())
    }

    @Test fun ejecutarNoSobrescribe() = runBlocking {
        val a = casa.archivo("Descargas/nota.txt", "nueva")
        val pasos = listo(planMover(a, casa.documentos, zonas = casa.zonas))
        casa.archivo("Documentos/nota.txt", "vieja") // apareció después del plan
        val inf = ejecutor().ejecutar(pasos, "mover")
        assertEquals("vieja", File(casa.documentos, "nota.txt").readText())
        assertEquals("nueva", File(casa.documentos, "nota (2).txt").readText())
        assertEquals(1, inf.renombrados.size)
    }

    @Test fun deshacerMoverYCrear() = runBlocking {
        val a = casa.archivo("Descargas/factura.pdf", "pdf")
        ejecutor().ejecutar(listo(planMover(a, File(casa.documentos, "Facturas"), zonas = casa.zonas)), "mover")
        val msg = ejecutor().deshacer(casa.zonas)
        assertEquals("pdf", a.readText())
        assertFalse(File(casa.documentos, "Facturas").exists())
        assertTrue(msg, msg.startsWith("Deshice"))
    }

    @Test fun deshacerArchivoCreado() = runBlocking {
        val f = File(casa.documentos, "lista.txt")
        ejecutor().ejecutar(listOf(Paso.CrearArchivo(f.path, "leche")), "crear")
        assertEquals("leche", f.readText())
        ejecutor().deshacer(casa.zonas)
        assertFalse(f.exists())
    }

    @Test fun deshacerSacaDeLaPapelera() = runBlocking {
        val a = casa.archivo("Descargas/peli.part", "a medias")
        ejecutor().ejecutar(listOf(Paso.Papelera(a.path, firma(a))), "limpieza")
        assertFalse(a.exists())
        val msg = ejecutor().deshacer(casa.zonas)
        assertEquals("a medias", a.readText())
        assertEquals("Deshice: volvió 1 archivo a su sitio.", msg)
    }

    @Test fun deshacerNoPisaSiElSitioEstaOcupado() = runBlocking {
        val a = casa.archivo("Descargas/a.txt", "mío")
        ejecutor().ejecutar(listo(planMover(a, casa.documentos, zonas = casa.zonas)), "mover")
        casa.archivo("Descargas/a.txt", "otro")
        val msg = ejecutor().deshacer(casa.zonas)
        assertEquals("otro", a.readText())
        assertTrue(File(casa.documentos, "a.txt").exists())
        assertTrue(msg, msg.contains("No pude devolver: a.txt"))
    }

    @Test fun deshacerSobreviveAReiniciar() = runBlocking {
        val a = casa.archivo("Descargas/a.txt", "x1")
        Ejecutor(registro, papelera, papelera.carpeta).ejecutar(listo(planMover(a, casa.documentos, zonas = casa.zonas)), "mover")
        Ejecutor(registro, papelera, papelera.carpeta).deshacer(casa.zonas)
        assertTrue(a.exists())
    }

    @Test fun deshacerSinRegistro() = runBlocking {
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
        val a = casa.archivo("Descargas/a.txt", "x1")
        ejecutor().ejecutar(listo(planMover(a, casa.documentos, zonas = casa.zonas)), "mover")
        ejecutor().deshacer(casa.zonas)
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
    }

    @Test fun papeleraNoBotaCarpetaQueYaNoEstaVacia() = runBlocking {
        val d = casa.dir("Documentos/vacia")
        val paso = Paso.Papelera(d.path, firma(d))
        casa.archivo("Documentos/vacia/importante.txt", "no me botes")
        val inf = ejecutor().ejecutar(listOf(paso), "limpieza")
        assertEquals(0, inf.hechos)
        assertTrue(File(d, "importante.txt").exists())
    }

    @Test fun deshacerNoTraeUnaCopiaBotadaDespues() = runBlocking {
        val x = casa.archivo("Descargas/x.pdf", "original")
        ejecutor().ejecutar(listOf(Paso.Papelera(x.path, firma(x))), "limpieza")
        casa.archivo("Descargas/x.pdf", "nuevo")
        papelera.fecha = { java.time.LocalDateTime.now().plusHours(1) }
        papelera.mandar(x) // Juan bota a mano otro x.pdf más tarde
        ejecutor().deshacer(casa.zonas)
        assertEquals("original", x.readText())
    }

    @Test fun deshacerUnaLimpiezaGrandeEsRapido() = runBlocking {
        val viejos = (1..2000).map { casa.archivo("Documentos/viejo$it.txt", "v$it") }
        papelera.fecha = { java.time.LocalDateTime.now().minusDays(3) }
        viejos.forEach { papelera.mandar(it) }
        papelera.fecha = { java.time.LocalDateTime.now() }
        val nuevos = (1..300).map { casa.archivo("Descargas/n$it.tmp", "n$it") }
        ejecutor().ejecutar(nuevos.map { Paso.Papelera(it.path, firma(it)) }, "limpieza")
        val t0 = System.nanoTime()
        val msg = ejecutor().deshacer(casa.zonas)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals("Deshice: volvieron 300 archivos a su sitio.", msg)
        assertTrue("tardó $ms ms", ms < 3000)
    }
    private suspend fun moverA(rel: String, destino: File) =
        ejecutor().ejecutar(listo(planMover(casa.archivo(rel, rel), destino, zonas = casa.zonas)), "mover")

    @Test fun tresMovimientosSeDeshacenDeUnoEnUnoAlReves() = runBlocking {
        val nombres = listOf("a.txt", "b.txt", "c.txt")
        nombres.forEach { moverA("Descargas/$it", casa.documentos) }
        for (n in nombres.reversed()) {
            ejecutor().deshacer(casa.zonas)
            assertTrue(n, File(casa.descargas, n).exists())
            assertFalse(n, File(casa.documentos, n).exists())
        }
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
    }

    @Test fun soloGuardaLasUltimasDiez() = runBlocking {
        (1..12).forEach { moverA("Descargas/n$it.txt", casa.documentos) }
        repeat(10) { ejecutor().deshacer(casa.zonas) }
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
        assertTrue(File(casa.documentos, "n1.txt").exists())
        assertTrue(File(casa.documentos, "n2.txt").exists())
        assertTrue(File(casa.descargas, "n3.txt").exists())
    }

    private fun entrada(vararg pasos: Pair<String, String>) = pasos.joinToString(",", """{"descripcion":"mover","inicio":0,"fin":1,"pasos":[""", "]}") {
        """{"tipo":"mover","origen":"${it.first}","destino":"${it.second}","bytes":1,"modificado":1}"""
    }

    @Test fun unaEntradaFueraDeLasZonasSeRechazaEntera() = runBlocking {
        moverA("Descargas/bueno.txt", casa.documentos)
        val fuera = tmp.newFolder("fuera")
        val dentro = casa.archivo("Documentos/x.txt")
        val otro = casa.archivo("Documentos/y.txt")
        for (malo in listOf(File(fuera, "x.txt").path to dentro.path, File(casa.home, ".bashrc").path to dentro.path,
                            File(casa.descargas, "x.txt").path to File(fuera, "z").apply { writeText("z") }.path)) {
            val antes = registro.readText().trim().dropLast(1)
            registro.writeText("$antes,${entrada(malo, File(casa.descargas, "y.txt").path to otro.path)}]")
            val msg = ejecutor().deshacer(casa.zonas)
            assertTrue(msg, msg.startsWith("No deshice"))
            assertTrue(dentro.exists() && otro.exists())
            assertFalse(File(casa.descargas, "y.txt").exists())
        }
        // La rechazada sale de la lista: la siguiente orden deshace la anterior.
        ejecutor().deshacer(casa.zonas)
        assertTrue(File(casa.descargas, "bueno.txt").exists())
    }

    @Test fun migraLaUltimaOperacionDeAntes() = runBlocking {
        val movido = casa.archivo("Documentos/viejo.txt")
        val viejo = File(tmp.root, "datos/ultima-operacion.json")
        viejo.parentFile.mkdirs()
        viejo.writeText(entrada(File(casa.descargas, "viejo.txt").path to movido.path))
        moverA("Descargas/nuevo.txt", casa.documentos)
        assertFalse(viejo.exists())
        ejecutor().deshacer(casa.zonas)
        ejecutor().deshacer(casa.zonas)
        assertTrue(File(casa.descargas, "viejo.txt").exists())
        assertTrue(File(casa.descargas, "nuevo.txt").exists())
    }

    @Test fun unRegistroRotoSeAparta() = runBlocking {
        registro.parentFile.mkdirs(); registro.writeText("{no es json")
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
        assertTrue(File(registro.path + ".roto").exists())
    }
    @Test fun unRegistroAnteriorRotoSeApartaSinBorrarlo() = runBlocking {
        val viejo = File(tmp.root, "datos/ultima-operacion.json")
        viejo.parentFile.mkdirs(); viejo.writeText("{a medias")
        assertEquals("No hay nada que deshacer.", ejecutor().deshacer(casa.zonas))
        assertFalse(viejo.exists())
        assertEquals("{a medias", File(viejo.path + ".roto").readText())
    }
}
