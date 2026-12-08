package com.jarvis.movil

import android.app.Application
import com.jarvis.movil.ajustes.Ajustes
import com.jarvis.movil.herramientas.Herramienta
import com.jarvis.movil.datos.BaseDatos
import com.jarvis.movil.herramientas.HerramientaAbrirApp
import com.jarvis.movil.herramientas.HerramientaAnotar
import com.jarvis.movil.herramientas.HerramientaBorrarNota
import com.jarvis.movil.herramientas.HerramientaCalcular
import com.jarvis.movil.herramientas.HerramientaLeerNotas
import com.jarvis.movil.herramientas.HerramientaLinterna
import com.jarvis.movil.herramientas.HerramientaQueSabes
import com.jarvis.movil.herramientas.HerramientaRecordarDato
import com.jarvis.movil.herramientas.Memoria
import com.jarvis.movil.llm.CatalogoModelos
import com.jarvis.movil.llm.Descargador
import com.jarvis.movil.llm.LlamaNativo
import com.jarvis.movil.llm.ModeloInfo
import com.jarvis.movil.llm.MotorLlama
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Punto de arranque de la app: aquí se crean las piezas compartidas (sin framework de inyección). */
class JarvisApp : Application() {
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var ajustes: Ajustes
        private set
    lateinit var descargador: Descargador
        private set
    lateinit var motor: MotorLlama
        private set
    lateinit var segundosConversacion: StateFlow<Int>
        private set
    lateinit var velocidadVoz: StateFlow<Float>
        private set

    /** Notas, memoria y recordatorios (Room; se abre la primera vez que se usa). */
    val baseDatos: BaseDatos by lazy { BaseDatos.abrir(this) }

    /** Lo que Juan pidió recordar; va en el prompt de sistema. */
    val memoria: Memoria by lazy { Memoria(baseDatos.datos()) }

    /** Herramientas que Jarvis puede usar (se van añadiendo en los pasos 6 a 10). */
    val herramientas: List<Herramienta> by lazy {
        listOf(
            HerramientaCalcular(),
            HerramientaLinterna(this),
            HerramientaAbrirApp(this),
            HerramientaAnotar(baseDatos.notas()),
            HerramientaLeerNotas(baseDatos.notas()),
            HerramientaBorrarNota(baseDatos.notas()),
            HerramientaRecordarDato(baseDatos.datos()),
            HerramientaQueSabes(baseDatos.datos()),
        )
    }

    /** Modelo elegido en Ajustes (se actualiza solo). */
    val modeloActual = MutableStateFlow(CatalogoModelos.predeterminado)

    override fun onCreate() {
        super.onCreate()
        ajustes = Ajustes(this)
        val cliente = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        descargador = Descargador(File(filesDir, "modelos"), cliente)
        motor = MotorLlama(
            nativo = LlamaNativo,
            rutaModelo = { modeloActual.value.let { m -> descargador.ruta(m).takeIf { descargador.estaDescargado(m) } } },
            modelo = { modeloActual.value },
            alcance = alcance,
        )
        segundosConversacion = ajustes.segundosConversacion.stateIn(alcance, SharingStarted.Eagerly, 7)
        velocidadVoz = ajustes.velocidadVoz.stateIn(alcance, SharingStarted.Eagerly, 1f)
        alcance.launch {
            ajustes.modeloId.collect { id ->
                val m: ModeloInfo = CatalogoModelos.porId(id) ?: CatalogoModelos.predeterminado
                if (m != modeloActual.value) {
                    modeloActual.value = m
                    motor.liberar()   // al cambiar de modelo, el siguiente uso carga el nuevo
                }
            }
        }
    }

    fun hayModelo(): Boolean = descargador.estaDescargado(modeloActual.value)
}
