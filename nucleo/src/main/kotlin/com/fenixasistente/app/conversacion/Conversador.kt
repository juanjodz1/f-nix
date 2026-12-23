package com.fenixasistente.app.conversacion

import com.fenixasistente.app.idioma.DetectorTexto
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.ReglaIdioma

import com.fenixasistente.app.asistente.EventoTurno
import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Confirmaciones
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.voz.DivisorFrases
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.app.voz.Voz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Un mensaje de la conversación. `delUsuario` = lo dijo el usuario; si no, lo dijo Fénix. */
data class Mensaje(val delUsuario: Boolean, val texto: String, val hora: String)

/**
 * Todo lo que la pantalla necesita para dibujarse. Es inmutable: cada cambio crea una copia nueva
 * (así Compose sabe exactamente cuándo redibujar).
 */
data class EstadoChat(
    val estado: String = "listo",
    val mensajes: List<Mensaje> = emptyList(),
    val escuchando: Boolean = false,
    /** Acción que espera el «sí» del usuario (se muestra como tarjeta). */
    val confirmacion: AccionPendiente? = null,
)

private const val MAX_MENSAJES = 60
private const val ESPERA_PRIMERA_ESCUCHA_MS = 8_000L
private const val ESPERA_CONFIRMACION_MS = 10_000L
/** Tiempo para cancelar una acción con aviso: cualquier palabra oída la para. */
private const val ESPERA_CANCELAR_MS = 10_000L
/**
 * Un silencio que llega antes de `ESPERA_CANCELAR_MS - MARGEN_SILENCIO_MS` no es silencio de verdad: el oído del PC
 * devuelve Silencio al filtrar «gracias», «música» o una transcripción vacía. Algo se oyó, así que se cancela.
 */
private const val MARGEN_SILENCIO_MS = 500L

/** Cuántas veces se activó «Fénix, despierta» hoy y cuántas terminaron sin pregunta (para medir falsas activaciones). */
data class Contadores(val dia: LocalDate, val activaciones: Int = 0, val canceladas: Int = 0)

/** Devuelve una copia con el mensaje añadido al final, conservando solo los últimos 60. */
fun EstadoChat.conMensaje(m: Mensaje): EstadoChat = copy(mensajes = (mensajes + m).takeLast(MAX_MENSAJES))

/**
 * El director de orquesta: oye → pide respuesta → la habla frase a frase → y vuelve a escuchar
 * unos segundos (modo conversación) por si el usuario quiere seguir hablando.
 *
 * @param responder recibe lo que dijo el usuario y si la orden es directa (la primera frase tras la palabra de activación,
 *   el atajo o el botón, y todo texto escrito; nunca la escucha de seguimiento), y devuelve los eventos del turno
 *   (trozos de respuesta, herramienta en uso…).
 * Hay una sola instancia, en `FenixApp`: la usan la pantalla de chat y la activación por «Fénix, despierta».
 */
class Conversador(
    private val oido: Oido,
    private val voz: Voz,
    private val responder: (String, Boolean) -> Flow<EventoTurno>,
    private val segundosConversacion: () -> Int,
    private val faltaModelo: () -> Boolean = { false },
    private val alcance: CoroutineScope,
    private val precargarModelo: suspend () -> Unit = {},
    private val hoy: () -> LocalDate = { LocalDate.now() },
    /** true si el modelo ya está en memoria; si no, mientras se responde se muestra «cargando el modelo…». */
    private val modeloListo: () -> Boolean = { true },
    /** En qué idioma habla Fénix; por defecto solo español (Android). Aquí se actualiza con lo que dice el usuario. */
    private val idioma: IdiomaActual = IdiomaActual(),
    /** Reloj monótono en milisegundos (para medir la ventana de cancelar); en las pruebas, uno falso. */
    private val relojMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val _estado = MutableStateFlow(EstadoChat())
    val estado: StateFlow<EstadoChat> = _estado.asStateFlow()
    private var trabajo: Job? = null

    private val _ocupado = MutableStateFlow(false)
    /** true desde que empieza un turno hasta que termina el modo conversación: mientras, nadie más usa el micrófono. */
    val ocupado: StateFlow<Boolean> = _ocupado.asStateFlow()

    private val _contadores = MutableStateFlow(Contadores(hoy()))
    val contadores: StateFlow<Contadores> = _contadores.asStateFlow()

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
        lanzar { conversar(porVoz = false) }
    }

    /** «Fénix, despierta»: escucha la pregunta en el acto (el tono ya sonó). Con silencio no dice nada. */
    fun activadoPorVoz() {
        detener()
        contar(activacion = true)
        lanzar { conversar(porVoz = true) }
    }

    /**
     * Widget o atajo «Hablar con Fénix»: escucha en el acto y, a la vez, empieza a cargar el modelo
     * (así la carga en frío ocurre mientras el usuario habla). No cuenta como activación por voz.
     */
    fun inicioRapido() {
        detener()
        precargar()
        lanzar { conversar(porVoz = false) }
    }

    /** El gesto de deslizar la bolita: corta todo sin decir nada. */
    fun callar() = detener()

    /** Empieza a cargar el modelo sin esperar (se llama al oír «Fénix, despierta»). */
    fun precargar() {
        alcance.launch { precargarModelo() }
    }

    fun enviarTexto(t: String) {
        detener()
        lanzar {
            agregar(true, t)
            if (idioma.multilingue) {
                val leido = DetectorTexto.detectar(t, idioma.aceptados)
                idioma.oido = leido
                leido?.let { idioma.valor = it }
            }
            responderYHablar(t, directa = true)
            ponerEstado("listo")
        }
    }

    /**
     * Un aviso de Fénix que nadie pidió (p. ej. un recordatorio que suena): lo muestra y lo dice.
     * No escucha después ni corta una conversación en curso.
     */
    fun anunciar(texto: String) {
        alcance.launch {
            agregar(false, texto)
            voz.decir(texto)
            voz.esperarFin()
        }
    }

    /** Una línea de Fénix que solo se muestra en el chat, sin decirla (p. ej. que falta una voz). */
    fun mostrar(texto: String) = agregar(false, texto)

    fun permisoDenegado() = ponerEstado("necesito permiso de micrófono")

    /** Botón «Confirmar» de la tarjeta: ejecuta la acción aunque Fénix esté escuchando el «sí». */
    fun confirmar() {
        val a = tomarConfirmacion() ?: return
        detener()
        lanzar { ejecutar(a); ponerEstado("listo") }
    }

    /** Botón «Cancelar» de la tarjeta. */
    fun cancelar() {
        val a = tomarConfirmacion() ?: return
        detener()
        lanzar { a.alCancelar(); decirYMostrar(cancelado()); ponerEstado("listo") }
    }

    /**
     * Lanza un turno y marca [ocupado] mientras dure. Se crea sin arrancar para que [trabajo] ya apunte a él
     * cuando termine (en las pruebas puede terminar en el acto).
     */
    private fun lanzar(bloque: suspend () -> Unit) {
        val j = alcance.launch(start = CoroutineStart.LAZY) { bloque() }
        trabajo = j
        _ocupado.value = true
        j.invokeOnCompletion { if (trabajo === j) _ocupado.value = false }
        j.start()
    }

    private fun contar(activacion: Boolean = false, cancelada: Boolean = false) = _contadores.update { c ->
        val base = if (c.dia == hoy()) c else Contadores(hoy())
        base.copy(
            activaciones = base.activaciones + if (activacion) 1 else 0,
            canceladas = base.canceladas + if (cancelada) 1 else 0,
        )
    }

    private fun detener() {
        // Una pregunta que se queda sin respuesta (p. ej. Super+F en medio) se cancela de verdad: la herramienta
        // que la hizo puede tener algo abierto (la sesión del escritorio) que debe cerrar.
        val pendiente = tomarConfirmacion()
        trabajo?.cancel()
        oido.cancelar()
        voz.callar()
        _estado.update { it.copy(escuchando = false, estado = "listo", confirmacion = null) }
        if (pendiente != null) alcance.launch {
            try { pendiente.alCancelar() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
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
        _estado.update { it.copy(escuchando = true, estado = idioma.t("¿confirmas?", "confermi?", "tu confirmes ?", "confirm?")) }
        val r = oido.escucharEn(ESPERA_CONFIRMACION_MS, idioma.valor)
        _estado.update { it.copy(escuchando = false) }
        if (r is ResultadoOido.Texto) agregar(true, r.texto)
        val tomada = tomarConfirmacion() ?: return
        if (r is ResultadoOido.Texto && Confirmaciones.esSiClaro(r.texto, idioma.aceptados)) ejecutar(tomada)
        else { tomada.alCancelar(); decirYMostrar(cancelado()) }
    }

    private suspend fun ejecutar(a: AccionPendiente) {
        ponerEstado("haciéndolo…")
        val resultado = try {
            a.ejecutar()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            idioma.t("No pude hacerlo", "Non sono riuscito a farlo", "Je n'ai pas pu le faire", "I couldn't do it") + ": ${e.message ?: e.javaClass.simpleName}"
        }
        decirYMostrar(resultado)
        val otra = try { a.siguiente() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (otra != null) pedirConfirmacion(otra)
    }

    /**
     * La acción se hace sin el «sí». Al momento: se hace ya. Con aviso: queda en la tarjeta (con Cancelar), se dice el
     * aviso y se escucha 10 s; cualquier palabra, un silencio que llega antes de tiempo (algo filtrado), un fallo del
     * oído o el botón la cancelan; solo el silencio de los 10 s completos la hace.
     * Si llega sin modo libre o sin frase de aviso, se pregunta como siempre.
     */
    private suspend fun hacerSinPreguntar(a: AccionPendiente) {
        val aviso = a.aviso
        when {
            a.sinPreguntar == SinPreguntar.AL_MOMENTO -> ejecutar(a)
            a.sinPreguntar == SinPreguntar.CON_AVISO && !aviso.isNullOrBlank() -> {
                _estado.update { it.copy(confirmacion = a) }
                decirYMostrar(aviso)
                _estado.update {
                    it.copy(escuchando = true, estado = idioma.t("di «cancela» para pararlo", "di «annulla» per fermarlo", "dis « annule » pour l'arrêter", "say \"cancel\" to stop it"))
                }
                val inicio = relojMs()
                val r = oido.escucharEn(ESPERA_CANCELAR_MS, idioma.valor)
                val silencioCompleto = r is ResultadoOido.Silencio && relojMs() - inicio >= ESPERA_CANCELAR_MS - MARGEN_SILENCIO_MS
                _estado.update { it.copy(escuchando = false) }
                if (r is ResultadoOido.Texto) agregar(true, r.texto)
                // Si el botón ya la tomó (Cancelar o Confirmar), ese camino se encarga: se hace una sola vez.
                val tomada = tomarConfirmacion() ?: return
                if (silencioCompleto) ejecutar(tomada)
                else { tomada.alCancelar(); decirYMostrar(cancelado()) }
            }
            else -> pedirConfirmacion(a)
        }
    }

    private fun cancelado() = idioma.t("Cancelado.", "Annullato.", "Annulé.", "Cancelled.")

    private suspend fun decirYMostrar(t: String) {
        agregar(false, t)
        ponerEstado("hablando…")
        voz.decir(t)
        voz.esperarFin()
    }

    private suspend fun conversar(porVoz: Boolean) {
        var primera = true
        while (true) {
            _estado.update { it.copy(escuchando = true, estado = "escuchando…") }
            val espera = if (primera) ESPERA_PRIMERA_ESCUCHA_MS else segundosConversacion() * 1000L
            val r = oido.escuchar(espera)
            _estado.update { it.copy(escuchando = false) }
            when (r) {
                is ResultadoOido.Texto -> {
                    agregar(true, r.texto)
                    if (idioma.multilingue) {
                        idioma.oido = r.idioma?.takeIf { it in idioma.aceptados }
                        idioma.valor = ReglaIdioma.deTurno(idioma.valor, r.idioma, r.texto, idioma.aceptados)
                    }
                    // Solo la primera frase es una orden directa; lo que se oye en la escucha de seguimiento, no.
                    responderYHablar(r.texto, directa = primera)
                    primera = false
                }
                ResultadoOido.Silencio -> {
                    if (primera && porVoz) contar(cancelada = true)
                    ponerEstado(if (primera && !porVoz) "no te escuché" else "listo")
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
    private suspend fun responderYHablar(texto: String, directa: Boolean) {
        ponerEstado(if (modeloListo()) "pensando…" else "cargando el modelo…")
        val divisor = DivisorFrases()
        val completa = StringBuilder()
        var pendiente: AccionPendiente? = null
        var libre: AccionPendiente? = null
        responder(texto, directa).collect { ev ->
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
                is EventoTurno.HacerSinPreguntar -> libre = ev.accion
                EventoTurno.Fin -> {}
            }
        }
        divisor.terminar()?.let(voz::decir)
        if (completa.isNotBlank()) agregar(false, completa.toString().trim())
        voz.esperarFin()
        pendiente?.let { pedirConfirmacion(it) }
        libre?.let { hacerSinPreguntar(it) }
    }

    private fun agregar(delUsuario: Boolean, texto: String) =
        _estado.update { it.conMensaje(Mensaje(delUsuario, texto, LocalTime.now().format(HORA))) }

    private fun ponerEstado(e: String) = _estado.update { it.copy(estado = e) }

    private companion object {
        const val AVISO_SIN_MODELO = "falta descargar el modelo (toca ⚙)"
        val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
