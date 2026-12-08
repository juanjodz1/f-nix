package com.jarvis.movil.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.movil.asistente.EventoTurno
import com.jarvis.movil.herramientas.AccionPendiente
import com.jarvis.movil.herramientas.Confirmaciones
import com.jarvis.movil.voz.DivisorFrases
import com.jarvis.movil.voz.Oido
import com.jarvis.movil.voz.ResultadoOido
import com.jarvis.movil.voz.Voz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Un mensaje de la conversación. `deJuan` = lo dijo el usuario; si no, lo dijo Jarvis. */
data class Mensaje(val deJuan: Boolean, val texto: String, val hora: String)

/**
 * Todo lo que la pantalla necesita para dibujarse. Es inmutable: cada cambio crea una copia nueva
 * (así Compose sabe exactamente cuándo redibujar).
 */
data class EstadoChat(
    val estado: String = "listo",
    val mensajes: List<Mensaje> = emptyList(),
    val escuchando: Boolean = false,
    /** Acción que espera el «sí» de Juan (se muestra como tarjeta). */
    val confirmacion: AccionPendiente? = null,
)

private const val MAX_MENSAJES = 60
private const val ESPERA_PRIMERA_ESCUCHA_MS = 8_000L
private const val ESPERA_CONFIRMACION_MS = 10_000L

/** Devuelve una copia con el mensaje añadido al final, conservando solo los últimos 60. */
fun EstadoChat.conMensaje(m: Mensaje): EstadoChat = copy(mensajes = (mensajes + m).takeLast(MAX_MENSAJES))

/**
 * El director de orquesta: oye → pide respuesta → la habla frase a frase → y vuelve a escuchar
 * unos segundos (modo conversación) por si Juan quiere seguir hablando.
 *
 * @param responder recibe lo que dijo Juan y devuelve los eventos del turno (trozos de respuesta, herramienta en uso…).
 * @param alcance solo para pruebas; en la app se usa el `viewModelScope`.
 */
class ChatViewModel(
    private val oido: Oido,
    private val voz: Voz,
    private val responder: (String) -> Flow<EventoTurno>,
    private val segundosConversacion: () -> Int,
    private val faltaModelo: () -> Boolean = { false },
    alcance: CoroutineScope? = null,
) : ViewModel() {
    private val alcance: CoroutineScope = alcance ?: viewModelScope
    private val _estado = MutableStateFlow(EstadoChat())
    val estado: StateFlow<EstadoChat> = _estado.asStateFlow()
    private var trabajo: Job? = null

    init {
        revisarModelo()
    }

    /** Pone o quita el aviso de que falta el modelo (al abrir la app y al volver de Ajustes). */
    fun revisarModelo() {
        if (trabajo?.isActive == true) return
        ponerEstado(if (faltaModelo()) AVISO_SIN_MODELO else "listo")
    }

    /** Botón del micrófono: empieza a escuchar, o lo detiene si ya estaba escuchando/hablando. */
    fun microfono() {
        if (trabajo?.isActive == true) {
            detener()
            return
        }
        trabajo = alcance.launch { conversar() }
    }

    fun enviarTexto(t: String) {
        detener()
        trabajo = alcance.launch {
            agregar(true, t)
            responderYHablar(t)
            ponerEstado("listo")
        }
    }

    fun permisoDenegado() = ponerEstado("necesito permiso de micrófono")

    /** Botón «Confirmar» de la tarjeta: ejecuta la acción aunque Jarvis esté escuchando el «sí». */
    fun confirmar() {
        val a = tomarConfirmacion() ?: return
        detener()
        trabajo = alcance.launch { ejecutar(a); ponerEstado("listo") }
    }

    /** Botón «Cancelar» de la tarjeta. */
    fun cancelar() {
        tomarConfirmacion() ?: return
        detener()
        trabajo = alcance.launch { decirYMostrar("Cancelado."); ponerEstado("listo") }
    }

    private fun detener() {
        trabajo?.cancel()
        oido.cancelar()
        voz.callar()
        _estado.update { it.copy(escuchando = false, estado = "listo", confirmacion = null) }
    }

    /** Quita la acción pendiente y la devuelve; si ya no había (otro camino la tomó), null. Así se ejecuta una sola vez. */
    private fun tomarConfirmacion(): AccionPendiente? {
        var tomada: AccionPendiente? = null
        _estado.update { tomada = it.confirmacion; it.copy(confirmacion = null) }
        return tomada
    }

    /** Lee la acción, escucha 10 s y solo la hace con un «sí» claro; cualquier otra cosa la cancela. */
    private suspend fun pedirConfirmacion(a: AccionPendiente) {
        _estado.update { it.copy(confirmacion = a) }
        decirYMostrar(a.lectura)
        _estado.update { it.copy(escuchando = true, estado = "¿confirmas?") }
        val r = oido.escuchar(ESPERA_CONFIRMACION_MS)
        _estado.update { it.copy(escuchando = false) }
        if (r is ResultadoOido.Texto) agregar(true, r.texto)
        val tomada = tomarConfirmacion() ?: return
        if (r is ResultadoOido.Texto && Confirmaciones.esSiClaro(r.texto)) ejecutar(tomada) else decirYMostrar("Cancelado.")
    }

    private suspend fun ejecutar(a: AccionPendiente) {
        ponerEstado("haciéndolo…")
        val resultado = try {
            a.ejecutar()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "No pude hacerlo: ${e.message ?: e.javaClass.simpleName}"
        }
        decirYMostrar(resultado)
    }

    private suspend fun decirYMostrar(t: String) {
        agregar(false, t)
        ponerEstado("hablando…")
        voz.decir(t)
        voz.esperarFin()
    }

    private suspend fun conversar() {
        var primera = true
        while (true) {
            _estado.update { it.copy(escuchando = true, estado = "escuchando…") }
            val espera = if (primera) ESPERA_PRIMERA_ESCUCHA_MS else segundosConversacion() * 1000L
            val r = oido.escuchar(espera)
            _estado.update { it.copy(escuchando = false) }
            when (r) {
                is ResultadoOido.Texto -> {
                    agregar(true, r.texto)
                    responderYHablar(r.texto)
                    primera = false
                }
                ResultadoOido.Silencio -> {
                    ponerEstado(if (primera) "no te escuché" else "listo")
                    return
                }
                is ResultadoOido.Error -> {
                    ponerEstado("voz: ${r.mensaje}")
                    return
                }
            }
        }
    }

    /** Pide la respuesta y la va hablando por frases mientras llega; al final la muestra completa. */
    private suspend fun responderYHablar(texto: String) {
        ponerEstado("pensando…")
        val divisor = DivisorFrases()
        val completa = StringBuilder()
        var pendiente: AccionPendiente? = null
        responder(texto).collect { ev ->
            when (ev) {
                is EventoTurno.UsandoHerramienta -> ponerEstado("usando ${ev.nombre}…")
                is EventoTurno.Fragmento -> {
                    completa.append(ev.texto)
                    divisor.agregar(ev.texto).forEach { frase ->
                        ponerEstado("hablando…")
                        voz.decir(frase)
                    }
                }
                is EventoTurno.PedirConfirmacion -> pendiente = ev.accion
                EventoTurno.Fin -> {}
            }
        }
        divisor.terminar()?.let(voz::decir)
        if (completa.isNotBlank()) agregar(false, completa.toString().trim())
        voz.esperarFin()
        pendiente?.let { pedirConfirmacion(it) }
    }

    private fun agregar(deJuan: Boolean, texto: String) =
        _estado.update { it.conMensaje(Mensaje(deJuan, texto, LocalTime.now().format(HORA))) }

    private fun ponerEstado(e: String) = _estado.update { it.copy(estado = e) }

    private companion object {
        const val AVISO_SIN_MODELO = "falta descargar el modelo (toca ⚙)"
        val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
