package com.fenixasistente.app

import android.app.Application
import com.fenixasistente.app.ajustes.Ajustes
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.asistente.Asistente
import com.fenixasistente.app.conversacion.Conversador
import com.fenixasistente.app.datos.BaseDatos
import com.fenixasistente.app.voz.OidoAndroid
import com.fenixasistente.app.voz.VozAndroid
import com.fenixasistente.app.voz.VozConAviso
import android.app.KeyguardManager
import android.media.AudioManager
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import android.os.Vibrator
import android.os.Build
import com.fenixasistente.app.herramientas.HerramientaAbrirApp
import com.fenixasistente.app.herramientas.HerramientaAnotar
import com.fenixasistente.app.herramientas.HerramientaBorrarNota
import com.fenixasistente.app.herramientas.HerramientaCalcular
import com.fenixasistente.app.herramientas.HerramientaLeerNotas
import com.fenixasistente.app.herramientas.HerramientaLinterna
import com.fenixasistente.app.herramientas.HerramientaQueSabes
import com.fenixasistente.app.herramientas.HerramientaRecordarDato
import com.fenixasistente.app.herramientas.Memoria
import com.fenixasistente.app.herramientas.HerramientaAlarma
import com.fenixasistente.app.herramientas.HerramientaLlamar
import com.fenixasistente.app.herramientas.HerramientaSms
import com.fenixasistente.app.herramientas.HerramientaWhatsapp
import com.fenixasistente.app.herramientas.HerramientaRecordatorio
import com.fenixasistente.app.herramientas.HerramientaVerRecordatorios
import com.fenixasistente.app.herramientas.ProgramadorAndroid
import com.fenixasistente.app.panel.ARCHIVO_CUENTA_PANEL
import com.fenixasistente.app.panel.Apertura
import com.fenixasistente.app.panel.BuzonPanelImap
import com.fenixasistente.app.panel.CifradorKeystore
import com.fenixasistente.app.panel.CopiaPanelMovil
import com.fenixasistente.app.panel.CuentaPanel
import com.fenixasistente.app.panel.HerramientaPanelMovil
import com.fenixasistente.app.panel.RepositorioPanel
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.app.llm.Descargador
import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.LlamaNativo
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.MotorLlama
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.apoyo.FormaApoyo
import com.fenixasistente.app.apoyo.TiendaApoyo
import com.fenixasistente.app.apoyo.coloresLibres
import com.fenixasistente.app.apoyo.formaApoyo
import com.fenixasistente.app.apoyo.TiendaPlay
import com.fenixasistente.app.bolita.paletaVisible
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Punto de arranque de la app: aquí se crean las piezas compartidas (sin framework de inyección). */
class FenixApp : Application() {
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

    /** Carpeta del modelo de Vosk (detector de «Fénix, despierta»). */
    val dirVosk: File by lazy { File(filesDir, "vosk") }

    /** Notas, memoria y recordatorios (Room; se abre la primera vez que se usa). */
    val baseDatos: BaseDatos by lazy { BaseDatos.abrir(this) }

    /** Lo que el usuario pidió recordar; va en el prompt de sistema. */
    val memoria: Memoria by lazy { Memoria(baseDatos.datos()) }

    private val contactos by lazy { com.fenixasistente.app.herramientas.LectorContactosAndroid(this) }
    private val red by lazy { com.fenixasistente.app.herramientas.ClienteRed() }
    private val comunicacion by lazy { com.fenixasistente.app.herramientas.AccionesAndroid(this) }

    /** Herramientas que Fénix puede usar (se van añadiendo en los pasos 6 a 10). */
    val herramientas: List<Herramienta> by lazy {
        listOf(
            HerramientaCalcular(),
            HerramientaLinterna(this),
            HerramientaAbrirApp(this, bloqueado = ::pantallaBloqueada),
            HerramientaAnotar(baseDatos.notas()),
            HerramientaLeerNotas(baseDatos.notas()),
            HerramientaBorrarNota(baseDatos.notas()),
            HerramientaRecordarDato(baseDatos.datos()),
            HerramientaQueSabes(baseDatos.datos()),
            HerramientaRecordatorio(baseDatos.recordatorios(), ProgramadorAndroid(this) { appVisible.value && !pantallaBloqueada() }),
            HerramientaVerRecordatorios(baseDatos.recordatorios()),
            HerramientaAlarma(this),
            HerramientaLlamar(contactos, comunicacion, bloqueado = ::pantallaBloqueada),
            HerramientaSms(contactos, comunicacion, bloqueado = ::pantallaBloqueada),
            HerramientaWhatsapp(contactos, comunicacion, bloqueado = ::pantallaBloqueada),
            com.fenixasistente.app.herramientas.HerramientaClima(red, ciudadPorDefecto = { ajustes.ciudad.first() }),
            com.fenixasistente.app.herramientas.HerramientaNoticias(red),
            HerramientaPanelMovil(repoPanel, abrirPantalla = ::abrirPanel),
        )
    }

    /** «Mi panel»: cuenta de Gmail cifrada con Android Keystore. Sin cuenta, la función está apagada. */
    val cuentaPanel: CuentaPanel by lazy { CuentaPanel(getSharedPreferences(ARCHIVO_CUENTA_PANEL, MODE_PRIVATE), CifradorKeystore()) }

    /** El borrador FENIX-PANEL de Gmail (solo lectura) y su última copia, para verla sin internet. */
    val repoPanel: RepositorioPanel by lazy {
        RepositorioPanel({ cuentaPanel.leer() }, BuzonPanelImap(), CopiaPanelMovil(File(filesDir, "panel/panel.txt")))
    }

    /** true si la función está encendida (hay cuenta guardada). Lo cambian Ajustes. */
    val panelActivo: MutableStateFlow<Boolean> by lazy { MutableStateFlow(cuentaPanel.activa) }

    /** Hay una cuenta guardada que ya no se puede descifrar: Ajustes pide guardarla otra vez. */
    val panelIlegible: MutableStateFlow<Boolean> by lazy { MutableStateFlow(cuentaPanel.ilegible) }

    /** Pedido de abrir la pantalla «Mi panel» (por voz o desde el atajo); MainActivity lo atiende y lo vuelve a false. */
    val pedirPanel = MutableStateFlow(false)

    /** true mientras se trae el panel de Gmail (para no repetir el pedido). */
    val actualizandoPanel = MutableStateFlow(false)

    /** Trae el panel de Gmail (botón «Actualizar»). Sin cuenta no se conecta. */
    fun actualizarPanel() {
        if (!actualizandoPanel.compareAndSet(false, true)) return
        alcance.launch {
            try { repoPanel.actualizar() } finally { actualizandoPanel.value = false }
        }
    }

    /** Al abrir la pantalla: primero la copia guardada (al instante) y luego Gmail. */
    fun mostrarPanel() {
        alcance.launch(Dispatchers.IO) {
            repoPanel.guardada()
            actualizarPanel()
        }
    }

    /** Ajustes → «Guardar y activar». La contraseña solo pasa por aquí hacia [CuentaPanel], cifrada. */
    fun activarPanel(correo: String, clave: String) {
        alcance.launch(Dispatchers.IO) {
            cuentaPanel.guardar(correo, clave)
            panelActivo.value = cuentaPanel.activa
            panelIlegible.value = cuentaPanel.ilegible
        }
    }

    /** Ajustes → «Quitar»: borra la cuenta y la copia guardada. */
    fun quitarPanel() {
        alcance.launch(Dispatchers.IO) {
            cuentaPanel.borrar()
            repoPanel.olvidar()
            panelActivo.value = false
            panelIlegible.value = false
        }
    }

    /**
     * «Abre mi panel» por voz: deja pedida la pantalla. Solo con Fénix a la vista se sabe que se ve: desde segundo plano
     * Android puede no dejar abrir la actividad sin avisar.
     */
    fun abrirPanel(): Apertura {
        pedirPanel.value = true
        if (pantallaBloqueada()) return Apertura.BLOQUEADO
        if (appVisible.value) return Apertura.VISIBLE
        runCatching { startActivity(MainActivity.intentPanel(this)) }
        return Apertura.EN_SEGUNDO_PLANO
    }

    /** La voz de Fénix; con el volumen multimedia en 0, vibra en vez de hablar. */
    val voz by lazy {
        val audio = getSystemService(AudioManager::class.java)
        val vibrador: Vibrator? = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        VozConAviso(
            VozAndroid(this),
            volumenMultimedia = { audio.getStreamVolume(AudioManager.STREAM_MUSIC) },
            vibrar = { vibrador?.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE)) },
        )
    }

    /** true mientras la pantalla de Fénix está a la vista (entonces no hace falta la bolita). */
    val appVisible = MutableStateFlow(false)

    /** Hay una red con internet comprobado (no basta con estar conectado a un WiFi sin salida). */
    fun hayInternet(): Boolean {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Pantalla apagada o con el bloqueo puesto: solo voz (no se abren apps ni sale la bolita). */
    fun pantallaBloqueada(): Boolean =
        getSystemService(KeyguardManager::class.java).isKeyguardLocked || !getSystemService(PowerManager::class.java).isInteractive

    /** La conversación única: la usan la pantalla de chat y «Fénix, despierta». Corre en el hilo principal (el reconocedor de voz lo exige). */
    val conversador: Conversador by lazy {
        val asistente = Asistente(
            motor = motor,
            herramientas = herramientas,
            memoria = { memoria.recientes() },
            hayInternet = ::hayInternet,
            nombreUsuario = { ajustes.nombre.first() },
            ciudad = { ajustes.ciudad.first() },
        )
        Conversador(
            oido = OidoAndroid(this),
            voz = voz,
            responder = { t, _ -> asistente.turno(t) }, // En Android toda acción sigue pidiendo el «sí».
            segundosConversacion = { segundosConversacion.value },
            faltaModelo = { !hayModelo() },
            alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            precargarModelo = { motor.asegurarCargado() },
            modeloListo = { motor.estado.value is EstadoMotor.Listo },
        )
    }

    /** Modelo elegido en Ajustes (se actualiza solo). */
    val modeloActual = MutableStateFlow(CatalogoModelos.predeterminado)

    /** «Apoya el proyecto» (Google Play Billing). */
    lateinit var tienda: TiendaApoyo

    /** ¿Apoyó el proyecto? Desbloquea los colores de la bolita (en la versión de GitHub, libres para todos). */
    lateinit var apoyador: StateFlow<Boolean>
        private set

    /** Cómo se apoya en esta versión: Google Play, Ko-fi (APK de GitHub) o sin botón. */
    lateinit var formaApoyo: StateFlow<FormaApoyo>
        private set

    /** El color con que se dibuja la bolita: el elegido si está desbloqueado, si no Fuego. */
    lateinit var paleta: StateFlow<PaletaBolita>

    override fun onCreate() {
        super.onCreate()
        ajustes = Ajustes(this)
        tienda = TiendaPlay(this, ajustes, alcance)
        alcance.launch(Dispatchers.Main) { tienda.conectar() }
        apoyador = tienda.apoyador.map { coloresLibres(BuildConfig.ENLACE_DONAR, it) }
            .stateIn(alcance, SharingStarted.Eagerly, coloresLibres(BuildConfig.ENLACE_DONAR, false))
        formaApoyo = tienda.disponible.map { formaApoyo(BuildConfig.ENLACE_DONAR, it) }
            .stateIn(alcance, SharingStarted.Eagerly, formaApoyo(BuildConfig.ENLACE_DONAR, false))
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
        paleta = combine(ajustes.paleta, apoyador) { elegida, apoya -> paletaVisible(elegida, apoya) }
            .stateIn(alcance, SharingStarted.Eagerly, PaletaBolita.FUEGO)
        velocidadVoz = ajustes.velocidadVoz.stateIn(alcance, SharingStarted.Eagerly, 1f)
        alcance.launch { velocidadVoz.collect { voz.velocidad = it } }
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
