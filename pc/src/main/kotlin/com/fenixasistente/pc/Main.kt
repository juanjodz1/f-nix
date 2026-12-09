package com.fenixasistente.pc

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.application
import com.fenixasistente.app.asistente.Asistente
import com.fenixasistente.app.bolita.estadoBolita
import com.fenixasistente.app.conversacion.Conversador
import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.MotorLlm
import com.fenixasistente.app.llm.MotorNoDisponible
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.app.voz.Voz
import com.fenixasistente.pc.ventanas.Globo
import com.fenixasistente.pc.ventanas.LADO_BOLITA
import com.fenixasistente.pc.ventanas.TAMANO_GLOBO
import com.fenixasistente.pc.ventanas.VentanaBolita
import com.fenixasistente.pc.ventanas.VentanaGlobo
import com.fenixasistente.pc.ventanas.posicionGlobo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle

private const val MARGEN = 24

/** Hasta la etapa 2 no hay micrófono en el PC. */
object OidoNinguno : Oido {
    override suspend fun escuchar(maxSilencioMs: Long) = ResultadoOido.Error("la voz llega en la etapa 2")
    override fun cancelar() {}
}

/** Hasta la etapa 2 Fénix no habla en el PC: solo escribe. */
object VozMuda : Voz {
    override fun decir(frase: String) {}
    override suspend fun esperarFin() {}
    override fun callar() {}
    override var velocidad = 1f
}

/** Motor provisional hasta tener llama-server. */
private object MotorSinModelo : MotorLlm {
    override val estado: StateFlow<EstadoMotor> = MutableStateFlow(EstadoMotor.SinModelo)
    override suspend fun asegurarCargado() = false
    override fun generar(prompt: String, gramatica: String?, maxTokens: Int): Flow<String> =
        flow { throw MotorNoDisponible("Aún no tengo modelo.") }
    override fun liberar() {}
}

fun main() {
    println("Fénix para PC · sesión ${System.getenv("XDG_SESSION_TYPE")} · dibujo ${System.getProperty("skiko.renderApi")}")
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val asistente = Asistente(MotorSinModelo, herramientas = emptyList(), memoria = { emptyList() }, hayInternet = { true })
    val conversador = Conversador(
        oido = OidoNinguno, voz = VozMuda, responder = asistente::turno, segundosConversacion = { 0 }, alcance = alcance,
    )
    val pantalla: Rectangle = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val inicio = Point(pantalla.x + pantalla.width - LADO_BOLITA - MARGEN, pantalla.y + pantalla.height - LADO_BOLITA - MARGEN)

    application {
        val chat by conversador.estado.collectAsState()
        var abierto by remember { mutableStateOf(false) }
        var bolita by remember { mutableStateOf(Rectangle(inicio.x, inicio.y, LADO_BOLITA, LADO_BOLITA)) }
        VentanaBolita(
            inicio = inicio,
            estado = estadoBolita(chat),
            alTocar = { abierto = !abierto },
            alMover = { bolita = it },
            alCerrar = ::exitApplication,
        )
        VentanaGlobo(abierto, posicionGlobo(bolita, TAMANO_GLOBO, pantalla), cerrar = { abierto = false }) {
            Globo(
                estado = chat,
                enviar = conversador::enviarTexto,
                confirmar = conversador::confirmar,
                cancelar = conversador::cancelar,
                cerrar = { abierto = false },
            )
        }
    }
}
