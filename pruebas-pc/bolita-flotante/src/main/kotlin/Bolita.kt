// PRUEBA DESECHABLE: ¿puede la bolita de Fénix flotar en una esquina, siempre encima, en GNOME con Wayland?
// No es la app de Fénix. Solo comprueba: transparencia, «siempre encima», posición, arrastre y cambio de tamaño.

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.GraphicsEnvironment
import java.awt.Toolkit

private val FONDO = Color(0xFF0F1620)
private val BORDE = Color(0xFF24324A)
private val TEXTO = Color(0xFFE6EDF5)
private val SUAVE = Color(0xFF8FA0B5)
private val FUEGO = Color(0xFFFF7A1A)

private const val MARGEN = 24
private const val LADO_BOLITA = 96
private const val ANCHO_GLOBO = 340
private const val ALTO_GLOBO = 300

fun main() {
    println("=== Prueba de la bolita flotante de Fénix ===")
    println("Sesión: ${System.getenv("XDG_SESSION_TYPE")} · Escritorio: ${System.getenv("XDG_CURRENT_DESKTOP")}")
    println("Java: ${System.getProperty("java.version")} · Toolkit: ${Toolkit.getDefaultToolkit().javaClass.simpleName}")
    println("DISPLAY=${System.getenv("DISPLAY")} WAYLAND_DISPLAY=${System.getenv("WAYLAND_DISPLAY")}")
    println("Siempre encima soportado: ${Toolkit.getDefaultToolkit().isAlwaysOnTopSupported}")
    println("Para cerrar: clic en la bolita → «Cerrar prueba», o Ctrl+C aquí.")

    application {
        val pantalla = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        var abierto by remember { mutableStateOf(false) }
        val ancho = if (abierto) ANCHO_GLOBO else LADO_BOLITA
        val alto = if (abierto) ALTO_GLOBO else LADO_BOLITA
        val estado = rememberWindowState(
            placement = WindowPlacement.Floating,
            position = WindowPosition(
                (pantalla.x + pantalla.width - LADO_BOLITA - MARGEN).dp,
                (pantalla.y + pantalla.height - LADO_BOLITA - MARGEN).dp,
            ),
            size = androidx.compose.ui.unit.DpSize(LADO_BOLITA.dp, LADO_BOLITA.dp),
        )
        // Al abrir o cerrar el globo, la ventana crece hacia arriba y a la izquierda: la bolita no se mueve.
        LaunchedEffect(abierto) {
            val p = estado.position
            if (p is WindowPosition.Absolute) {
                val dx = (ancho - estado.size.width.value.toInt())
                val dy = (alto - estado.size.height.value.toInt())
                estado.position = WindowPosition(p.x - dx.dp, p.y - dy.dp)
            }
            estado.size = androidx.compose.ui.unit.DpSize(ancho.dp, alto.dp)
        }
        Window(
            onCloseRequest = ::exitApplication,
            state = estado,
            title = "Fénix (prueba)",
            undecorated = true,
            transparent = true,
            alwaysOnTop = true,
            resizable = false,
            focusable = true,
        ) {
            LaunchedEffect(Unit) {
                println("Ventana creada · siempre encima: ${window.isAlwaysOnTop} · posición: ${window.location}")
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (abierto) Globo(cerrarGlobo = { abierto = false }, salir = ::exitApplication)
                    // Arrastrar la bolita mueve la ventana; un clic abre o cierra el globo.
                    WindowDraggableArea {
                        Box(Modifier.size(LADO_BOLITA.dp).clickable { abierto = !abierto }, contentAlignment = Alignment.Center) {
                            Orbe(Modifier.size(72.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Globo(cerrarGlobo: () -> Unit, salir: () -> Unit) {
    Column(
        Modifier.width(ANCHO_GLOBO.dp - 12.dp)
            .background(FONDO, RoundedCornerShape(14.dp))
            .border(1.dp, BORDE, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Fénix (prueba)", color = TEXTO, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "Si me ves encima de las otras ventanas, en la esquina y con el fondo transparente, la opción C funciona. " +
                "Prueba: abrir otras ventanas, cambiar de escritorio, un video en pantalla completa y arrastrarme.",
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
