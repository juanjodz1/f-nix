package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.archivos.Casa
import com.fenixasistente.pc.archivos.Ejecutor
import com.fenixasistente.pc.archivos.PapeleraFalsa
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CarpetasIdiomasTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private val papelera by lazy { PapeleraFalsa(tmp.newFolder("Trash")) }
    private val ejecutor by lazy { Ejecutor(File(tmp.root, "datos/op.json"), papelera, papelera.carpeta) }
    private val zonas: suspend () -> com.fenixasistente.pc.archivos.Zonas = { casa.zonas }
    private val eleccion = EleccionArchivo()
    private val todos = Idioma.entries.toSet()
    private fun en(i: Idioma) = IdiomaActual(todos).also { it.valor = i }
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test fun limpiaEnCuatroIdiomas() {
        val h = HerramientaEscanear(zonas, ejecutor)
        for ((f, i) in listOf(
            "clean up my downloads" to Idioma.EN, "clean the downloads folder" to Idioma.EN,
            "nettoie mes téléchargements" to Idioma.FR, "pulisci i miei scaricati" to Idioma.IT,
        )) {
            val a = h.atajoEn(f, todos)
            assertEquals(f, setOf(i), a?.idiomas)
            assertTrue(f, a!!.args["carpeta"] != null)
        }
        assertEquals(setOf(Idioma.EN), h.atajoEn("scan my files", todos)?.idiomas)
        assertEquals(setOf(Idioma.FR), h.atajoEn("analyse mes fichiers", todos)?.idiomas)
        assertEquals(setOf(Idioma.IT), h.atajoEn("controlla i miei file", todos)?.idiomas)
    }

    @Test fun limpiaNoRobaFrasesNormales() {
        val h = HerramientaEscanear(zonas, ejecutor)
        for (f in listOf("clean the kitchen", "clean up your room", "nettoie la cuisine", "nettoie l'écran",
            "pulisci la cucina", "pulisci lo schermo")) assertNull(f, h.atajoEn(f, todos))
    }

    @Test fun organizaEnCuatroIdiomas() {
        val h = HerramientaOrganizar(zonas, ejecutor)
        assertEquals(setOf(Idioma.EN), h.atajoEn("organize my downloads", todos)?.idiomas)
        assertEquals(setOf(Idioma.EN), h.atajoEn("sort the documents folder", todos)?.idiomas)
        assertEquals(setOf(Idioma.FR), h.atajoEn("range mes téléchargements", todos)?.idiomas)
        assertEquals(setOf(Idioma.FR), h.atajoEn("organise le bureau", todos)?.idiomas)
        assertEquals(setOf(Idioma.IT), h.atajoEn("organizza i miei scaricati", todos)?.idiomas)
        assertEquals(setOf(Idioma.IT), h.atajoEn("riordina la scrivania", todos)?.idiomas)
    }

    @Test fun organizaNoRobaFrasesNormales() {
        val h = HerramientaOrganizar(zonas, ejecutor)
        for (f in listOf("organize a party", "sort the list by name", "range ta chambre", "organise un voyage",
            "organizza una festa", "riordina la stanza")) assertNull(f, h.atajoEn(f, todos))
    }

    @Test fun deshazEnCuatroIdiomas() {
        val h = HerramientaDeshacer(ejecutor, zonas)
        for ((f, i) in listOf("undo" to Idioma.EN, "undo that" to Idioma.EN, "annule" to Idioma.FR, "annule ça" to Idioma.FR,
            "annulla" to Idioma.IT, "annulla l'ultima cosa" to Idioma.IT)) assertEquals(f, setOf(i), h.atajoEn(f, todos)?.idiomas)
        for (f in listOf("undo my tie", "annule mon rendez-vous", "annulla la prenotazione")) assertNull(f, h.atajoEn(f, todos))
    }

    @Test fun eleccionEnCuatroIdiomas() = runBlocking {
        casa.archivo("Descargas/nota 1.txt", "1"); casa.archivo("Escritorio/nota 2.txt", "2")
        val h = HerramientaMover(zonas, ejecutor, eleccion, en(Idioma.EN))
        val r = h.ejecutar(args("nombre" to "nota", "destino" to "documentos"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok && r.texto.startsWith("I found 2: 1) ") && r.texto.endsWith("Which one?"))
        for ((f, n) in listOf("the first one" to "1", "the second" to "2", "number two" to "2", "le premier" to "1",
            "le deuxième" to "2", "il primo" to "1", "il secondo" to "2")) {
            assertEquals(f, args("eleccion" to n), h.atajoEn(f, todos)?.args)
        }
        assertNull(h.atajoEn("the second world war", todos))
    }

    @Test fun papeleraEnCuatroIdiomas() = runBlocking {
        for ((i, destino) in listOf("trash", "the bin", "recycle bin", "corbeille", "la poubelle", "cestino").withIndex()) {
            casa.archivo("Descargas/basura$i.dat", "x")
            val c = HerramientaMover(zonas, ejecutor, eleccion, en(Idioma.EN))
                .ejecutar(args("nombre" to "basura$i.dat", "destino" to destino)) as ResultadoHerramienta.Confirmar
            assertEquals(destino, "Move basura$i.dat to the trash?", c.accion.lectura)
        }
    }

    @Test fun frasesEnIngles() = runBlocking {
        casa.archivo("Descargas/peli.part", "a medias")
        casa.archivo("Documentos/foto.jpg", "IMG"); casa.archivo("Descargas/foto.jpg", "IMG")
        val esc = HerramientaEscanear(zonas, ejecutor, idioma = en(Idioma.EN))
        assertEquals("Checking your files.", esc.aviso(args()))
        val r = esc.ejecutar(args()) as ResultadoHerramienta.Confirmar
        assertEquals("I found 1 duplicate and 1 junk file, 11 B. Should I move them to the trash?", r.accion.lectura)
        assertTrue(r.accion.resumen, r.accion.resumen.contains("Descargas/foto.jpg · duplicate"))
        assertEquals("Done: I moved 2 to the trash.", r.accion.ejecutar())

        casa.archivo("Descargas/a.jpg", "1"); casa.archivo("Descargas/b.pdf", "2")
        val org = HerramientaOrganizar(zonas, ejecutor, en(Idioma.EN)).ejecutar(args("carpeta" to "downloads")) as ResultadoHerramienta.Confirmar
        assertEquals("Should I sort the 2 loose files in Descargas into folders by type?", org.accion.lectura)
        assertTrue(org.accion.resumen, org.accion.resumen.startsWith("2 files: "))
        assertEquals("Done, I sorted 4 things in Descargas.", org.accion.ejecutar())
        assertEquals("Undone: 2 files went back to where they were.",
            (HerramientaDeshacer(ejecutor, zonas, en(Idioma.EN)).ejecutar(args()) as ResultadoHerramienta.Confirmar).accion.ejecutar())
        // El segundo «undo» deshace lo anterior (la limpieza); luego ya no queda nada.
        assertEquals("Undone: 2 files went back to where they were.",
            (HerramientaDeshacer(ejecutor, zonas, en(Idioma.EN)).ejecutar(args()) as ResultadoHerramienta.Confirmar).accion.ejecutar())
        assertEquals(ResultadoHerramienta.Ok("There's nothing to undo."), HerramientaDeshacer(ejecutor, zonas, en(Idioma.EN)).ejecutar(args()))

        casa.archivo("Imágenes/playa.jpg", "x")
        val mov = HerramientaMover(zonas, ejecutor, eleccion, en(Idioma.EN))
            .ejecutar(args("nombre" to "playa.jpg", "destino" to "Viajes")) as ResultadoHerramienta.Confirmar
        assertEquals("Should I create the folder Viajes in Imágenes and move playa.jpg there?", mov.accion.lectura)
        assertEquals("Done, I moved playa.jpg to Viajes.", mov.accion.ejecutar())

        casa.archivo("Escritorio/foto1.jpg", "x")
        val ren = HerramientaRenombrar(zonas, ejecutor, eleccion, en(Idioma.EN))
            .ejecutar(args("nombre" to "foto1", "nuevo" to "playa")) as ResultadoHerramienta.Confirmar
        assertEquals("Should I rename foto1.jpg to playa.jpg?", ren.accion.lectura)
        assertEquals("Done, now it's called playa.jpg.", ren.accion.ejecutar())

        casa.archivo("Descargas/user1.dat", "datos")
        val pap = HerramientaPapelera(zonas, ejecutor, eleccion, en(Idioma.EN))
            .ejecutar(args("nombre" to "user1.dat")) as ResultadoHerramienta.Confirmar
        assertEquals("Move user1.dat to the trash?", pap.accion.lectura)
        assertEquals("Done, I moved user1.dat to the trash.", pap.accion.ejecutar())
        assertEquals(ResultadoHerramienta.Error("I couldn't find \"user1.dat\"."),
            HerramientaPapelera(zonas, ejecutor, eleccion, en(Idioma.EN)).ejecutar(args("nombre" to "user1.dat")))

        val cc = HerramientaCrearCarpeta(zonas, ejecutor, en(Idioma.EN)).ejecutar(args("nombre" to "Facturas")) as ResultadoHerramienta.Confirmar
        assertEquals("Should I create the folder Facturas in Documentos?", cc.accion.lectura)
        assertEquals("Done, I created the folder Facturas.", cc.accion.ejecutar())
        val ca = HerramientaCrearArchivo(zonas, ejecutor, en(Idioma.EN)).ejecutar(args("nombre" to "lista")) as ResultadoHerramienta.Confirmar
        assertEquals("Should I create the file lista.txt in Documentos?", ca.accion.lectura)
        assertEquals("Done, I created lista.txt.", ca.accion.ejecutar())
        assertEquals(ResultadoHerramienta.Error("lista.txt already exists in Documentos."),
            HerramientaCrearArchivo(zonas, ejecutor, en(Idioma.EN)).ejecutar(args("nombre" to "lista")))
        assertEquals(ResultadoHerramienta.Error("I couldn't find the folder xyz."),
            HerramientaEscanear(zonas, ejecutor, idioma = en(Idioma.EN)).ejecutar(args("carpeta" to "xyz")))
    }

    @Test fun escaneoEnItalianoYFrances() = runBlocking {
        casa.archivo("Documentos/foto.jpg", "IMG"); casa.archivo("Descargas/foto.jpg", "IMG")
        val it = HerramientaEscanear(zonas, ejecutor, idioma = en(Idioma.IT)).ejecutar(args()) as ResultadoHerramienta.Confirmar
        assertEquals("Ho trovato 1 doppione, 3 B. Lo sposto nel cestino?", it.accion.lectura)
        val fr = HerramientaEscanear(zonas, ejecutor, idioma = en(Idioma.FR)).ejecutar(args()) as ResultadoHerramienta.Confirmar
        assertEquals("J'ai trouvé 1 doublon, 3 o. Je le mets à la corbeille ?", fr.accion.lectura)
    }
}
