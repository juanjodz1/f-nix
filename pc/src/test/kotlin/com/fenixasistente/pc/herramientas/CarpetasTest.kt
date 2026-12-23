package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.pc.archivos.Casa
import com.fenixasistente.pc.archivos.Ejecutor
import com.fenixasistente.pc.archivos.PapeleraFalsa
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CarpetasTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private val papelera by lazy { PapeleraFalsa(tmp.newFolder("Trash")) }
    private val ejecutor by lazy { Ejecutor(File(tmp.root, "datos/op.json"), papelera, papelera.carpeta) }
    private val zonas: suspend () -> com.fenixasistente.pc.archivos.Zonas = { casa.zonas }
    private val eleccion = EleccionArchivo()
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private suspend fun confirmar(r: ResultadoHerramienta): String {
        assertTrue("esperaba Confirmar y fue $r", r is ResultadoHerramienta.Confirmar)
        return (r as ResultadoHerramienta.Confirmar).accion.ejecutar()
    }

    @Test fun atajosDeEscanear() {
        val h = HerramientaEscanear(zonas, ejecutor)
        assertEquals(args(), h.atajo("Revisa mis archivos"))
        assertEquals(args(), h.atajo("busca archivos repetidos"))
        assertEquals(args(), h.atajo("busca basura"))
        assertEquals(args("carpeta" to "descargas"), h.atajo("Limpia mis descargas"))
        assertEquals(args("carpeta" to "descargas"), h.atajo("limpia la carpeta de Descargas"))
        assertNull(h.atajo("busca trucos de minecraft"))
        assertTrue(atajoAbrirBusqueda("busca repetidos") != null) // abrir_busqueda también lo tomaría: por eso escanear va antes
    }

    @Test fun escanearPideConfirmacionYLimpia() = runBlocking {
        casa.archivo("Descargas/peli.part", "a medias")
        casa.archivo("Documentos/foto.jpg", "IMG"); casa.archivo("Descargas/foto.jpg", "IMG")
        val h = HerramientaEscanear(zonas, ejecutor)
        assertEquals("Revisando tus archivos.", h.aviso(args()))
        val r = h.ejecutar(args()) as ResultadoHerramienta.Confirmar
        assertEquals("Encontré 1 repetido y 1 de basura, 11 B. ¿Los mando a la papelera?", r.accion.lectura)
        assertTrue(r.accion.resumen.contains("Descargas/foto.jpg · repetido"))
        // Los nombres salen del disco (una descarga los puso): la tarjeta marca la conversación.
        assertTrue(r.accion.ajeno)
        assertEquals("Listo: mandé 2 a la papelera.", r.accion.ejecutar())
        assertEquals(2, papelera.mandados.size)
        assertTrue(File(casa.documentos, "foto.jpg").exists())
    }

    @Test fun escanearTodoLimpio() = runBlocking {
        casa.archivo("Documentos/unico.txt", "hola")
        assertEquals(ResultadoHerramienta.Ok("Todo limpio."), HerramientaEscanear(zonas, ejecutor).ejecutar(args()))
    }

    @Test fun limpiaDescargasSoloEsa() = runBlocking {
        casa.archivo("Descargas/a.tmp", "1")
        casa.archivo("Documentos/b.tmp", "2")
        val r = HerramientaEscanear(zonas, ejecutor).ejecutar(args("carpeta" to "descargas")) as ResultadoHerramienta.Confirmar
        assertTrue(r.accion.resumen.contains("a.tmp"))
        assertFalse(r.accion.resumen.contains("b.tmp"))
        assertEquals(ResultadoHerramienta.Error("No encontré la carpeta xyz."),
            HerramientaEscanear(zonas, ejecutor).ejecutar(args("carpeta" to "xyz")))
    }

    @Test fun organizarConfirmaYDeshace() = runBlocking {
        casa.archivo("Descargas/a.jpg", "1"); casa.archivo("Descargas/b.pdf", "2")
        val h = HerramientaOrganizar(zonas, ejecutor)
        assertEquals(args("carpeta" to "descargas"), h.atajo("organiza mis descargas"))
        val r = h.ejecutar(args("carpeta" to "descargas")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Ordeno los 2 archivos sueltos de Descargas en carpetas por tipo?", r.accion.lectura)
        assertTrue(r.accion.ajeno)
        r.accion.ejecutar()
        assertTrue(File(casa.descargas, "Imágenes/a.jpg").exists())
        val d = HerramientaDeshacer(ejecutor, zonas)
        assertEquals(args(), d.atajo("deshaz eso"))
        assertEquals("Deshice: volvieron 2 archivos a su sitio.", confirmar(d.ejecutar(args())))
        assertTrue(File(casa.descargas, "a.jpg").exists())
        assertFalse(File(casa.descargas, "Imágenes").exists())
    }

    @Test fun moverConVariosPreguntaCualYLaEleccionSirve() = runBlocking {
        casa.archivo("Descargas/nota 1.txt", "1"); casa.archivo("Escritorio/nota 2.txt", "2")
        val h = HerramientaMover(zonas, ejecutor, eleccion)
        val r = h.ejecutar(args("nombre" to "nota", "destino" to "documentos"))
        assertTrue(r is ResultadoHerramienta.Ok && r.texto.startsWith("Encontré 2: 1) ") && r.texto.endsWith("¿Cuál?") && r.ajeno)
        val elegido = h.atajo("el segundo")
        assertEquals(args("eleccion" to "2"), elegido)
        val c = h.ejecutar(elegido!!) as ResultadoHerramienta.Confirmar
        val segundo = Regex("2\\) (.+?) \\(en ").find((r as ResultadoHerramienta.Ok).texto)!!.groupValues[1].trim()
        assertTrue(c.accion.lectura, c.accion.lectura.startsWith("¿Muevo "))
        c.accion.ejecutar()
        assertTrue(File(casa.documentos, File(segundo).name).exists())
        assertNull(h.atajo("el segundo")) // ya se usó
    }

    @Test fun eleccionSinPendienteNoEsAtajo() {
        assertNull(HerramientaMover(zonas, ejecutor, eleccion).atajo("el 2"))
        assertNull(HerramientaRenombrar(zonas, ejecutor, eleccion).atajo("uno"))
    }

    @Test fun moverACarpetaNuevaLaCreaSegunElTipo() = runBlocking {
        casa.archivo("Descargas/playa.jpg", "foto")
        val c = HerramientaMover(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "playa", "destino" to "Viajes")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Creo la carpeta Viajes en Imágenes y muevo playa.jpg ahí?", c.accion.lectura)
        c.accion.ejecutar()
        assertTrue(File(casa.imagenes, "Viajes/playa.jpg").exists())
    }

    @Test fun renombrarConservaExtension() = runBlocking {
        casa.archivo("Imágenes/foto1.jpg", "foto")
        val c = HerramientaRenombrar(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "foto1", "nuevo" to "playa")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Le cambio el nombre a foto1.jpg por playa.jpg?", c.accion.lectura)
        c.accion.ejecutar()
        assertTrue(File(casa.imagenes, "playa.jpg").exists())
    }

    @Test fun noEncuentraElArchivo() = runBlocking {
        assertEquals(ResultadoHerramienta.Error("No encontré «xyz»."),
            HerramientaRenombrar(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "xyz", "nuevo" to "abc")))
    }

    @Test fun crearArchivoNoSobrescribe() = runBlocking {
        val h = HerramientaCrearArchivo(zonas, ejecutor)
        val c = h.ejecutar(args("nombre" to "lista", "contenido" to "leche, pan y huevos")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Creo el archivo lista.txt en Documentos?", c.accion.lectura)
        assertEquals("Listo, creé lista.txt.", c.accion.ejecutar())
        assertEquals("leche, pan y huevos\n", File(casa.documentos, "lista.txt").readText())
        assertEquals(ResultadoHerramienta.Error("Ya existe lista.txt en Documentos."),
            h.ejecutar(args("nombre" to "lista.txt", "contenido" to "otra cosa")))
    }

    @Test fun crearCarpetaEnDocumentosPorDefecto() = runBlocking {
        val h = HerramientaCrearCarpeta(zonas, ejecutor)
        val c = h.ejecutar(args("nombre" to "Facturas")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Creo la carpeta Facturas en Documentos?", c.accion.lectura)
        c.accion.ejecutar()
        assertTrue(File(casa.documentos, "Facturas").isDirectory)
        val m = h.ejecutar(args("nombre" to "Mapas", "en" to "descargas")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Creo la carpeta Mapas en Descargas?", m.accion.lectura)
        assertTrue(h.ejecutar(args("nombre" to ".oculta")) is ResultadoHerramienta.Error)
        assertTrue(h.ejecutar(args("nombre" to "a/b")) is ResultadoHerramienta.Error)
    }

    @Test fun deshacerSinNada() = runBlocking {
        assertEquals(ResultadoHerramienta.Ok("No hay nada que deshacer."), HerramientaDeshacer(ejecutor, zonas).ejecutar(args()))
    }

    @Test fun escanearNoBotaSiCambioAntesDelSi() = runBlocking {
        casa.archivo("Documentos/informe.pdf", "PDF"); val sobra = casa.archivo("Descargas/informe.pdf", "PDF")
        val vacio = casa.archivo("Escritorio/notas.txt", "")
        val r = HerramientaEscanear(zonas, ejecutor).ejecutar(args()) as ResultadoHerramienta.Confirmar
        casa.archivo("Documentos/informe.pdf", "PDF editado")   // Juan edita la copia que se iba a quedar
        casa.archivo("Escritorio/notas.txt", "ya no está vacío")
        r.accion.ejecutar()
        assertTrue(sobra.exists())
        assertEquals("ya no está vacío", vacio.readText())
        assertEquals(0, papelera.mandados.size)
    }

    @Test fun atajosNoRobanFrasesNormales() {
        casa.dir("Documentos/Semana 3")
        val o = HerramientaOrganizar(zonas, ejecutor)
        val e = HerramientaEscanear(zonas, ejecutor)
        assertNull(o.atajo("ordena una pizza"))
        assertNull(o.atajo("organiza mi día"))
        assertNull(o.atajo("organiza mi semana"))
        assertNull(e.atajo("limpia la pantalla"))
        assertEquals(args("carpeta" to "descargas"), o.atajo("organiza mis descargas"))
        assertEquals(args("carpeta" to "semana 3"), o.atajo("organiza la carpeta semana 3"))
        assertEquals(args("carpeta" to "descargas"), e.atajo("limpia mis descargas"))
    }

    @Test fun papeleraPideConfirmacionYSeDeshace() = runBlocking {
        val f = casa.archivo("Descargas/user1.dat", "datos")
        val h = HerramientaPapelera(zonas, ejecutor, eleccion)
        val c = h.ejecutar(args("nombre" to "user1.dat")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Mando user1.dat a la papelera?", c.accion.lectura)
        assertEquals("Listo, mandé user1.dat a la papelera.", c.accion.ejecutar())
        assertFalse(f.exists())
        confirmar(HerramientaDeshacer(ejecutor, zonas).ejecutar(args()))
        assertEquals("datos", f.readText())
    }

    @Test fun papeleraDeCarpetaConCosas() = runBlocking {
        casa.archivo("Descargas/prueba-fenix/a.txt", "1")
        val c = HerramientaPapelera(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "prueba fenix")) as ResultadoHerramienta.Confirmar
        c.accion.ejecutar()
        assertFalse(File(casa.descargas, "prueba-fenix").exists())
    }

    @Test fun papeleraNoTocaProyectos() = runBlocking {
        casa.dir("Documentos/Proyectos/repo/.git")
        val r = HerramientaPapelera(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "proyectos"))
        assertTrue("$r", r is ResultadoHerramienta.Error)
        assertTrue(File(casa.documentos, "Proyectos").exists())
    }

    @Test fun moverALaPapeleraLaManda() = runBlocking {
        casa.archivo("Descargas/viejo.txt", "x")
        val c = HerramientaMover(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "viejo", "destino" to "la papelera")) as ResultadoHerramienta.Confirmar
        assertEquals("¿Mando viejo.txt a la papelera?", c.accion.lectura)
        c.accion.ejecutar()
        assertFalse(File(casa.documentos, "papelera").exists())
        assertEquals(1, papelera.mandados.size)
    }

    @Test fun buscaTambienSueltosEnLaCarpetaPersonal() = runBlocking {
        casa.archivo("suelto.txt", "x")
        val c = HerramientaPapelera(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "suelto.txt"))
        assertTrue("$c", c is ResultadoHerramienta.Confirmar)
    }
    private val libre = { com.fenixasistente.pc.archivos.zonaLibre(casa.home.canonicalFile, File(casa.home, "Obsidian")) }
    private fun mover() = HerramientaMover(zonas, ejecutor, eleccion, libre = libre)
    private fun accion(r: ResultadoHerramienta) = (r as ResultadoHerramienta.Confirmar).accion

    @Test fun moverUnaFotoSeHaceSinPreguntarYDiceLoQueHizo() = runBlocking {
        casa.archivo("Descargas/foto.jpg")
        val a = accion(mover().ejecutar(args("nombre" to "foto.jpg", "destino" to "Imágenes")))
        assertEquals(SinPreguntar.AL_MOMENTO, a.sinPreguntar)
        assertEquals("Listo, moví foto.jpg a Imágenes.", a.ejecutar())
        assertTrue(File(casa.imagenes, "foto.jpg").exists())
    }

    @Test fun moverUnaCarpetaPregunta() = runBlocking {
        casa.dir("Descargas/Documentos viejos")
        val a = accion(mover().ejecutar(args("nombre" to "documentos viejos", "destino" to "Música")))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
    }

    @Test fun moverDocumentosAMusicaNuncaVaSolo() = runBlocking {
        casa.archivo("Documentos/a.txt")
        val r = mover().ejecutar(args("nombre" to "Documentos", "destino" to "Música"))
        assertTrue("$r", r !is ResultadoHerramienta.Confirmar || r.accion.sinPreguntar == SinPreguntar.NUNCA)
    }

    @Test fun moverALaPapeleraPregunta() = runBlocking {
        casa.archivo("Descargas/playa.jpg")
        val a = accion(mover().ejecutar(args("nombre" to "playa", "destino" to "la papelera")))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
    }

    @Test fun moverCreandoCarpetaPregunta() = runBlocking {
        casa.archivo("Descargas/factura.pdf")
        val a = accion(mover().ejecutar(args("nombre" to "factura", "destino" to "Facturas")))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
    }

    @Test fun sinZonaLibreSiemprePregunta() = runBlocking {
        casa.archivo("Descargas/playa.jpg")
        val h = HerramientaMover(zonas, ejecutor, eleccion)
        assertEquals(SinPreguntar.NUNCA, accion(h.ejecutar(args("nombre" to "playa", "destino" to "Imágenes"))).sinPreguntar)
    }

    @Test fun renombrarUnArchivoSueltoVaSolo() = runBlocking {
        casa.archivo("Imágenes/foto1.jpg")
        val h = HerramientaRenombrar(zonas, ejecutor, eleccion, libre = libre)
        val a = accion(h.ejecutar(args("nombre" to "foto1", "nuevo" to "playa")))
        assertEquals(SinPreguntar.AL_MOMENTO, a.sinPreguntar)
        assertEquals("Listo, ahora se llama playa.jpg.", a.ejecutar())
    }

    @Test fun siCambioAntesDeMoverNoDiceQueLoMovio() = runBlocking {
        val f = casa.archivo("Descargas/playa.jpg")
        val a = accion(mover().ejecutar(args("nombre" to "playa", "destino" to "Imágenes")))
        f.writeText("otra cosa distinta")
        assertEquals("No pude mover playa.jpg. playa.jpg no lo toqué porque cambió.", a.ejecutar())
    }

    @Test fun organizarSoloVaSoloSiNoCreaCarpetas() = runBlocking {
        casa.archivo("Descargas/a.jpg")
        val h = HerramientaOrganizar(zonas, ejecutor, libre = libre)
        assertEquals(SinPreguntar.NUNCA, accion(h.ejecutar(args("carpeta" to "descargas"))).sinPreguntar)
        casa.dir("Descargas/Imágenes")
        assertEquals(SinPreguntar.AL_MOMENTO, accion(h.ejecutar(args("carpeta" to "descargas"))).sinPreguntar)
    }
    private fun deshacer() = HerramientaDeshacer(ejecutor, zonas, libre = libre)

    @Test fun deshacerUnMovimientoLibreVaSolo() = runBlocking {
        val f = casa.archivo("Descargas/playa.jpg")
        accion(mover().ejecutar(args("nombre" to "playa", "destino" to "Imágenes"))).ejecutar()
        val a = accion(deshacer().ejecutar(args()))
        assertEquals(SinPreguntar.AL_MOMENTO, a.sinPreguntar)
        // Mover, renombrar y deshacer llevan el archivo que nombró Juan: no se marcan.
        assertFalse(a.ajeno)
        assertFalse(accion(mover().ejecutar(args("nombre" to "playa", "destino" to "Música"))).ajeno)
        assertEquals("¿Devuelvo playa.jpg a Descargas?", a.lectura)
        assertFalse(f.exists()) // hasta que no se ejecuta, no se toca nada
        assertEquals("Deshice: volvió 1 archivo a su sitio.", a.ejecutar())
        assertTrue(f.exists())
    }

    @Test fun deshacerQueDevuelveALaPublicaPregunta() = runBlocking {
        casa.archivo("Público/playa.jpg")
        val ida = accion(mover().ejecutar(args("nombre" to "playa", "destino" to "Documentos", "desde" to "Público")))
        assertEquals(SinPreguntar.NUNCA, ida.sinPreguntar)
        ida.ejecutar()
        val a = accion(deshacer().ejecutar(args()))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertEquals("¿Devuelvo playa.jpg a Público?", a.lectura)
        assertTrue(File(casa.documentos, "playa.jpg").exists())
    }

    @Test fun deshacerQueSacaDeLaPapeleraPregunta() = runBlocking {
        casa.archivo("Descargas/playa.jpg")
        accion(HerramientaPapelera(zonas, ejecutor, eleccion).ejecutar(args("nombre" to "playa"))).ejecutar()
        val a = accion(deshacer().ejecutar(args()))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertEquals("¿Saco playa.jpg de la papelera?", a.lectura)
    }

    @Test fun elSiNoDeshaceOtraCosaQueLaQueSeDijo() = runBlocking {
        casa.archivo("Descargas/playa.jpg"); casa.archivo("Descargas/monte.jpg")
        accion(mover().ejecutar(args("nombre" to "playa", "destino" to "Imágenes"))).ejecutar()
        val a = accion(deshacer().ejecutar(args()))
        accion(mover().ejecutar(args("nombre" to "monte", "destino" to "Imágenes"))).ejecutar()
        assertEquals("No deshice nada: desde que te pregunté hice otra cosa. Dímelo otra vez.", a.ejecutar())
        assertTrue(File(casa.imagenes, "monte.jpg").exists())
        assertTrue(File(casa.imagenes, "playa.jpg").exists())
    }
}
