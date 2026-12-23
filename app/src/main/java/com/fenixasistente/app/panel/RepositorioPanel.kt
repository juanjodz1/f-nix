package com.fenixasistente.app.panel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Por qué lo que se muestra no es el panel de hoy recién traído. */
enum class Motivo {
    /** Gmail sí contestó, pero el borrador es de otro día (la tarea de la mañana no corrió). */
    DE_OTRO_DIA,
    /** No hubo conexión con Gmail. */
    SIN_RED,
    /** Gmail no aceptó la contraseña de aplicación. */
    CLAVE_RECHAZADA,
    /** No está el borrador FENIX-PANEL, o no se entiende. */
    SIN_BORRADOR,
}

sealed interface EstadoPanel {
    data class Hoy(val panel: Panel) : EstadoPanel
    data class Viejo(val panel: Panel, val motivo: Motivo) : EstadoPanel
    /** Función apagada: no se intenta nada. */
    data object SinCuenta : EstadoPanel
    data class Nada(val motivo: Motivo) : EstadoPanel
}

/**
 * Trae el panel de Gmail y guarda la última copia buena. Se usa al abrir la pantalla, al tocar «Actualizar» y al
 * preguntar por voz; no hay tareas en segundo plano.
 */
class RepositorioPanel(
    private val cuenta: () -> CuentaCorreo?,
    private val buzon: BuzonPanel,
    private val copia: CopiaPanelMovil,
    private val hoy: () -> LocalDate = LocalDate::now,
) {
    private val _estado = MutableStateFlow<EstadoPanel?>(null)
    /** Sube con cada [olvidar]: una lectura que empezó antes no puede volver a escribir la copia. */
    private val generacion = java.util.concurrent.atomic.AtomicInteger()
    private val cerrojo = Any()
    /** Lo último que se supo (null = todavía nada). */
    val estado: StateFlow<EstadoPanel?> = _estado.asStateFlow()

    /** Hay cuenta guardada (la función está encendida). No se conecta. */
    fun cuentaActiva(): Boolean = cuenta() != null

    /** Solo la copia guardada, sin conectarse: para mostrar algo al instante. */
    fun guardada(): EstadoPanel {
        if (cuenta() == null) return EstadoPanel.SinCuenta.also { _estado.value = it }
        val p = copia.leer() ?: return EstadoPanel.Nada(Motivo.SIN_BORRADOR)
        return clasificar(p, Motivo.DE_OTRO_DIA).also { _estado.value = it }
    }

    suspend fun actualizar(): EstadoPanel = withContext(Dispatchers.IO) {
        val gen = generacion.get()
        val c = cuenta() ?: return@withContext EstadoPanel.SinCuenta.also { _estado.value = it }
        var motivo = Motivo.DE_OTRO_DIA
        val texto = try {
            buzon.leer(c)
        } catch (e: CancellationException) {
            throw e
        } catch (_: ClaveRechazada) {
            motivo = Motivo.CLAVE_RECHAZADA; null
        } catch (_: Exception) {
            // Nunca se guarda ni se muestra el texto del error: podría llevar datos de la cuenta.
            motivo = Motivo.SIN_RED; null
        }
        val nuevo = texto?.let(::leerPanel)
        if (texto != null && nuevo == null) motivo = Motivo.SIN_BORRADOR
        if (texto == null && motivo == Motivo.DE_OTRO_DIA) motivo = Motivo.SIN_BORRADOR
        synchronized(cerrojo) {
            // Si mientras tanto se quitó la cuenta, no se guarda ni se muestra nada.
            if (generacion.get() != gen || cuenta() == null) return@withContext EstadoPanel.SinCuenta.also { _estado.value = it }
            if (nuevo != null) runCatching { copia.guardar(texto) }
            val p = nuevo ?: copia.leer()
            (if (p == null) EstadoPanel.Nada(motivo) else clasificar(p, motivo)).also { _estado.value = it }
        }
    }

    /** Al quitar la cuenta: se borra la copia (son datos personales). */
    fun olvidar() = synchronized(cerrojo) {
        generacion.incrementAndGet()
        copia.borrar()
        _estado.value = EstadoPanel.SinCuenta
    }

    private fun clasificar(p: Panel, motivo: Motivo) = if (p.fecha == hoy()) EstadoPanel.Hoy(p) else EstadoPanel.Viejo(p, motivo)
}
