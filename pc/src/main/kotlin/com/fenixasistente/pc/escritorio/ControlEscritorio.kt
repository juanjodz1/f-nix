package com.fenixasistente.pc.escritorio

import com.fenixasistente.pc.navegador.Paso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Lo que se ve y se oye mientras Fénix controla el PC: en Main de verdad, falso en pruebas. */
interface Escena {
    /** Muestra la barra (o cambia su número de paso). */
    fun mostrarBarra(paso: Int)
    fun ocultarBarra()
    /** Esconde (o vuelve a mostrar) la bolita, el globo y la pantalla grande. */
    fun esconderFenix(si: Boolean)
    /** Enciende o apaga el detector de «Fénix, para». */
    fun escucharPara(si: Boolean)
}

/**
 * Una sola sesión de escritorio a la vez: la abre (con el permiso de GNOME), muestra la barra y escucha «Fénix,
 * para»; [parar] (voz o clic en la barra) cancela lo que esté corriendo; [cerrar] lo deja todo como estaba.
 */
class ControlEscritorio(private val escena: Escena) {
    @Volatile private var control: Control? = null
    @Volatile private var trabajo: Job? = null
    @Volatile private var paradoPendiente = false
    @Volatile private var paso = 0

    val abierto: Boolean get() = control != null

    suspend fun abrir(c: Control): AperturaControl {
        val a = c.abrir()
        if (a == AperturaControl.Lista) {
            control = c
            paso = 0
            paradoPendiente = false
            escena.esconderFenix(true)
            escena.mostrarBarra(0)
            escena.escucharPara(true)
        }
        return a
    }

    /** Una acción más: sube el número de la barra. */
    fun accion() {
        if (control != null) escena.mostrarBarra(++paso)
    }

    /**
     * Corre [bloque] como hijo cancelable. Si Juan lo para (o ya lo había parado mientras se le preguntaba algo),
     * devuelve null; si se cancela quien llama, la cancelación sigue hacia arriba.
     */
    suspend fun correr(bloque: suspend () -> Paso): Paso? = coroutineScope {
        if (paradoPendiente) return@coroutineScope null
        val d = async { bloque() }
        trabajo = d
        try {
            d.await()
        } catch (e: CancellationException) {
            if (!isActive) throw e
            null
        } finally {
            trabajo = null
        }
    }

    /** Desde la voz o la barra. Sin nada corriendo (esperando un «sí»), corta lo siguiente que se corra. */
    fun parar() {
        val t = trabajo
        if (t != null) t.cancel() else paradoPendiente = true
    }

    fun pausarEscucha() { if (control != null) escena.escucharPara(false) }
    fun reanudarEscucha() { if (control != null) escena.escucharPara(true) }

    /** Suelta lo apretado, cierra la sesión de GNOME y devuelve la pantalla a Juan. Idempotente. */
    suspend fun cerrar(soltar: suspend () -> Unit) = withContext(NonCancellable) {
        val c = control ?: return@withContext
        control = null
        runCatching { soltar() }
        runCatching { c.cerrar() }
        escena.ocultarBarra()
        escena.esconderFenix(false)
        escena.escucharPara(false)
        paso = 0
        paradoPendiente = false
    }

    /** Al salir de Fénix: cierra la sesión sin esperar (GNOME suelta lo apretado al cerrarla). */
    fun cerrarAlSalir() {
        val c = control ?: return
        control = null
        runCatching { c.cerrar() }
    }
}
