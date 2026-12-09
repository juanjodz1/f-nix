// PRUEBA DESECHABLE: ¿puede la bolita de Fénix flotar en una esquina, siempre encima, en GNOME con Wayland?
// No es la app de Fénix. Segunda versión: arrastre manual, globo en ventana aparte y «en todos los escritorios».

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.platform.unix.X11
import kotlinx.coroutines.delay
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Toolkit

private val FONDO = Color(0xFF0F1620)
private val BORDE = Color(0xFF24324A)
private val TEXTO = Color(0xFFE6EDF5)
private val SUAVE = Color(0xFF8FA0B5)
private val FUEGO = Color(0xFFFF7A1A)

private const val MARGEN = 24
private const val LADO_BOLITA = 96
private const val ANCHO_GLOBO = 340
private const val ALTO_GLOBO = 140
private const val SEPARACION = 8

fun main() {
    println("=== Prueba de la bolita flotante de Fénix (versión 2) ===")
    println("Sesión: ${System.getenv("XDG_SESSION_TYPE")} · Escritorio: ${System.getenv("XDG_CURRENT_DESKTOP")}")
    println("Java: ${System.getProperty("java.version")} · Toolkit: ${Toolkit.getDefaultToolkit().javaClass.simpleName}")
    println("Dibujo: ${System.getProperty("skiko.renderApi") ?: "(por defecto)"}")
    println("Para cerrar: clic en la bolita → «Cerrar prueba», o Ctrl+C aquí.")

    application {
        val pantalla = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        var abierto by remember { mutableStateOf(false) }
        // Esquina superior izquierda de la bolita, en píxeles de pantalla. El globo la sigue.
        var posBolita by remember {
            mutableStateOf(Point(pantalla.x + pantalla.width - LADO_BOLITA - MARGEN, pantalla.y + pantalla.height - LADO_BOLITA - MARGEN))
        }

        // Ventana 1: la bolita. Tamaño fijo; nunca se agranda ni se achica.
        Window(
            onCloseRequest = ::exitApplication,
            state = rememberWindowState(
                position = WindowPosition(posBolita.x.dp, posBolita.y.dp),
                size = DpSize(LADO_BOLITA.dp, LADO_BOLITA.dp),
            ),
            title = "Fénix (prueba)",
            undecorated = true, transparent = true, alwaysOnTop = true, resizable = false,
        ) {
            LaunchedEffect(Unit) {
                delay(500) // que GNOME ya la haya mostrado
                posBolita = window.location
                println("Bolita creada · siempre encima: ${window.isAlwaysOnTop} · posición: ${window.location}")
                println("Todos los escritorios (bolita): ${enTodosLosEscritorios(window)}")
            }
            var inicioPuntero by remember { mutableStateOf(Point()) }
            var inicioVentana by remember { mutableStateOf(Point()) }
            Box(
                Modifier.fillMaxSize()
                    // Arrastre manual: usamos la posición absoluta del puntero, no la relativa a la ventana,
                    // porque la ventana se mueve mientras arrastras.
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                inicioPuntero = MouseInfo.getPointerInfo().location
                                inicioVentana = window.location
                            },
                            onDragEnd = { posBolita = window.location; println("Arrastre terminado en ${window.location}") },
                        ) { cambio, _ ->
                            cambio.consume()
                            val p = MouseInfo.getPointerInfo().location
                            window.setLocation(inicioVentana.x + p.x - inicioPuntero.x, inicioVentana.y + p.y - inicioPuntero.y)
                            posBolita = window.location
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { abierto = !abierto; println("Clic en la bolita → globo ${if (abierto) "abierto" else "cerrado"}") }
                    },
                contentAlignment = Alignment.Center,
            ) { Orbe(Modifier.size(72.dp)) }
        }

        // Ventana 2: el globo. Aparece y desaparece; se coloca encima de la bolita, alineado a su derecha.
        Window(
            onCloseRequest = { abierto = false },
            visible = abierto,
            state = rememberWindowState(size = DpSize(ANCHO_GLOBO.dp, ALTO_GLOBO.dp)),
            title = "Fénix (globo)",
            undecorated = true, transparent = true, alwaysOnTop = true, resizable = false,
        ) {
            var pegado by remember { mutableStateOf(false) }
            LaunchedEffect(posBolita, abierto) {
                if (!abierto) return@LaunchedEffect
                val x = posBolita.x + LADO_BOLITA - window.width
                val y = posBolita.y - window.height - SEPARACION
                window.setLocation(maxOf(pantalla.x, x), maxOf(pantalla.y, y))
                if (!pegado) {
                    pegado = true
                    delay(300)
                    println("Todos los escritorios (globo): ${enTodosLosEscritorios(window)}")
                }
            }
            Globo(
                cerrarGlobo = { println("Clic en «Ocultar globo»"); abierto = false },
                salir = { println("Clic en «Cerrar prueba»"); exitApplication() },
            )
        }
    }
}

/**
 * Le pide al gestor de ventanas (vía X11, porque la ventana corre en XWayland) que la ventana
 * esté en todos los escritorios: lo mismo que «Siempre en el área de trabajo visible» del menú de GNOME.
 */
private fun enTodosLosEscritorios(ventana: java.awt.Window): String = try {
    val x = X11.INSTANCE
    val d = x.XOpenDisplay(null) ?: error("no hay conexión X11")
    try {
        val id = Native.getWindowID(ventana)
        val raiz = x.XDefaultRootWindow(d)
        fun mensaje(tipo: String, vararg datos: Long) {
            val ev = X11.XEvent()
            ev.type = X11.ClientMessage
            ev.setType(X11.XClientMessageEvent::class.java)
            val cm = ev.xclient
            cm.type = X11.ClientMessage
            cm.send_event = 1
            cm.display = d
            cm.window = X11.Window(id)
            cm.message_type = x.XInternAtom(d, tipo, false)
            cm.format = 32
            cm.data.setType(Array<NativeLong>::class.java)
            datos.forEachIndexed { i, v -> cm.data.l[i] = NativeLong(v) }
            ev.write()
            x.XSendEvent(d, raiz, 0, NativeLong((X11.SubstructureRedirectMask or X11.SubstructureNotifyMask).toLong()), ev)
        }
        // _NET_WM_STATE: añadir (1) STICKY; fuente = aplicación normal (1).
        mensaje("_NET_WM_STATE", 1, x.XInternAtom(d, "_NET_WM_STATE_STICKY", false).toLong(), 0, 1)
        // _NET_WM_DESKTOP = 0xFFFFFFFF significa «todos los escritorios».
        mensaje("_NET_WM_DESKTOP", 0xFFFFFFFFL, 1)
        x.XFlush(d)
        "pedido enviado (ventana X11 0x${id.toString(16)})"
    } finally {
        x.XCloseDisplay(d)
    }
} catch (e: Throwable) {
    "FALLÓ: ${e.javaClass.simpleName}: ${e.message}"
}

@Composable
private fun Globo(cerrarGlobo: () -> Unit, salir: () -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .background(FONDO, RoundedCornerShape(14.dp))
            .border(1.dp, BORDE, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Fénix (prueba 2)", color = TEXTO, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "Prueba: arrástrame (yo te sigo), cambia de escritorio, y usa «Ocultar globo». " +
                "Un clic en la bolita también me abre y me cierra.",
            color = SUAVE, fontSize = 13.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Ocultar globo", color = FUEGO, fontSize = 13.sp, modifier = Modifier.clickable { cerrarGlobo() })
            Text("Cerrar prueba", color = FUEGO, fontSize = 13.sp, modifier = Modifier.clickable { salir() })
        }
    }
}

/** Bolita de fuego como la del celular: núcleo claro, halo naranja, anillo que gira y latido suave. */
@Composable
private fun Orbe(modifier: Modifier) {
    val t = rememberInfiniteTransition()
    val giro by t.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)))
    val latido by t.animateFloat(0.94f, 1.04f, infiniteRepeatable(tween(1500), RepeatMode.Reverse))
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 * latido
        drawCircle(
            Brush.radialGradient(
                0f to Color(255, 240, 200), 0.3f to Color(255, 176, 64), 0.62f to Color(224, 86, 15),
                1f to Color(190, 60, 10, 0), center = c, radius = r,
            ),
            radius = r, center = c,
        )
        rotate(giro, c) {
            drawArc(
                Brush.sweepGradient(listOf(Color(255, 120, 30), Color(255, 220, 120), Color(255, 120, 30)), c),
                startAngle = 0f, sweepAngle = 300f, useCenter = false,
                topLeft = Offset(c.x - r * 0.92f, c.y - r * 0.92f), size = Size(r * 1.84f, r * 1.84f),
                style = Stroke(width = r * 0.07f),
            )
        }
    }
}
