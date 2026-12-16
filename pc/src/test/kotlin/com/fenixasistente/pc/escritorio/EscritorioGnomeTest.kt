package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.navegador.EntornoTerminado
import com.fenixasistente.pc.pantalla.Captura
import com.fenixasistente.pc.pantalla.ResultadoCaptura
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class ControlFalso : Control {
    val eventos = mutableListOf<String>()
    override var cortadoPorGnome = false
    var cerrado = false
    override suspend fun abrir() = AperturaControl.Lista
    override suspend fun mover(x: Double, y: Double) { eventos += "mover(${Math.round(x)},${Math.round(y)})" }
    override suspend fun boton(codigo: Int, apretado: Boolean) { eventos += "boton(${codigo.toString(16)},$apretado)" }
    override suspend fun rueda(eje: Int, pasos: Int) { eventos += "rueda($eje,$pasos)" }
    override suspend fun tecla(keysym: Int, apretada: Boolean) { eventos += "tecla(${keysym.toString(16)},$apretada)" }
    override fun cerrar() { cerrado = true }
}

class PortapapelesFalso(var texto: String? = null) : Portapapeles {
    val puestos = mutableListOf<String>()
    override suspend fun leer() = texto
    override suspend fun poner(texto: String): Boolean { puestos += texto; this.texto = texto; return true }
}

fun pngDe(ancho: Int, alto: Int): ByteArray =
    ByteArrayOutputStream().also { ImageIO.write(BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

class EscritorioGnomeTest {
    private val control = ControlFalso()
    private val porta = PortapapelesFalso("antes")
    private var captura: ResultadoCaptura = ResultadoCaptura.Ok(pngDe(1366, 768))
    private var esperar: suspend (Long) -> Unit = {}
    private fun escritorio() = EscritorioGnome(
        control, Captura { captura }, porta, IdiomaActual(),
        rectBarra = { Rectangle(423, 36, 520, 30) },
        esconderBarraMientras = { it() },
        esperar = { esperar(it) },
    )
    private fun j(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test fun clicIzquierdoMueveYPulsa() = runBlocking {
        val e = escritorio()
        e.ejecutar("screenshot", j("{}"))
        e.ejecutar("left_click", j("""{"coordinate":[100,200]}"""))
        assertEquals(listOf("mover(100,200)", "boton(110,true)", "boton(110,false)"), control.eventos)
    }

    @Test fun clicConCtrl() = runBlocking {
        escritorio().ejecutar("left_click", j("""{"coordinate":[5,5],"text":"ctrl"}"""))
        assertEquals(listOf("mover(5,5)", "tecla(ffe3,true)", "boton(110,true)", "boton(110,false)", "tecla(ffe3,false)"), control.eventos)
    }

    @Test fun dobleClic() = runBlocking {
        escritorio().ejecutar("double_click", j("""{"coordinate":[5,5]}"""))
        assertEquals(2, control.eventos.count { it == "boton(110,true)" })
        assertEquals(2, control.eventos.count { it == "boton(110,false)" })
    }

    @Test fun fueraDePantallaEsError() = runBlocking {
        val r = escritorio().ejecutar("left_click", j("""{"coordinate":[2000,10]}"""))
        assertTrue(r.error)
        assertTrue(control.eventos.isEmpty())
    }

    @Test fun clicEnLaBarraEsError() = runBlocking {
        val r = escritorio().ejecutar("left_click", j("""{"coordinate":[600,45]}"""))
        assertTrue(r.error)
        assertTrue(control.eventos.isEmpty())
    }

    @Test fun escalaCoordenadasConFotoAchicada() = runBlocking {
        captura = ResultadoCaptura.Ok(pngDe(2732, 1536))
        val e = escritorio()
        val foto = ImageIO.read(e.ejecutar("screenshot", j("{}")).png!!.inputStream())
        assertTrue("${foto.width}x${foto.height}", foto.width <= 1920 && foto.height <= 1080)
        e.ejecutar("left_click", j("""{"coordinate":[${foto.width / 2},${foto.height / 2}]}"""))
        val (x, y) = Regex("mover\\((\\d+),(\\d+)\\)").find(control.eventos.first())!!.destructured
        assertTrue(control.eventos.first(), Math.abs(x.toInt() - 1366) <= 2 && Math.abs(y.toInt() - 768) <= 2)
    }

    @Test fun tildesPorPortapapelesYRestaura() = runBlocking {
        escritorio().ejecutar("type", j("""{"text":"sí"}"""))
        assertEquals(listOf("í", "antes"), porta.puestos)
        assertEquals(
            listOf("tecla(73,true)", "tecla(73,false)", "tecla(ffe3,true)", "tecla(76,true)", "tecla(76,false)", "tecla(ffe3,false)"),
            control.eventos,
        )
    }

    @Test fun keyConRepeat() = runBlocking {
        escritorio().ejecutar("key", j("""{"text":"Down","repeat":3}"""))
        assertEquals(3, control.eventos.count { it == "tecla(ff54,true)" })
    }

    @Test fun teclaDesconocidaEsError() = runBlocking {
        assertTrue(escritorio().ejecutar("key", j("""{"text":"ctrl+nada"}""")).error)
    }

    @Test fun scrollAbajo() = runBlocking {
        escritorio().ejecutar("scroll", j("""{"coordinate":[10,10],"scroll_direction":"down","scroll_amount":3}"""))
        assertEquals(listOf("mover(10,10)", "rueda(0,3)"), control.eventos)
    }

    @Test fun pararSueltaLoApretado() = runBlocking {
        val e = escritorio()
        e.ejecutar("left_mouse_down", j("{}"))
        esperar = { throw CancellationException("parado") }
        try {
            e.ejecutar("hold_key", j("""{"text":"shift","duration":5}"""))
            fail("debía cancelarse")
        } catch (_: CancellationException) {
        }
        control.eventos.clear()
        e.soltarTodo()
        assertTrue(control.eventos.toString(), "boton(110,false)" in control.eventos && "tecla(ffe1,false)" in control.eventos)
    }

    @Test fun gnomeCortadoTermina() = runBlocking {
        control.cortadoPorGnome = true
        try {
            escritorio().ejecutar("left_click", j("""{"coordinate":[5,5]}"""))
            fail("debía terminar")
        } catch (e: EntornoTerminado) {
            assertEquals("Cortaste el control desde GNOME; paré.", e.message)
        }
    }

    @Test fun zoomDevuelveImagen() = runBlocking {
        val r = escritorio().ejecutar("zoom", j("""{"region":[0,0,100,100]}"""))
        assertNotNull(r.png)
        assertTrue(ImageIO.read(r.png!!.inputStream()).width > 100)
    }

    @Test fun fotoNegadaTermina() = runBlocking {
        captura = ResultadoCaptura.Negada
        try {
            escritorio().ejecutar("screenshot", j("{}"))
            fail("debía terminar")
        } catch (_: EntornoTerminado) {
        }
    }

    @Test fun posicionDelCursor() = runBlocking {
        val e = escritorio()
        e.ejecutar("mouse_move", j("""{"coordinate":[30,40]}"""))
        assertEquals("30,40", e.ejecutar("cursor_position", j("{}")).texto)
    }
}
