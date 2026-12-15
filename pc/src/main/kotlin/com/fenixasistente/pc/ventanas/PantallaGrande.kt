package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.fenixasistente.app.bolita.EstadoBolita
import com.fenixasistente.app.bolita.estadoBolita
import com.fenixasistente.app.conversacion.EstadoChat
import kotlinx.coroutines.delay
import java.awt.Rectangle
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HORA = DateTimeFormatter.ofPattern("HH:mm:ss")
private val FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-CO"))
private val HUD = Colores.fuego

/**
 * La pantalla grande (Super+J), al estilo de los videos de «Jarvis»: el orbe al centro, la hora y lo último que se
 * dijo. Un clic en el orbe = hablar. Se cierra con Esc o Super+J. Ocupa [area] (la pantalla entera).
 */
@Composable
fun VentanaGrande(
    visible: Boolean,
    area: Rectangle,
    estado: EstadoChat,
    hablar: () -> Unit,
    confirmar: () -> Unit,
    cancelar: () -> Unit,
    cerrar: () -> Unit,
) {
    Window(
        onCloseRequest = cerrar,
        visible = visible,
        state = rememberWindowState(position = WindowPosition(area.x.dp, area.y.dp), size = DpSize(area.width.dp, area.height.dp)),
        title = "Fénix (pantalla grande)",
        undecorated = true, transparent = true, alwaysOnTop = true, resizable = false,
        onPreviewKeyEvent = { if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { cerrar(); true } else false },
    ) {
        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            window.setLocation(area.x, area.y)
            window.toFront()
            enTodosLosEscritorios(window)
        }
        // Sin dibujar nada mientras está escondida: el orbe grande gasta CPU (se dibuja sin OpenGL).
        if (visible) PantallaGrande(estado, hablar, confirmar, cancelar)
    }
}

@Composable
private fun PantallaGrande(estado: EstadoChat, hablar: () -> Unit, confirmar: () -> Unit, cancelar: () -> Unit) {
    var ahora by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { ahora = LocalDateTime.now(); delay(1000) } }
    val (yo, fenix) = ultimoIntercambio(estado.mensajes)
    val forma = estadoBolita(estado)
    val etiqueta = when (forma) {
        EstadoBolita.ESCUCHANDO -> "ESCUCHANDO"
        EstadoBolita.PENSANDO -> "PENSANDO"
        EstadoBolita.HABLANDO -> "HABLANDO"
        EstadoBolita.REPOSO -> "EN LÍNEA"
    }
    Box(Modifier.fillMaxSize().background(Color(0xEB05070C))) {
        Marco()
        // Arriba a la izquierda: el nombre. Arriba a la derecha: la hora.
        Column(Modifier.align(Alignment.TopStart).padding(36.dp)) {
            Text("F É N I X", color = HUD, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text("ASISTENTE · $etiqueta", color = Colores.suave, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Column(Modifier.align(Alignment.TopEnd).padding(36.dp), horizontalAlignment = Alignment.End) {
            Text(ahora.format(HORA), color = Colores.texto, fontSize = 30.sp, fontFamily = FontFamily.Monospace)
            Text(ahora.format(FECHA), color = Colores.suave, fontSize = 13.sp)
        }
        Column(
            Modifier.align(Alignment.Center).padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(380.dp).clickable(MutableInteractionSource(), indication = null, onClick = hablar),
                contentAlignment = Alignment.Center,
            ) { Orbe(forma, PaletaBolita.FUEGO, Modifier.size(380.dp)) }
            yo?.let {
                Text("— ${it.texto}", color = Colores.suave, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 760.dp))
            }
            if (estado.confirmacion == null) fenix?.let {
                Text(it, color = Colores.texto, fontSize = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 820.dp))
            }
            estado.confirmacion?.let { c ->
                Column(
                    Modifier.widthIn(max = 620.dp).background(Colores.superficie.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(c.resumen, color = Colores.texto, fontSize = 15.sp,
                        modifier = Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Boton("Sí, hazlo", confirmar, Colores.fuego)
                        Boton("No", cancelar)
                    }
                }
            }
        }
        Text(
            "Clic en el orbe: hablar   ·   Esc o Super+J: cerrar", color = Colores.suave.copy(alpha = 0.7f), fontSize = 12.sp,
            fontFamily = FontFamily.Monospace, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
        )
    }
}

/** Esquinas y líneas finas de «HUD» alrededor de la pantalla. */
@Composable
private fun Marco() {
    Canvas(Modifier.fillMaxSize().padding(16.dp)) {
        val l = 46.dp.toPx()
        val g = 2.dp.toPx()
        val c = HUD.copy(alpha = 0.7f)
        val w = size.width
        val h = size.height
        listOf(
            Offset(0f, 0f) to Offset(l, 0f), Offset(0f, 0f) to Offset(0f, l),
            Offset(w, 0f) to Offset(w - l, 0f), Offset(w, 0f) to Offset(w, l),
            Offset(0f, h) to Offset(l, h), Offset(0f, h) to Offset(0f, h - l),
            Offset(w, h) to Offset(w - l, h), Offset(w, h) to Offset(w, h - l),
        ).forEach { (a, b) -> drawLine(c, a, b, g) }
        val tenue = HUD.copy(alpha = 0.15f)
        drawLine(tenue, Offset(l * 2, 0f), Offset(w - l * 2, 0f), 1f)
        drawLine(tenue, Offset(l * 2, h), Offset(w - l * 2, h), 1f)
    }
}
