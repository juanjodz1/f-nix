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
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.app.llm.Descargador
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.app.voz.Voz
import com.fenixasistente.pc.herramientas.HerramientaAbrirApp
import com.fenixasistente.pc.herramientas.HerramientaMusica
import com.fenixasistente.pc.herramientas.HerramientaVolumen
import com.fenixasistente.pc.herramientas.carpetasDeApps
import com.fenixasistente.pc.herramientas.leerApps
import com.fenixasistente.pc.motor.GestorModelo
import com.fenixasistente.pc.sistema.ComandosReales
import com.fenixasistente.pc.motor.LanzadorReal
import com.fenixasistente.pc.motor.MotorServidor
import com.fenixasistente.pc.sistema.Rutas
import com.fenixasistente.pc.ventanas.AvisoModelo
import com.fenixasistente.pc.ventanas.Globo
import com.fenixasistente.pc.ventanas.LADO_BOLITA
import com.fenixasistente.pc.ventanas.TAMANO_GLOBO
import com.fenixasistente.pc.ventanas.VentanaBolita
import com.fenixasistente.pc.ventanas.VentanaGlobo
import com.fenixasistente.pc.ventanas.posicionGlobo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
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

fun main() {
    println("Fénix para PC · sesión ${System.getenv("XDG_SESSION_TYPE")} · dibujo ${System.getProperty("skiko.renderApi")}")
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val cliente = OkHttpClient()
    lateinit var motor: MotorServidor
    val gestor = GestorModelo(
        Descargador(Rutas.modelos, cliente), CatalogoModelos.QWEN_VL_7B, Rutas.llamaServer, alcance,
        alTerminar = { alcance.launch { motor.asegurarCargado() } },
    )
    motor = MotorServidor(gestor::binario, gestor::modelo, { gestor.info }, LanzadorReal(Rutas.registroServidor), cliente, alcance)
    // Carga el modelo de una vez, para que la primera pregunta no espere.
    alcance.launch { motor.asegurarCargado() }
    val comandos = ComandosReales()
    val herramientas = listOf(
        HerramientaVolumen(comandos),
        HerramientaAbrirApp({ leerApps(carpetasDeApps()) }, comandos),
        HerramientaMusica(comandos),
    )
    val asistente = Asistente(motor, herramientas = herramientas, memoria = { emptyList() }, hayInternet = { true })
    val conversador = Conversador(
        oido = OidoNinguno, voz = VozMuda, responder = asistente::turno, segundosConversacion = { 0 }, alcance = alcance,
        precargarModelo = { motor.asegurarCargado() },
        modeloListo = { motor.estado.value is EstadoMotor.Listo },
    )
    val pantalla: Rectangle = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val inicio = Point(pantalla.x + pantalla.width - LADO_BOLITA - MARGEN, pantalla.y + pantalla.height - LADO_BOLITA - MARGEN)

    application {
        val chat by conversador.estado.collectAsState()
        val progreso by gestor.progreso.collectAsState()
        val estadoMotor by motor.estado.collectAsState()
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
            ) {
                // Se reevalúa cuando cambia el estado del motor o de la descarga.
                estadoMotor.hashCode()
                AvisoModelo(gestor.binario() != null, gestor.modelo() != null, progreso, gestor.info.bytes / 1_000_000, gestor::descargar)
            }
        }
    }
}
