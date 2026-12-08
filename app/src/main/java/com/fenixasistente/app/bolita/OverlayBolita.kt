package com.fenixasistente.app.bolita

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.fenixasistente.app.MainActivity
import com.fenixasistente.app.conversacion.Conversador
import kotlinx.coroutines.flow.StateFlow

/** Compose necesita un «dueño» de ciclo de vida para dibujar fuera de una Activity. */
private class DuenoVentana : LifecycleOwner, SavedStateRegistryOwner {
    private val registro = LifecycleRegistry(this)
    private val estadoGuardado = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registro
    override val savedStateRegistry: SavedStateRegistry get() = estadoGuardado.savedStateRegistry

    fun crear() {
        estadoGuardado.performRestore(null)
        registro.currentState = Lifecycle.State.RESUMED
    }

    fun destruir() { registro.currentState = Lifecycle.State.DESTROYED }
}

/**
 * La bolita encima de otras apps (necesita el permiso «Mostrar sobre otras apps»).
 * Tocarla abre el chat; arrastrarla hacia abajo calla a Fénix y la cierra. Nunca toma el teclado.
 */
class OverlayBolita(
    private val context: Context,
    private val conversador: Conversador,
    private val paleta: StateFlow<PaletaBolita>,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var vista: ComposeView? = null
    private var dueno: DuenoVentana? = null

    val visible: Boolean get() = vista != null

    fun mostrar() {
        if (vista != null) return
        val d = DuenoVentana().also { it.crear(); dueno = it }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(d)
            setViewTreeSavedStateRegistryOwner(d)
            setContent { Contenido() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (80 * context.resources.displayMetrics.density).toInt()
        }
        runCatching { wm.addView(v, params); vista = v }.onFailure { d.destruir(); dueno = null }
    }

    fun ocultar() {
        vista?.let { runCatching { wm.removeView(it) } }
        vista = null
        dueno?.destruir()
        dueno = null
    }

    private fun abrirChat() {
        ocultar()
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    @androidx.compose.runtime.Composable
    private fun Contenido() {
        val estado by conversador.estado.collectAsStateWithLifecycle()
        val colores by paleta.collectAsStateWithLifecycle()
        val umbralPx = 48 * context.resources.displayMetrics.density
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Orbe(
                estadoBolita(estado),
                colores,
                Modifier.size(96.dp)
                    .semantics { contentDescription = "Fénix. Toca para abrir el chat; desliza hacia abajo para cerrar." }
                    .pointerInput(Unit) { detectTapGestures(onTap = { abrirChat() }) }
                    .pointerInput(Unit) {
                        var arrastre = 0f
                        detectVerticalDragGestures(
                            onDragStart = { arrastre = 0f },
                            onDragEnd = { if (arrastre > umbralPx) { conversador.callar(); ocultar() } },
                        ) { _, dy -> arrastre += dy }
                    },
            )
            val etiqueta = etiquetaBolita(estado)
            if (etiqueta.isNotEmpty()) {
                Text(
                    etiqueta, color = Color(0xFFBFEFF5), fontSize = 13.sp, textAlign = TextAlign.Center,
                    style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)),
                    modifier = Modifier.widthIn(max = 260.dp),
                )
            }
        }
    }
}
