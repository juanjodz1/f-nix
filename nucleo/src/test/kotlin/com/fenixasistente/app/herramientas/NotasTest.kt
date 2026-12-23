package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.Nota
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotasTest {
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private val notas = NotaDaoFalso()
    private val datos = DatoDaoFalso()
    private var reloj = 0L

    @Test
    fun anotarGuarda() = runTest {
        val r = HerramientaAnotar(notas) { ++reloj }.ejecutar(args("texto" to "comprar pan"))
        assertEquals(ResultadoHerramienta.Ok("Anotado."), r)
        assertEquals("comprar pan", notas.notas.single().texto)
    }

    @Test
    fun leerNotasListaDiezDesdeLaMasReciente() = runTest {
        repeat(12) { notas.insertar(Nota(texto = "nota ${it + 1}", creada = it + 1L)) }
        val r = HerramientaLeerNotas(notas).ejecutar(args()) as ResultadoHerramienta.Ok
        val lineas = r.texto.lines()
        assertEquals(10, lineas.size)
        assertEquals("1. nota 12.", lineas.first())
        assertEquals("10. nota 3.", lineas.last())
        assertTrue(r.ajeno)
    }

    @Test
    fun sinNotas() = runTest {
        assertEquals(ResultadoHerramienta.Ok("No tienes notas."), HerramientaLeerNotas(notas).ejecutar(args()))
    }

    @Test
    fun borrarNotaPideConfirmacionYNoBorraAntes() = runTest {
        repeat(4) { notas.insertar(Nota(texto = "nota ${it + 1}", creada = it + 1L)) }
        val r = HerramientaBorrarNota(notas).ejecutar(args("numero" to "3"))
        assertTrue(r is ResultadoHerramienta.Confirmar)
        val accion = (r as ResultadoHerramienta.Confirmar).accion
        assertEquals("¿Borro la nota 3: nota 2?", accion.lectura)
        assertEquals(4, notas.notas.size)
        assertEquals("Nota borrada.", accion.ejecutar())
        assertEquals(listOf("nota 4", "nota 3", "nota 1"), notas.todos().map { it.texto })
    }

    @Test
    fun borrarNotaQueNoExiste() = runTest {
        notas.insertar(Nota(texto = "x", creada = 1))
        assertEquals(ResultadoHerramienta.Error("No existe la nota 99."), HerramientaBorrarNota(notas).ejecutar(args("numero" to "99")))
    }

    @Test
    fun numerosEnPalabras() {
        assertEquals(3, numeroDesdeTexto("3"))
        assertEquals(3, numeroDesdeTexto("la tres"))
        assertEquals(1, numeroDesdeTexto("primera"))
        assertNull(numeroDesdeTexto("ninguna"))
    }

    @Test
    fun recordarDato() = runTest {
        assertEquals(ResultadoHerramienta.Ok("Lo recordaré."), HerramientaRecordarDato(datos) { 1 }.ejecutar(args("dato" to "mi color favorito es el azul")))
        assertEquals("mi color favorito es el azul", datos.datos.single().texto)
    }

    @Test
    fun queSabesEncuentraPorPalabraSinTildes() = runTest {
        datos.insertar(Dato(texto = "el cumpleaños de mamá es el 3 de mayo", creado = 1))
        datos.insertar(Dato(texto = "mi color favorito es el azul", creado = 2))
        val r = HerramientaQueSabes(datos).ejecutar(args("tema" to "cumpleanos")) as ResultadoHerramienta.Ok
        assertTrue(r.texto, r.texto.contains("el cumpleaños de mamá es el 3 de mayo"))
        val color = HerramientaQueSabes(datos).ejecutar(args("tema" to "mi color favorito")) as ResultadoHerramienta.Ok
        assertEquals("Sé que tu color favorito es el azul.", color.texto)
        assertTrue(color.ajeno)
    }

    @Test
    fun queSabesConPregunta() = runTest {
        datos.insertar(Dato(texto = "mi equipo es el América", creado = 1))
        val r = HerramientaQueSabes(datos).ejecutar(args("tema" to "cuál es mi equipo")) as ResultadoHerramienta.Ok
        assertEquals("Sé que tu equipo es el América.", r.texto)
    }

    @Test
    fun queSabesSinNada() = runTest {
        assertEquals(ResultadoHerramienta.Ok("No tengo nada guardado sobre eso."), HerramientaQueSabes(datos).ejecutar(args("tema" to "perros")))
    }

    @Test
    fun memoriaDaLosUltimos20() = runTest {
        repeat(25) { datos.insertar(Dato(texto = "dato $it", creado = it.toLong())) }
        val m = Memoria(datos).recientes()
        assertEquals(20, m.size)
        assertEquals("dato 24", m.first())
    }

    @Test
    fun atajos() {
        assertEquals("debo comprar pan", atajoAnotar("Anota que debo comprar pan."))
        assertEquals("llamar al banco", atajoAnotar("Fénix, apúntame llamar al banco"))
        assertNull(atajoAnotar("¿Anotaste lo del pan?"))
        assertEquals(true, atajoLeerNotas("Léeme mis notas"))
        assertEquals(true, atajoLeerNotas("¿Qué notas tengo?"))
        assertEquals(false, atajoLeerNotas("Borra la nota 2"))
        assertEquals("mi color favorito es el azul", atajoRecordarDato("Recuerda que mi color favorito es el azul"))
        assertNull(atajoRecordarDato("Recuérdame comprar pan"))
        assertEquals("mi color favorito", atajoQueSabes("¿Qué sabes de mi color favorito?"))
        assertEquals("cuál es mi equipo", atajoQueSabes("¿Te acuerdas de cuál es mi equipo?"))
        assertEquals("Cómo se llama mi perro", atajoQueSabes("¿Cómo se llama mi perro?"))
        assertEquals("cuál es mi equipo", atajoQueSabes("¿Recuerdas cuál es mi equipo?"))
        assertNull(atajoQueSabes("¿Cuál es la capital de Francia?"))
        assertNull(atajoQueSabes("Abre mi WhatsApp"))
        assertEquals("2", atajoBorrarNota("Borra la nota 2"))
        assertEquals("tres", atajoBorrarNota("elimina la nota tres"))
    }

    @Test
    fun siClaro() {
        assertTrue(Confirmaciones.esSiClaro("Sí."))
        assertTrue(Confirmaciones.esSiClaro("dale"))
        assertTrue(Confirmaciones.esSiClaro("sí, claro"))
        assertTrue(!Confirmaciones.esSiClaro("sí, pero no llames"))
        assertTrue(!Confirmaciones.esSiClaro("no"))
    }

    @Test
    fun borrarUsaLaListaQueSeLeyo() = runTest {
        notas.insertar(Nota(texto = "A", creada = 3))
        notas.insertar(Nota(texto = "B", creada = 2))
        notas.insertar(Nota(texto = "C", creada = 1))
        val leidas = NotasLeidas()
        HerramientaLeerNotas(notas, leidas = leidas).ejecutar(args())
        // Juan edita C en Obsidian: ahora es la más reciente y el orden cambia a C, A, B.
        notas.notas.replaceAll { if (it.texto == "C") it.copy(creada = 9) else it }
        val r = HerramientaBorrarNota(notas, leidas = leidas).ejecutar(args("numero" to "2")) as ResultadoHerramienta.Confirmar
        assertTrue(r.accion.lectura, ": B?" in r.accion.lectura)
        r.accion.ejecutar()
        assertEquals(setOf("A", "C"), notas.notas.map { it.texto }.toSet())
    }

    @Test
    fun borrarNotaQueYaNoEstaLoDice() = runTest {
        notas.insertar(Nota(texto = "A", creada = 1))
        val leidas = NotasLeidas()
        HerramientaLeerNotas(notas, leidas = leidas).ejecutar(args())
        notas.notas.clear()
        val r = HerramientaBorrarNota(notas, leidas = leidas).ejecutar(args("numero" to "1"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Error && "ya no está" in r.mensaje)
    }

    @Test
    fun borradoQueNoPasaNoDiceBorrada() = runTest {
        notas.insertar(Nota(texto = "A", creada = 1))
        val r = HerramientaBorrarNota(notas).ejecutar(args("numero" to "1")) as ResultadoHerramienta.Confirmar
        // Antes del «sí», la nota desaparece (Juan la renombró en Obsidian).
        notas.notas.clear()
        assertTrue(r.accion.ejecutar().startsWith("Esa nota ya no está"))
    }

    @Test
    fun papeleraQueFallaNoDiceBorrada() = runTest {
        val terca = object : com.fenixasistente.app.datos.NotaDao by notas {
            override suspend fun borrar(id: Long) {}
        }
        notas.insertar(Nota(texto = "A", creada = 1))
        val r = HerramientaBorrarNota(terca).ejecutar(args("numero" to "1")) as ResultadoHerramienta.Confirmar
        assertTrue(r.accion.ejecutar().startsWith("No pude borrar"))
    }
}
