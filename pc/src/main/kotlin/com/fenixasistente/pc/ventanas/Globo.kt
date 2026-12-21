package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.fenixasistente.app.bolita.etiquetaBolita
import com.fenixasistente.app.conversacion.EstadoChat
import com.fenixasistente.app.conversacion.Mensaje
import java.awt.Dimension
import java.awt.Point

val TAMANO_GLOBO = Dimension(360, 480)
private val FORMA = RoundedCornerShape(16.dp)

/**
 * Ventana del globo: se muestra y oculta (nunca cambia de tamaño: GNOME no lo respeta en ventanas sin bordes).
 * Se coloca en [posicion] cada vez que cambia; al aparecer pone el cursor en la caja de texto.
 */
@Composable
fun VentanaGlobo(visible: Boolean, posicion: Point, cerrar: () -> Unit, contenido: @Composable () -> Unit) {
    Window(
        onCloseRequest = cerrar,
        visible = visible,
        state = rememberWindowState(size = DpSize(TAMANO_GLOBO.width.dp, TAMANO_GLOBO.height.dp)),
        title = "Fénix (conversación)",
        undecorated = true, transparent = true, alwaysOnTop = true, resizable = false,
        onPreviewKeyEvent = { if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { cerrar(); true } else false },
    ) {
        var pegado by remember { mutableStateOf(false) }
        LaunchedEffect(posicion, visible) {
            if (!visible) return@LaunchedEffect
            window.setLocation(posicion.x, posicion.y)
            window.toFront()
            // Cada vez que aparece: al esconderse, GNOME le quita «en todos los escritorios».
            val r = enTodosLosEscritorios(window)
            if (!pegado) { pegado = true; println("Todos los escritorios (globo): $r") }
        }
        contenido()
    }
}

/**
 * El chat: historial, tarjeta de confirmación y caja de texto (Enter envía, Mayús+Enter salta de línea).
 * [extra] va entre el historial y la caja (p. ej. el botón de descargar el modelo).
 */
const val TEXTO_MIRANDO = "👁 Mirando tu pantalla"

@Composable
fun Globo(
    estado: EstadoChat,
    enviar: (String) -> Unit,
    confirmar: () -> Unit,
    cancelar: () -> Unit,
    cerrar: () -> Unit,
    abrirAjustes: (() -> Unit)? = null,
    /** Botón 🎤: escuchar (o cortar si ya escucha o habla). null = sin botón. */
    microfono: (() -> Unit)? = null,
    /** Modo pantalla activo: cada mensaje vuelve a mirar. [dejarDeMirar] lo apaga (la ✕ de la cinta). */
    mirando: Boolean = false,
    dejarDeMirar: () -> Unit = {},
    /** Texto que va en la línea de estado junto a «escuchando…» (p. ej. el paso de una mejora). null = nada. */
    nota: String? = null,
    extra: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().background(Colores.fondo, FORMA).border(1.dp, Colores.borde, FORMA).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fénix", color = Colores.texto, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            val etiqueta = listOfNotNull(
                etiquetaBolita(estado).ifEmpty { estado.estado.takeIf { it != "listo" && avisoVoz(it) == null }.orEmpty() }.ifEmpty { null },
                nota,
            ).joinToString(" · ")
            Text("  $etiqueta", color = Colores.suave, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
            if (abrirAjustes != null) Boton("⚙", abrirAjustes)
            Boton("✕", cerrar)
        }
        if (mirando) {
            Row(
                Modifier.fillMaxWidth().background(Colores.variante, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(TEXTO_MIRANDO, color = Colores.texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Boton("✕", dejarDeMirar)
            }
        }
        val lista = rememberLazyListState()
        LaunchedEffect(estado.mensajes.size, estado.mensajes.lastOrNull()?.texto?.length) {
            if (estado.mensajes.isNotEmpty()) lista.scrollToItem(estado.mensajes.lastIndex)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lista, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (estado.mensajes.isEmpty()) item {
                Text("Escríbeme o toca 🎤: «sube el volumen», «abre Firefox», «¿qué suena?»…", color = Colores.suave, fontSize = 13.sp)
            }
            items(estado.mensajes) { Burbuja(it) }
        }
        estado.confirmacion?.let { c ->
            Column(
                Modifier.fillMaxWidth().background(Colores.variante, RoundedCornerShape(12.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // El plan de una limpieza puede tener 16 líneas: la tarjeta se desplaza en vez de tapar el globo.
                Text(
                    c.resumen, color = Colores.texto, fontSize = 14.sp,
                    modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Boton("Sí, hazlo", confirmar, Colores.fuego)
                    Boton("No", cancelar)
                }
            }
        }
        // Un fallo de voz trae instrucciones («corre fish …»): va entero, no en la etiqueta de una línea.
        avisoVoz(estado.estado)?.let { Text(it, color = Colores.suave, fontSize = 12.sp) }
        extra()
        CajaTexto(enviar, microfono, estado.escuchando)
    }
}

/** El mensaje de un fallo de voz del Conversador («voz: …»), o null si el estado es otro. */
fun avisoVoz(estado: String): String? = estado.removePrefix("voz: ").takeIf { it != estado }

@Composable
private fun Burbuja(m: Mensaje) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.delUsuario) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            m.texto, color = Colores.texto, fontSize = 14.sp,
            modifier = Modifier.widthIn(max = 280.dp)
                .background(if (m.delUsuario) Colores.variante else Colores.superficie, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun CajaTexto(enviar: (String) -> Unit, microfono: (() -> Unit)?, escuchando: Boolean) {
    var texto by remember { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    fun mandar() { val t = texto.trim(); if (t.isNotEmpty()) { enviar(t); texto = "" } }
    Row(
        Modifier.fillMaxWidth().background(Colores.superficie, RoundedCornerShape(12.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (texto.isEmpty()) Text("Escríbele a Fénix…", color = Colores.suave, fontSize = 14.sp)
            BasicTextField(
                texto, { texto = it },
                textStyle = TextStyle(color = Colores.texto, fontSize = 14.sp),
                cursorBrush = SolidColor(Colores.primario),
                modifier = Modifier.fillMaxWidth().focusRequester(foco).onPreviewKeyEvent {
                    if (it.key == Key.Enter && it.type == KeyEventType.KeyDown && !it.isShiftPressed) { mandar(); true } else false
                },
            )
        }
        Spacer(Modifier.padding(4.dp))
        if (microfono != null) Boton("🎤", microfono, if (escuchando) Colores.fuego else Colores.suave)
        Boton("➤", ::mandar, Colores.primario)
    }
}

@Composable
fun Boton(texto: String, alPulsar: () -> Unit, color: androidx.compose.ui.graphics.Color = Colores.suave) {
    Text(
        texto, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clickable(onClick = alPulsar).padding(horizontal = 6.dp, vertical = 4.dp),
    )
}
