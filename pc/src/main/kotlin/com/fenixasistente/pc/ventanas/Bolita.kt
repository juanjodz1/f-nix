package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.fenixasistente.app.bolita.EstadoBolita
import kotlinx.coroutines.delay
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle

const val LADO_BOLITA = 96

/**
 * Ventana de la bolita: tamaño fijo, sin bordes, transparente, siempre encima y en todos los escritorios.
 * Se arrastra con el ratón; un clic llama a [alTocar]. [alMover] recibe su rectángulo en pantalla cada vez que cambia.
 * No toma el foco: aparecer no le quita el teclado a la ventana en la que estás.
 */
@Composable
fun VentanaBolita(
    inicio: Point,
    estado: EstadoBolita,
    alTocar: () -> Unit,
    alMover: (Rectangle) -> Unit,
    alCerrar: () -> Unit,
    visible: Boolean = true,
) {
    Window(
        onCloseRequest = alCerrar,
        visible = visible,
        state = rememberWindowState(
            position = WindowPosition(inicio.x.dp, inicio.y.dp),
            size = DpSize(LADO_BOLITA.dp, LADO_BOLITA.dp),
        ),
        title = "Fénix",
        undecorated = true, transparent = true, alwaysOnTop = true, resizable = false, focusable = false,
    ) {
        var pegada by remember { mutableStateOf(false) }
        // Al aparecer (también al volver después de la foto de pantalla): esconder una ventana le quita
        // «en todos los escritorios» en GNOME, así que se vuelve a pedir.
        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            delay(500) // que GNOME ya la haya mostrado
            alMover(window.bounds)
            val r = enTodosLosEscritorios(window)
            if (!pegada) { pegada = true; println("Todos los escritorios (bolita): $r") }
        }
        var inicioPuntero by remember { mutableStateOf(Point()) }
        var inicioVentana by remember { mutableStateOf(Point()) }
        Box(
            Modifier.fillMaxSize()
                // Posición absoluta del puntero, no la relativa: la ventana se mueve mientras arrastras.
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            inicioPuntero = MouseInfo.getPointerInfo().location
                            inicioVentana = window.location
                        },
                        onDragEnd = { alMover(window.bounds) },
                    ) { cambio, _ ->
                        cambio.consume()
                        val p = MouseInfo.getPointerInfo().location
                        window.setLocation(inicioVentana.x + p.x - inicioPuntero.x, inicioVentana.y + p.y - inicioPuntero.y)
                        alMover(window.bounds)
                    }
                }
                .pointerInput(Unit) { detectTapGestures { alTocar() } },
            contentAlignment = Alignment.Center,
        ) { Orbe(estado, PaletaBolita.FUEGO, Modifier.size(88.dp)) }
    }
}
