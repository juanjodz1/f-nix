package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.agente.ContenidoMcp
import com.fenixasistente.pc.agente.HerramientaMcp
import com.fenixasistente.pc.agente.RespuestaMcp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Un nodo de accesibilidad inventado: lo que devolvería AT-SPI, sin D-Bus. */
private class NodoFalso(
    override val rol: String,
    override val nombre: String = "",
    override val estados: Set<String> = setOf("showing", "visible", "enabled"),
    private val hijos: List<NodoFalso> = emptyList(),
    private val alHijos: () -> Unit = {},
) : NodoAccesible {
    var pulsado = 0
    var enfocado = 0
    var vivo = true
    override fun hijos(): List<NodoAccesible> { alHijos(); return hijos }
    override fun pulsar(): Boolean { if (vivo) pulsado++; return vivo }
    override fun enfocar(): Boolean { if (vivo) enfocado++; return vivo }
}

private val VISIBLE = setOf("showing", "visible", "enabled")

private class ArbolFalso(
    var elementos: List<Elemento> = emptyList(),
    val falla: Exception? = null,
) : ArbolAccesible {
    val pulsados = mutableListOf<Int>()
    val enfocados = mutableListOf<Int>()
    var validos: Set<Int> = emptySet()
    override suspend fun leer(): List<Elemento> {
        falla?.let { throw it }
        validos = elementos.map { it.n }.toSet()
        return elementos
    }
    override suspend fun pulsar(n: Int): Boolean = (n in validos).also { if (it) pulsados += n }
    override suspend fun enfocar(n: Int): Boolean = (n in validos).also { if (it) enfocados += n }
}

class AccesibilidadTest {
    private fun texto(r: RespuestaMcp) = r.contenido.filterIsInstance<ContenidoMcp.Texto>().joinToString("\n") { it.texto }
    private fun List<HerramientaMcp>.de(nombre: String) = first { it.nombre == nombre }
    private fun args(vararg p: Pair<String, Int>) = JsonObject(p.associate { (k, v) -> k to JsonPrimitive(v) })

    // ---- textoDeArbol ----

    @Test
    fun textoDeArbolFormatea() {
        val e = listOf(
            Elemento(1, "application", "Archivos", emptySet(), 0),
            Elemento(2, "frame", "Descargas", setOf("active"), 1),
            Elemento(3, "push button", "Atrás", emptySet(), 2),
            Elemento(4, "text", "", setOf("editable", "focused"), 2),
        )
        assertEquals(
            """
            [1] application «Archivos»
              [2] frame «Descargas» (active)
                [3] push button «Atrás»
                [4] text (editable, focused)
            """.trimIndent(),
            textoDeArbol(e),
        )
    }

    @Test
    fun textoDeArbolLimpiaNombresLargosYSaltos() {
        val t = textoDeArbol(listOf(Elemento(1, "label", "uno\ndos " + "x".repeat(500), emptySet(), 0)))
        assertFalse(t.contains("\n"))
        assertTrue(t.startsWith("[1] label «uno dos x"))
        assertTrue(t.length < 260)
        assertTrue(t.endsWith("…»"))
    }

    @Test
    fun textoDeArbolRecortaYLoDice() {
        // Muchos elementos (Firefox con muchas pestañas): máximo 400 y lo dice.
        val muchos = (1..1000).map { Elemento(it, "page tab", "P$it", emptySet(), 0) }
        val t = textoDeArbol(muchos)
        val lineas = t.lines()
        assertEquals(401, lineas.size)
        assertTrue(lineas[399].contains("[400]"))
        assertEquals("… (recortado: 600 elementos más)", lineas.last())

        // Nombres largos: el tope de letras manda antes que el de elementos.
        val largos = (1..300).map { Elemento(it, "link", "y".repeat(150), emptySet(), 0) }
        val t2 = textoDeArbol(largos)
        assertTrue(t2.length <= 12_000 + 60)
        assertTrue(t2.lines().last().startsWith("… (recortado: "))
        val mostrados = t2.lines().count { it.startsWith("[") }
        assertEquals("… (recortado: ${300 - mostrados} elementos más)", t2.lines().last())

        // Sin recorte no hay cola.
        assertFalse(textoDeArbol(muchos.take(10)).contains("recortado"))
    }

    // ---- decodificar estados de AT-SPI ----

    @Test
    fun estadosDeAtspi() {
        // ACTIVE 1, ENABLED 8, FOCUSED 12, SHOWING 25, VISIBLE 30; CHECKED 4 en la segunda palabra no: es de la primera.
        val bajo = (1L shl 1) or (1L shl 8) or (1L shl 12) or (1L shl 25) or (1L shl 30) or (1L shl 4)
        assertEquals(setOf("active", "enabled", "focused", "showing", "visible", "checked"), decodificarEstados(listOf(bajo, 0L)))
        assertEquals(setOf("selected", "editable"), decodificarEstados(listOf((1L shl 23) or (1L shl 7))))
        assertEquals(emptySet<String>(), decodificarEstados(emptyList()))
    }

    // ---- armar la lista desde el árbol ----

    @Test
    fun armarListaVentanaActivaPrimeroYOmiteOcultos() {
        val raiz = NodoFalso("desktop frame", "main", hijos = listOf(
            NodoFalso("application", "Terminal", emptySet(), listOf(
                NodoFalso("frame", "~", VISIBLE, listOf(NodoFalso("terminal", "", VISIBLE + "focused"))),
            )),
            NodoFalso("application", "Firefox", emptySet(), listOf(
                NodoFalso("frame", "Minimizada", VISIBLE + "iconified", listOf(NodoFalso("push button", "Nunca"))),
                NodoFalso("frame", "Inicio — Firefox", VISIBLE + "active", listOf(
                    NodoFalso("panel", "", VISIBLE, listOf(
                        NodoFalso("push button", "Recargar"),
                        NodoFalso("push button", "Oculto", setOf("visible", "enabled")),
                        NodoFalso("panel", "", setOf("visible"), listOf(NodoFalso("link", "Dentro de algo oculto"))),
                        NodoFalso("check box", "Recordar", VISIBLE + "checked"),
                        NodoFalso("push button", "Apagado", setOf("showing", "visible")),
                    )),
                )),
            )),
            NodoFalso("application", "SinVentanas", emptySet(), emptyList()),
        ))
        val l = armarLista(raiz)
        assertFalse(l.cortada)
        assertEquals(
            listOf(
                "1 application Firefox 0", "2 frame Inicio — Firefox 1", "3 push button Recargar 2",
                "4 check box Recordar 2", "5 push button Apagado 2",
                "6 application Terminal 0", "7 frame ~ 1", "8 terminal  2",
            ),
            l.elementos.map { "${it.n} ${it.rol} ${it.nombre} ${it.nivel}" },
        )
        // Estados limpios: sin showing/visible/enabled; un botón sin enabled sale «disabled».
        assertEquals(setOf("active"), l.elementos[1].estados)
        assertEquals(setOf("checked"), l.elementos[3].estados)
        assertEquals(setOf("disabled"), l.elementos[4].estados)
        assertEquals(setOf("focused"), l.elementos[7].estados)
        assertEquals(l.elementos.size, l.nodos.size)
        assertEquals("Recargar", l.nodos[2].nombre)
    }

    @Test
    fun armarListaRespetaLaProfundidad() {
        fun cadena(n: Int): NodoFalso = if (n == 0) NodoFalso("label", "fondo") else NodoFalso("panel", "p$n", hijos = listOf(cadena(n - 1)))
        val raiz = NodoFalso("desktop frame", hijos = listOf(NodoFalso("application", "App", emptySet(), listOf(
            NodoFalso("frame", "V", VISIBLE + "active", listOf(cadena(40))),
        ))))
        val l = armarLista(raiz, maxNivel = 25)
        assertTrue(l.elementos.size in 20..27)
        assertFalse(l.elementos.any { it.nombre == "fondo" })
    }

    @Test
    fun armarListaCortaPorTiempoYLoDice() {
        var ahora = 0L
        val muchos = (1..100).map { i -> NodoFalso("push button", "B$i", alHijos = { ahora += 50 }) }
        val raiz = NodoFalso("desktop frame", hijos = listOf(NodoFalso("application", "App", emptySet(), listOf(
            NodoFalso("frame", "V", VISIBLE + "active", muchos),
        ))))
        val l = armarLista(raiz, plazoMs = 2_000, reloj = { ahora })
        assertTrue(l.cortada)
        assertTrue(l.elementos.size in 30..50)
    }

    @Test
    fun armarListaCortaPorCantidad() {
        val raiz = NodoFalso("desktop frame", hijos = listOf(NodoFalso("application", "App", emptySet(), listOf(
            NodoFalso("frame", "V", VISIBLE + "active", (1..50).map { NodoFalso("link", "L$it") }),
        ))))
        val l = armarLista(raiz, maxElementos = 10)
        assertTrue(l.cortada)
        assertEquals(10, l.elementos.size)
    }

    // ---- ArbolAtspi sobre nodos falsos: números de la última lectura ----

    @Test
    fun arbolGuardaLosNodosDeLaUltimaLectura() = runBlocking {
        val boton = NodoFalso("push button", "Guardar")
        val campo = NodoFalso("text", "Nombre", VISIBLE + "editable")
        var raiz = NodoFalso("desktop frame", hijos = listOf(NodoFalso("application", "App", emptySet(), listOf(
            NodoFalso("frame", "V", VISIBLE + "active", listOf(boton, campo)),
        ))))
        val arbol = ArbolAtspi(abrirRaiz = { raiz })
        assertFalse(arbol.pulsar(3)) // sin lectura no hay números
        val e = arbol.leer()
        assertEquals("Guardar", e[2].nombre)
        assertTrue(arbol.pulsar(3))
        assertEquals(1, boton.pulsado)
        assertTrue(arbol.enfocar(4))
        assertEquals(1, campo.enfocado)
        assertFalse(arbol.pulsar(99))
        boton.vivo = false // la ventana cambió: el nodo ya no existe
        assertFalse(arbol.pulsar(3))

        // Una lectura nueva reemplaza los números.
        val otro = NodoFalso("push button", "Otro")
        raiz = NodoFalso("desktop frame", hijos = listOf(NodoFalso("application", "App", emptySet(), listOf(
            NodoFalso("frame", "V", VISIBLE + "active", listOf(otro)),
        ))))
        arbol.leer()
        assertTrue(arbol.pulsar(3))
        assertEquals(1, otro.pulsado)
        assertFalse(arbol.enfocar(4))
    }

    // ---- herramientas MCP ----

    @Test
    fun herramientasConNombres() {
        val h = herramientasLectura(ArbolFalso(), IdiomaActual())
        assertEquals(listOf("leer_pantalla", "pulsar_elemento", "enfocar_elemento"), h.map { it.nombre })
    }

    @Test
    fun leerDevuelveTexto() = runBlocking {
        val arbol = ArbolFalso(listOf(Elemento(1, "frame", "Ajustes", setOf("active"), 0), Elemento(2, "push button", "Wi-Fi", emptySet(), 1)))
        val r = herramientasLectura(arbol, IdiomaActual()).de("leer_pantalla").hacer(JsonObject(emptyMap()))
        assertFalse(r.error)
        assertEquals("[1] frame «Ajustes» (active)\n  [2] push button «Wi-Fi»", texto(r))
    }

    @Test
    fun leerCortadaLoDice() = runBlocking {
        val arbol = object : ArbolAccesible by ArbolFalso(listOf(Elemento(1, "frame", "X", emptySet(), 0))) {
            override val ultimaCortada = true
        }
        val r = herramientasLectura(arbol, IdiomaActual()).de("leer_pantalla").hacer(JsonObject(emptyMap()))
        assertTrue(texto(r).contains("[1] frame «X»"))
        assertTrue(texto(r).contains("cortada"))
    }

    @Test
    fun pulsarNumeroValido() = runBlocking {
        val arbol = ArbolFalso(listOf(Elemento(1, "frame", "Ajustes", emptySet(), 0), Elemento(2, "push button", "Wi-Fi", emptySet(), 1)))
        val h = herramientasLectura(arbol, IdiomaActual())
        h.de("leer_pantalla").hacer(JsonObject(emptyMap()))
        val r = h.de("pulsar_elemento").hacer(args("n" to 2))
        assertFalse(r.error)
        assertEquals(listOf(2), arbol.pulsados)
        assertTrue(texto(r).contains("[2] push button «Wi-Fi»"))
        val f = h.de("enfocar_elemento").hacer(args("n" to 1))
        assertFalse(f.error)
        assertEquals(listOf(1), arbol.enfocados)
    }

    @Test
    fun numeroViejoEsError() = runBlocking {
        val arbol = ArbolFalso(listOf(Elemento(1, "frame", "Ajustes", emptySet(), 0)))
        val h = herramientasLectura(arbol, IdiomaActual())
        // Sin leer antes.
        val antes = h.de("pulsar_elemento").hacer(args("n" to 1))
        assertTrue(antes.error)
        assertTrue(texto(antes).contains("Lee la pantalla otra vez"))
        h.de("leer_pantalla").hacer(JsonObject(emptyMap()))
        val r = h.de("pulsar_elemento").hacer(args("n" to 7))
        assertTrue(r.error)
        assertTrue(texto(r).contains("Lee la pantalla otra vez"))
        val f = h.de("enfocar_elemento").hacer(args("n" to 7))
        assertTrue(f.error)
        assertTrue(texto(f).contains("Lee la pantalla otra vez"))
        // Sin número.
        assertTrue(h.de("pulsar_elemento").hacer(JsonObject(emptyMap())).error)
        assertTrue(arbol.pulsados.isEmpty())
    }

    @Test
    fun sinBusSugiereCaptura() = runBlocking {
        val r = herramientasLectura(ArbolFalso(falla = IllegalStateException("no hay bus")), IdiomaActual())
            .de("leer_pantalla").hacer(JsonObject(emptyMap()))
        assertTrue(r.error)
        assertEquals("No puedo leer la pantalla como texto; usa la captura.", texto(r))
        // Árbol vacío (las apps no exponen accesibilidad): lo mismo.
        val v = herramientasLectura(ArbolFalso(emptyList()), IdiomaActual()).de("leer_pantalla").hacer(JsonObject(emptyMap()))
        assertTrue(v.error)
        assertEquals("No puedo leer la pantalla como texto; usa la captura.", texto(v))
    }

    @Test
    fun frasesEnOtroIdioma() = runBlocking {
        val en = IdiomaActual(Idioma.entries.toSet()).apply { valor = Idioma.EN }
        val h = herramientasLectura(ArbolFalso(falla = IllegalStateException()), en)
        assertEquals("I can't read the screen as text; use the screenshot.", texto(h.de("leer_pantalla").hacer(JsonObject(emptyMap()))))
        assertTrue(texto(h.de("pulsar_elemento").hacer(args("n" to 1))).contains("Read the screen again"))
        val it = IdiomaActual(Idioma.entries.toSet()).apply { valor = Idioma.IT }
        assertTrue(texto(herramientasLectura(ArbolFalso(falla = IllegalStateException()), it).de("leer_pantalla").hacer(JsonObject(emptyMap()))).contains("cattura"))
        val fr = IdiomaActual(Idioma.entries.toSet()).apply { valor = Idioma.FR }
        assertTrue(texto(herramientasLectura(ArbolFalso(falla = IllegalStateException()), fr).de("leer_pantalla").hacer(JsonObject(emptyMap()))).contains("capture"))
    }
}
