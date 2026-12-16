package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.fenixasistente.app.idioma.Idioma
import java.awt.Rectangle

private const val ANCHO_BARRA = 520
private const val ALTO_BARRA = 30
/** Debajo del panel superior de GNOME. */
private const val Y_BARRA = 36

/** Dónde va la barra: centrada arriba, debajo del panel de GNOME. */
fun rectBarra(anchoPantalla: Int): Rectangle = Rectangle((anchoPantalla - ANCHO_BARRA) / 2, Y_BARRA, ANCHO_BARRA, ALTO_BARRA)

fun textoBarra(paso: Int, idioma: Idioma): String = when (idioma) {
    Idioma.ES -> "🔥 Fénix está usando el PC · paso $paso · di «Fénix, para»"
    Idioma.IT -> "🔥 Fénix sta usando il PC · passo $paso · di' «Fénix, para»"
    Idioma.FR -> "🔥 Fénix utilise le PC · étape $paso · dis «Fénix, para»"
    Idioma.EN -> "🔥 Fénix is using the PC · step $paso · say «Fénix, para»"
}

/**
 * Mientras Fénix maneja el PC: una franja arriba que dice en qué paso va. Un clic la para (igual que «Fénix, para»).
 * No toma el foco, para no robarle el teclado a la ventana en la que Fénix escribe.
 */
@Composable
fun VentanaBarra(visible: Boolean, paso: Int, idioma: Idioma, area: Rectangle, alTocar: () -> Unit) {
    Window(
        onCloseRequest = alTocar,
        visible = visible,
        state = rememberWindowState(
            size = DpSize(area.width.dp, area.height.dp),
            position = WindowPosition(area.x.dp, area.y.dp),
        ),
        title = "Fénix (escritorio)",
        undecorated = true, transparent = true, alwaysOnTop = true, resizable = false, focusable = false,
    ) {
        LaunchedEffect(visible, area) {
            if (!visible) return@LaunchedEffect
            window.setLocation(area.x, area.y)
            enTodosLosEscritorios(window)
        }
        Box(
            Modifier.fillMaxSize().background(Color(0xE6202020), RoundedCornerShape(15.dp)).clickable(onClick = alTocar),
            contentAlignment = Alignment.Center,
        ) {
            Text(textoBarra(paso, idioma), color = Color(0xFFFFB347), fontSize = 13.sp, maxLines = 1)
        }
    }
}
