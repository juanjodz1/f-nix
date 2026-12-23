package com.fenixasistente.pc

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.archivos.Ejecutor
import com.fenixasistente.pc.archivos.PapeleraGio
import com.fenixasistente.pc.archivos.ZonaLibre
import com.fenixasistente.pc.archivos.Zonas
import com.fenixasistente.pc.archivos.zonaLibre
import com.fenixasistente.pc.archivos.leerCarpetasUsuario
import com.fenixasistente.pc.herramientas.EleccionArchivo
import com.fenixasistente.pc.herramientas.HerramientaCrearArchivo
import com.fenixasistente.pc.herramientas.HerramientaLlegada
import com.fenixasistente.pc.mejora.HerramientaMejora
import com.fenixasistente.pc.mejora.Mejorador
import com.fenixasistente.pc.herramientas.carpetasSteam
import com.fenixasistente.pc.herramientas.leerJuegosSteam
import com.fenixasistente.pc.herramientas.HerramientaCrearCarpeta
import com.fenixasistente.pc.herramientas.HerramientaDeshacer
import com.fenixasistente.pc.herramientas.HerramientaEscanear
import com.fenixasistente.pc.herramientas.HerramientaMover
import com.fenixasistente.pc.herramientas.HerramientaOrganizar
import com.fenixasistente.pc.herramientas.HerramientaPapelera
import com.fenixasistente.pc.herramientas.HerramientaRenombrar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.application
import com.fenixasistente.app.asistente.Asistente
import com.fenixasistente.app.bolita.estadoBolita
import com.fenixasistente.app.conversacion.Conversador
import com.fenixasistente.app.herramientas.ClienteRed
import com.fenixasistente.app.herramientas.HerramientaAnotar
import com.fenixasistente.app.herramientas.HerramientaBorrarNota
import com.fenixasistente.app.herramientas.HerramientaCalcular
import com.fenixasistente.app.herramientas.HerramientaClima
import com.fenixasistente.app.herramientas.HerramientaLeerNotas
import com.fenixasistente.app.herramientas.NotasLeidas
import com.fenixasistente.app.herramientas.HerramientaNoticias
import com.fenixasistente.app.herramientas.HerramientaQueSabes
import com.fenixasistente.app.herramientas.HerramientaRecordarDato
import com.fenixasistente.app.herramientas.HerramientaRecordatorio
import com.fenixasistente.app.herramientas.HerramientaVerRecordatorios
import com.fenixasistente.app.herramientas.Memoria
import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.app.llm.Descargador
import com.fenixasistente.app.activacion.ModeloVosk
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.Voz
import com.fenixasistente.pc.motor.LanzadorWhisper
import com.fenixasistente.pc.motor.rutaSecreta
import com.fenixasistente.pc.motor.ServidorLocal
import com.fenixasistente.pc.sistema.Buzon
import com.fenixasistente.pc.sistema.MicrofonoPipeWire
import com.fenixasistente.pc.sistema.matarGrabacionesHuerfanas
import com.fenixasistente.pc.sistema.terminarHijos
import com.fenixasistente.pc.sistema.crearAtajo
import com.fenixasistente.pc.voz.ControlEscucha
import com.fenixasistente.pc.voz.DetectorPc
import com.fenixasistente.pc.voz.EstadoVoz
import com.fenixasistente.pc.voz.FabricaVosk
import com.fenixasistente.pc.voz.LocutorPiper
import com.fenixasistente.pc.voz.avisoVozFaltante
import com.fenixasistente.pc.voz.vocesInstaladas
import com.fenixasistente.pc.voz.OidoSinVoz
import com.fenixasistente.pc.voz.OidoWhisper
import com.fenixasistente.pc.voz.VozEnCola
import com.fenixasistente.pc.voz.VozOpcional
import com.fenixasistente.pc.voz.revisarVoz
import com.fenixasistente.pc.voz.sonarTono
import com.fenixasistente.pc.voz.tono
import com.fenixasistente.pc.ajustes.aplicarAutoarranque
import com.fenixasistente.pc.ajustes.cargar
import com.fenixasistente.pc.ajustes.guardar
import com.fenixasistente.pc.datos.AlmacenJson
import com.fenixasistente.pc.datos.VaultObsidian
import com.fenixasistente.pc.datos.migrarAObsidian
import com.fenixasistente.pc.ajustes.carpetaVault
import com.fenixasistente.pc.ajustes.carpetaRespaldo
import com.fenixasistente.pc.respaldo.Fuentes
import com.fenixasistente.pc.respaldo.HerramientaRespaldo
import com.fenixasistente.pc.respaldo.Respaldador
import kotlinx.coroutines.runBlocking
import com.fenixasistente.pc.herramientas.HerramientaAbrirApp
import com.fenixasistente.pc.correo.CarteroSmtp
import com.fenixasistente.pc.correo.Contactos
import com.fenixasistente.pc.correo.HerramientaContactos
import com.fenixasistente.pc.correo.avisoContactos
import com.fenixasistente.pc.ventanas.ControlVentanas
import com.fenixasistente.pc.ventanas.VentanaGrande
import com.fenixasistente.pc.correo.HerramientaEscribirCorreo
import com.fenixasistente.pc.correo.LlaveroGnome
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.fenixasistente.pc.navegador.AgenteNavegador
import com.fenixasistente.pc.navegador.EntornoNavegador
import com.fenixasistente.pc.agente.AgenteCodigo
import com.fenixasistente.pc.mejora.LanzadorReal as LanzadorProcesos
import com.fenixasistente.pc.navegador.AgenteClaude
import com.fenixasistente.pc.escritorio.BusEscritorioReal
import com.fenixasistente.pc.escritorio.ControlEscritorio
import com.fenixasistente.pc.escritorio.Escena
import com.fenixasistente.pc.escritorio.EscritorioGnome
import com.fenixasistente.pc.escritorio.ArbolAtspi
import com.fenixasistente.pc.escritorio.herramientasLectura
import com.fenixasistente.pc.escritorio.FRASE_PARA
import com.fenixasistente.pc.escritorio.GRAMATICA_PARA
import com.fenixasistente.pc.escritorio.HerramientaEscritorio
import com.fenixasistente.pc.escritorio.PortalEscritorio
import com.fenixasistente.pc.escritorio.PortapapelesWayland
import com.fenixasistente.pc.escritorio.TareaEscritorio
import com.fenixasistente.pc.ventanas.VentanaBarra
import com.fenixasistente.pc.ventanas.rectBarra
import com.fenixasistente.pc.navegador.HerramientaNavegador
import com.fenixasistente.pc.navegador.NavegadorPlaywright
import com.fenixasistente.pc.correo.redactarCorreo
import com.fenixasistente.pc.herramientas.NotificadorGnome
import com.fenixasistente.pc.herramientas.ProgramadorPc
import com.fenixasistente.pc.herramientas.HerramientaMusica
import com.fenixasistente.pc.herramientas.HerramientaVolumen
import com.fenixasistente.pc.herramientas.HerramientaPantalla
import com.fenixasistente.pc.herramientas.HerramientaAbrirBusqueda
import com.fenixasistente.pc.herramientas.HerramientaBuscarWeb
import com.fenixasistente.pc.web.Buscador
import com.fenixasistente.pc.pantalla.BusPortalReal
import com.fenixasistente.pc.pantalla.CapturaPortal
import com.fenixasistente.pc.pantalla.esconderMientras
import com.fenixasistente.pc.pantalla.ModoPantalla
import com.fenixasistente.pc.herramientas.carpetasDeApps
import com.fenixasistente.pc.herramientas.leerApps
import com.fenixasistente.pc.motor.GestorModelo
import com.fenixasistente.pc.sistema.ComandosReales
import com.fenixasistente.pc.mejora.LanzadorReal as LanzadorProgramas
import com.fenixasistente.pc.motor.LanzadorReal
import com.fenixasistente.pc.panel.BuzonPanelImap
import com.fenixasistente.pc.panel.CopiaPanel
import com.fenixasistente.pc.panel.HerramientaPanel
import com.fenixasistente.pc.panel.PreguntarAgente
import com.fenixasistente.pc.motor.matarHuerfano
import com.fenixasistente.pc.motor.MotorServidor
import com.fenixasistente.pc.sistema.Rutas
import com.fenixasistente.pc.sistema.esperarLibre
import com.fenixasistente.pc.ventanas.AvisoModelo
import com.fenixasistente.pc.ventanas.Globo
import com.fenixasistente.pc.ventanas.PantallaAjustes
import com.fenixasistente.pc.ventanas.LADO_BOLITA
import com.fenixasistente.pc.ventanas.TAMANO_GLOBO
import com.fenixasistente.pc.ventanas.VentanaBolita
import com.fenixasistente.pc.ventanas.VentanaGlobo
import com.fenixasistente.pc.ventanas.posicionGlobo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

private const val MARGEN = 24

/** Tras responder, Fénix sigue escuchando unos segundos por si le dices algo más (como en el celular). */
private const val SEGUNDOS_CONVERSACION = 7

/** Sin Piper Fénix no habla: solo escribe. */
object VozMuda : Voz {
    override fun decir(frase: String) {}
    override suspend fun esperarFin() {}
    override fun callar() {}
    override var velocidad = 1f
}

/** «Qwen2.5-VL 7B · listo (12 palabras/s)» y similares, para los ajustes. */
fun textoEstadoMotor(e: EstadoMotor, nombre: String): String = when (e) {
    is EstadoMotor.Listo -> "$nombre · listo" + if (e.tokensPorSegundo > 0) " (%.0f trozos/s)".format(e.tokensPorSegundo) else ""
    EstadoMotor.Cargando -> "$nombre · cargando…"
    EstadoMotor.SinModelo -> "$nombre · sin cargar"
    is EstadoMotor.Fallo -> "$nombre · ${e.mensaje}"
}

/** Escribe líneas con la hora en [archivo]; si pasa de 1 MB, lo empieza de nuevo. */
fun registroEnArchivo(archivo: File): (String) -> Unit = { linea ->
    runCatching {
        archivo.parentFile?.mkdirs()
        if (archivo.length() > 1_000_000) archivo.writeText("")
        archivo.appendText("${java.time.LocalTime.now().withNano(0)} $linea\n")
    }
}

/** Qué decir en los ajustes sobre la voz. */
fun textoEstadoVoz(e: EstadoVoz): String = e.falta ?: "lista"

/**
 * Lo que se ve mientras Fénix maneja el PC: la barra (con su paso), las ventanas de Fénix escondidas y el detector de
 * «Fénix, para» encendido. [detectorPara] es null sin modelo de Vosk: entonces solo se para con la barra.
 */
class EscenaMain(private val detectorPara: () -> DetectorPc?) : Escena {
    /** null: barra oculta; si no, el paso que muestra. */
    val barra = MutableStateFlow<Int?>(null)
    /** true mientras se toma una foto de la pantalla (la barra no debe salir en ella). */
    val barraOculta = MutableStateFlow(false)
    /** true durante una tarea: bolita, globo y pantalla grande se esconden. */
    val activo = MutableStateFlow(false)
    override fun mostrarBarra(paso: Int) { barra.value = paso }
    override fun ocultarBarra() { barra.value = null }
    override fun esconderFenix(si: Boolean) { activo.value = si }
    override fun escucharPara(si: Boolean) {
        val d = detectorPara() ?: return
        if (si) d.empezar() else d.parar()
    }
}

fun main() {
    // Sin esto JNA le pasa «fénix» a Vosk con la codificación del sistema y Vosk no reconoce la frase.
    System.setProperty("jna.encoding", "UTF-8")
    println("Fénix para PC · sesión ${System.getenv("XDG_SESSION_TYPE")} · dibujo ${System.getProperty("skiko.renderApi")}")
    // Un solo Fénix a la vez (el de inicio de sesión y otro abierto a mano no se pisan).
    val instancia = tomarInstancia(File(Rutas.datos, "fenix.lock"))
    if (instancia == null) {
        println("Fénix ya está abierto.")
        return
    }
    // Si la vez anterior Fénix se cerró de golpe, su llama-server pudo quedar ocupando la tarjeta gráfica.
    matarHuerfano(Rutas.pidServidor)
    matarHuerfano(Rutas.pidWhisper, "whisper-server")
    // Grabaciones del micrófono que un Fénix anterior dejó sueltas, y que no queden al cerrar este.
    matarGrabacionesHuerfanas().takeIf { it > 0 }?.let { println("Detuve $it grabaciones del micrófono que habían quedado sueltas.") }
    Runtime.getRuntime().addShutdownHook(Thread { terminarHijos() })
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val archivoAjustes = File(Rutas.ajustes, "ajustes.json")
    val ajustes = MutableStateFlow(cargar(archivoAjustes))
    // Al restaurar una copia se dejan de guardar los ajustes: los de memoria taparían los recuperados.
    val ajustesCongelados = AtomicBoolean(false)
    val repo = File(System.getProperty("fenix.repo") ?: System.getProperty("user.dir"))
    val cliente = OkHttpClient()
    lateinit var motor: MotorServidor
    val gestor = GestorModelo(
        Descargador(Rutas.modelos, cliente), CatalogoModelos.QWEN_VL_7B, Rutas.llamaServer, alcance,
        alTerminar = { alcance.launch { motor.asegurarCargado() } },
        vision = CatalogoModelos.QWEN_VL_7B_VISION,
    )
    motor = MotorServidor(gestor::binario, gestor::modelo, gestor::proyector, { gestor.info }, LanzadorReal(Rutas.registroServidor, Rutas.pidServidor), cliente, alcance)
    // Carga el modelo de una vez, para que la primera pregunta no espere.
    alcance.launch { motor.asegurarCargado() }
    val comandos = ComandosReales()
    val archivoDatos = File(Rutas.datos, "datos.json")
    val almacen = AlmacenJson(archivoDatos)
    // Notas y datos viven en el vault de Obsidian (los recordatorios siguen en datos.json).
    val vault = VaultObsidian({ carpetaVault(ajustes.value, File(System.getProperty("user.home"))) }, PapeleraGio(comandos))
    // Antes de que nada lea la memoria: la primera vez pasa lo de datos.json al vault.
    runBlocking {
        runCatching { migrarAObsidian(almacen, archivoDatos, vault) }
            .onFailure { System.err.println("No pude pasar todas las notas a Obsidian (se reintenta al abrir Fénix): ${it.message}") }
    }
    val red = ClienteRed()
    lateinit var conversador: Conversador
    // El globo se abre solo al tocar la bolita; Super+J abre la pantalla grande.
    // Super+F: si ya escucha, deja de escuchar; si no (o si está hablando), se calla y escucha.
    val ventanas = ControlVentanas(hablar = {
        if (conversador.estado.value.escuchando) conversador.microfono() else conversador.inicioRapido()
    })
    // true mientras se toma la foto de la pantalla: la bolita y el globo se esconden.
    val oculto = MutableStateFlow(false)
    val modoPantalla = ModoPantalla(alcance)
    // Fénix responde en el idioma en que se le habla (español, italiano, francés o inglés).
    val idioma = IdiomaActual(Idioma.entries.toSet())
    val notificadorGnome = NotificadorGnome(comandos, alcance)
    val programador = ProgramadorPc(almacen.recordatorios, { titulo, texto ->
        notificadorGnome.avisar(titulo, texto)
        conversador.anunciar(texto)
    }, alcance, idioma)
    val casa = File(System.getProperty("user.home"))
    val zonasArchivos: suspend () -> Zonas = { Zonas(casa, leerCarpetasUsuario(comandos, casa)) }
    val ejecutorArchivos = Ejecutor(Rutas.operaciones, PapeleraGio(comandos), Rutas.papelera)
    // Qué archivos sueltos se pueden mover sin el «sí» (Ajustes está en la carpeta de configuración del usuario).
    val libreArchivos: () -> ZonaLibre = { zonaLibre(casa, carpetaVault(ajustes.value, casa), Rutas.ajustes.parentFile) }
    val eleccionArchivo = EleccionArchivo()
    // Navegador con Claude: un solo Chromium, que se abre con la primera tarea y se cierra al salir.
    val navegador = NavegadorPlaywright()
    val notasLeidas = NotasLeidas()
    val pantallaEntera: Rectangle = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
    // Escritorio con Claude: una sesión a la vez, con barra arriba y «Fénix, para».
    var detectorPara: DetectorPc? = null
    val escena = EscenaMain { detectorPara }
    val controlEscritorio = ControlEscritorio(escena)
    val capturaPortal = CapturaPortal(BusPortalReal::abrir)
    // «Fénix, mejórate: …»: Claude Code programa la mejora en una copia; si las pruebas pasan, se instala y Fénix se reinicia.
    val pasoMejora = MutableStateFlow<String?>(null)
    val pedirReinicio = MutableStateFlow(false)
    val libreParaMejora = { !conversador.ocupado.value && !controlEscritorio.abierto }
    val mejorador = Mejorador(
        repo, Rutas.datos, alcance, idioma = idioma,
        libre = libreParaMejora,
        alPaso = { pasoMejora.value = it },
        anunciar = { conversador.anunciar(it) },
        // «Deshaz la última mejora» pide el reinicio mientras Fénix aún contesta: se espera a que termine de hablar.
        reiniciar = { alcance.launch { esperarLibre(libreParaMejora); pedirReinicio.value = true } },
    )
    // Copia diaria de los recuerdos (USB elegida en Ajustes o, si no está, la PC).
    val respaldador = Respaldador(
        { Fuentes(carpetaVault(ajustes.value, casa), archivoDatos, archivoAjustes, Rutas.contactos) },
        { carpetaRespaldo(ajustes.value, casa) },
        File(Rutas.datos, "respaldos"), idioma, PapeleraGio(comandos),
    )
    // A quién se escribe sale de aquí (o de la orden), nunca de las notas libres.
    val contactos = Contactos(Rutas.contactos)
    val recuerdos: suspend () -> List<String> = { vault.datos.todos().map { it.texto } }
    val herramientas = listOf(
        // «Llegué a casa»: va la primera para que la respuesta a «¿A qué jugamos?» no caiga en otra herramienta.
        HerramientaLlegada(comandos, { leerApps(carpetasDeApps()) }, { leerJuegosSteam(carpetasSteam()) }, { ajustes.value.nombre }, idioma),
        // «Mejórate: …», «deshaz la última mejora», «para la mejora».
        HerramientaMejora(mejorador, idioma),
        // «Haz una copia de mis recuerdos», «recupera mis recuerdos de ayer», «deshaz la recuperación».
        HerramientaRespaldo(
            respaldador, idioma,
            reiniciar = { alcance.launch { esperarLibre(libreParaMejora); pedirReinicio.value = true } },
            alRestaurar = { almacen.congelar(); ajustesCongelados.set(true) },
        ),
        // «Abre mi panel», «¿qué tengo hoy?», «pregúntale a Contenido …»: antes de abrir_app y de escribir correo («dile a …»).
        HerramientaPanel(
            LlaveroGnome(comandos), BuzonPanelImap(), CopiaPanel(File(Rutas.datos, "panel.txt")),
            PreguntarAgente(LanzadorProgramas(), idioma), comandos, idioma,
        ),
        // «Guarda el correo de mamá: …»: antes de navegador y de escribir correo, para que no se queden la frase.
        HerramientaContactos(contactos, idioma, recuerdos),
        // Luego: «juega 2048» o «entra a … y …» no deben caer en música ni en abrir_busqueda.
        // Por defecto con Claude Code y el plan de Juan; con «Usar clave de API» en Ajustes, con la clave del llavero.
        HerramientaNavegador(LlaveroGnome(comandos), idioma, { ajustes.value.modeloNube }, { ajustes.value.usarClaveApi }) { clave, modelo ->
            if (clave != null) AgenteNavegador(AnthropicOkHttpClient.builder().apiKey(clave).build(), navegador, modelo, idioma)
            else AgenteCodigo(EntornoNavegador(navegador, idioma), LanzadorProcesos(), idioma)
        },
        // «Usa el escritorio para…»: el ratón y el teclado de verdad, con el permiso de GNOME.
        HerramientaEscritorio(LlaveroGnome(comandos), idioma, { ajustes.value.modeloNube }, controlEscritorio, { ajustes.value.usarClaveApi }) { clave, modelo ->
            val control = PortalEscritorio({ BusEscritorioReal() }, File(Rutas.datos, "escritorio-permiso"))
            val pc = EscritorioGnome(
                control, capturaPortal, PortapapelesWayland(comandos), idioma,
                rectBarra = { rectBarra(pantallaEntera.width) },
                esconderBarraMientras = { tomar -> esconderMientras(escena.barraOculta, 100) { tomar() } },
                alActuar = controlEscritorio::accion,
            )
            val agente = if (clave != null) AgenteClaude(AnthropicOkHttpClient.builder().apiKey(clave).build(), pc, modelo, idioma)
            // Con Claude Code, además, la pantalla como texto (accesibilidad de GNOME): gasta menos que las capturas.
            else AgenteCodigo(pc, LanzadorProcesos(), idioma, extra = herramientasLectura(ArbolAtspi(), idioma))
            TareaEscritorio(control, agente, pc::soltarTodo)
        },
        HerramientaVolumen(comandos, idioma),
        HerramientaAbrirApp({ leerApps(carpetasDeApps()) }, comandos, idioma),
        HerramientaMusica(comandos, idioma),
        HerramientaCalcular(idioma),
        HerramientaAnotar(vault.notas, idioma),
        HerramientaLeerNotas(vault.notas, idioma, notasLeidas),
        HerramientaBorrarNota(vault.notas, idioma, notasLeidas),
        HerramientaRecordarDato(vault.datos, idioma, pasaPorElPermiso = true), // guardar pasa por la puerta del «sí»
        HerramientaQueSabes(vault.datos, idioma),
        HerramientaRecordatorio(almacen.recordatorios, programador, idioma),
        HerramientaVerRecordatorios(almacen.recordatorios, idioma),
        HerramientaClima(red, ciudadPorDefecto = { ajustes.value.ciudad }, idioma = idioma),
        HerramientaNoticias(red, idioma),
        // Correo (etapa 7): la cuenta y la contraseña de aplicación salen del llavero de GNOME.
        HerramientaEscribirCorreo(LlaveroGnome(comandos), CarteroSmtp(), contactos, idioma,
            redactar = { idea, i -> redactarCorreo(motor, idea, i, ajustes.value.nombre) }),
        // Archivos (etapa 5): antes de abrir_busqueda, porque «busca repetidos» es para revisar carpetas.
        HerramientaEscanear(zonasArchivos, ejecutorArchivos, idioma = idioma),
        HerramientaOrganizar(zonasArchivos, ejecutorArchivos, idioma, libreArchivos),
        HerramientaMover(zonasArchivos, ejecutorArchivos, eleccionArchivo, idioma, libreArchivos),
        HerramientaRenombrar(zonasArchivos, ejecutorArchivos, eleccionArchivo, idioma, libreArchivos),
        HerramientaPapelera(zonasArchivos, ejecutorArchivos, eleccionArchivo, idioma),
        HerramientaCrearCarpeta(zonasArchivos, ejecutorArchivos, idioma),
        HerramientaCrearArchivo(zonasArchivos, ejecutorArchivos, idioma),
        HerramientaDeshacer(ejecutorArchivos, zonasArchivos, idioma, libreArchivos),
        HerramientaAbrirBusqueda(comandos, idioma),
        HerramientaBuscarWeb(idioma, Buscador(cliente)::buscar),
        // Va última: con el modo pantalla activo toma cualquier frase, así que los atajos de las demás van antes.
        HerramientaPantalla(
            capturaPortal,
            ver = { pregunta, png -> motor.verImagen(pregunta, png) },
            esconder = { tomar -> esconderMientras(oculto) { tomar() } },
            modo = modoPantalla,
            idioma = idioma,
        ),
    )
    val memoria = Memoria(vault.datos)
    val asistente = Asistente(
        motor, herramientas = herramientas, memoria = { memoria.recientes() }, hayInternet = { true },
        nombreUsuario = { ajustes.value.nombre }, ciudad = { ajustes.value.ciudad }, idioma = idioma,
        dispositivo = "su computador",
    )
    // Voz: whisper-server para oír, Piper para hablar, Vosk para «Fénix, despierta». Lo que falte, se avisa.
    val estadoVoz = revisarVoz(Rutas.voz)
    val microfono = MicrofonoPipeWire()
    val rutaWhisper = rutaSecreta()
    val whisper = ServidorLocal(
        "whisper-server", LanzadorWhisper(Rutas.whisperServidor, Rutas.whisperModelo, Rutas.registroWhisper, Rutas.pidWhisper, rutaWhisper),
        cliente, alcance, prefijo = rutaWhisper,
    )
    val oido: Oido = if (estadoVoz.oido) OidoWhisper(microfono, whisper, cliente, idioma) else OidoSinVoz
    val voz: Voz = if (estadoVoz.voz) {
        VozOpcional(
            VozEnCola(
                LocutorPiper(Rutas.piper, vocesInstaladas(Rutas.voz), alFaltar = { i -> conversador.mostrar(avisoVozFaltante(i)) }),
                alcance,
            ) { idioma.valor },
        ) { ajustes.value.responderEnVoz }
    } else VozMuda
    conversador = Conversador(
        oido = oido, voz = voz, responder = asistente::turno, segundosConversacion = { SEGUNDOS_CONVERSACION }, alcance = alcance,
        precargarModelo = { motor.asegurarCargado() },
        modeloListo = { motor.estado.value is EstadoMotor.Listo },
        idioma = idioma,
    )
    alcance.launch { programador.rearmarAlIniciar() }
    // Limpia restos de una mejora a medias y dice el aviso pendiente («Instalé la mejora: …»).
    alcance.launch { mejorador.alArrancar()?.let(conversador::anunciar) }
    // Una sola vez: si las notas tienen correos y aún no hay lista, se dice cómo pasarlos.
    alcance.launch {
        runCatching { avisoContactos(contactos, Rutas.avisoContactos, recuerdos, idioma) }.getOrNull()?.let(conversador::anunciar)
    }
    // La copia del día: al abrir y luego cada hora (por si cambia el día o vuelve la USB).
    alcance.launch {
        while (isActive) {
            runCatching { respaldador.siToca() }.getOrNull()?.let(conversador::anunciar)
            delay(60 * 60 * 1000L)
        }
    }
    // «Fénix, despierta»: pitido y a escuchar (el globo no se abre: solo con la bolita).
    val carpetaVosk = ModeloVosk.carpetaModelo(Rutas.vosk)
    if (estadoVoz.frase && carpetaVosk != null) {
        val registroVosk = registroEnArchivo(File(Rutas.datos, "vosk.log"))
        val detector = DetectorPc(
            microfono, FabricaVosk(carpetaVosk, registroVosk), { ajustes.value.sensibilidad }, alcance, registro = registroVosk,
        )
        ControlEscucha(detector, ajustes, { true }, conversador.ocupado, alcance) {
            sonarTono(tono())
            ventanas.despertado()
            conversador.activadoPorVoz()
        }
        // «Fénix, para»: solo escucha mientras Fénix maneja el PC (lo enciende y apaga la escena).
        val para = DetectorPc(
            microfono, FabricaVosk(carpetaVosk, registroVosk, GRAMATICA_PARA), { ajustes.value.sensibilidad }, alcance,
            registro = registroVosk, frase = FRASE_PARA,
        )
        detectorPara = para
        alcance.launch { para.detecciones.collect { controlEscritorio.parar() } }
    }
    // Atajos de GNOME: Super+F (hablar) y Super+J (pantalla grande).
    val buzon = Rutas.buzon?.let { Buzon(it, alcance) }
    if (buzon != null) alcance.launch { buzon.ordenes.collect(ventanas::orden) }
    else System.err.println("Atajos de teclado apagados: la carpeta /tmp/fenix-${System.getProperty("user.name")} no es solo tuya (dueño o permisos 700).")
    val pantalla: Rectangle = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val inicio = Point(pantalla.x + pantalla.width - LADO_BOLITA - MARGEN, pantalla.y + pantalla.height - LADO_BOLITA - MARGEN)

    application {
        val chat by conversador.estado.collectAsState()
        val progreso by gestor.progreso.collectAsState()
        val bajando by gestor.bajando.collectAsState()
        val estadoMotor by motor.estado.collectAsState()
        val globoAbierto by ventanas.globo.collectAsState()
        val grandeAbierta by ventanas.grande.collectAsState()
        val escondido by oculto.collectAsState()
        val mirando by modoPantalla.activo.collectAsState()
        val pasoBarra by escena.barra.collectAsState()
        val barraOculta by escena.barraOculta.collectAsState()
        val usandoPc by escena.activo.collectAsState()
        val paso by pasoMejora.collectAsState()
        val reiniciar by pedirReinicio.collectAsState()
        // Durante una tarea en el escritorio, las ventanas de Fénix no estorban ni salen en las fotos.
        val fuera = escondido || usandoPc
        // Cerrar el globo apaga el modo pantalla (abierto sigue en true mientras solo se esconde para la foto).
        LaunchedEffect(globoAbierto, grandeAbierta) { if (!globoAbierto && !grandeAbierta) modoPantalla.apagar() }
        val misAjustes by ajustes.collectAsState()
        var verAjustes by remember { mutableStateOf(false) }
        var avisoAtajo by remember { mutableStateOf<String?>(null) }
        fun salir() { controlEscritorio.cerrarAlSalir(); runCatching { navegador.cerrar() }; motor.liberar(); whisper.liberar(); buzon?.cerrar(); instancia.close(); exitApplication() }
        // Tras instalar una mejora: abre un Fénix nuevo, suelto de este (sobrevive a su cierre), y cierra este.
        // Los 3 s dejan que este suelte fenix.lock antes de que el nuevo lo pida.
        LaunchedEffect(reiniciar) {
            if (reiniciar) {
                runCatching {
                    ProcessBuilder("setsid", "-f", "sh", "-c", "sleep 3; exec fish \"\$0\"/pc/fenix.fish", repo.path)
                        .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                }.onFailure { System.err.println("No pude abrir el Fénix nuevo: ${it.message}") }
                salir()
            }
        }
        var bolita by remember { mutableStateOf(Rectangle(inicio.x, inicio.y, LADO_BOLITA, LADO_BOLITA)) }
        VentanaBolita(
            inicio = inicio,
            estado = estadoBolita(chat),
            alTocar = ventanas::tocarBolita,
            alMover = { bolita = it },
            alCerrar = ::salir,
            // Con la pantalla grande abierta, su orbe ocupa el lugar de la bolita.
            visible = !fuera && !grandeAbierta,
        )
        VentanaBarra(
            visible = pasoBarra != null && !barraOculta,
            paso = pasoBarra ?: 0,
            idioma = idioma.valor,
            area = rectBarra(pantallaEntera.width),
            alTocar = controlEscritorio::parar,
        )
        VentanaGrande(
            visible = grandeAbierta && !fuera,
            area = pantallaEntera,
            estado = chat,
            hablar = conversador::microfono,
            confirmar = conversador::confirmar,
            cancelar = conversador::cancelar,
            cerrar = ventanas::cerrarGrande,
        )
        VentanaGlobo(globoAbierto && !fuera, posicionGlobo(bolita, TAMANO_GLOBO, pantalla), cerrar = ventanas::cerrarGlobo) {
            if (verAjustes) {
                PantallaAjustes(
                    misAjustes,
                    cambiar = { a ->
                        if (a.arrancarConSesion != ajustes.value.arrancarConSesion) {
                            aplicarAutoarranque(a.arrancarConSesion, File(System.getProperty("user.home")), repo)
                        }
                        ajustes.value = a
                        if (!ajustesCongelados.get()) guardar(archivoAjustes, a)
                    },
                    estadoModelo = textoEstadoMotor(estadoMotor, gestor.info.nombre),
                    estadoVoz = textoEstadoVoz(estadoVoz),
                    crearAtajo = {
                        avisoAtajo = "Creando el atajo…"
                        alcance.launch {
                            avisoAtajo = if (crearAtajo(comandos)) "Listo: Super+F para hablarme y Super+J para la pantalla grande." else "No pude crear el atajo en GNOME."
                        }
                    },
                    avisoAtajo = avisoAtajo,
                    contactos = contactos,
                    volver = { verAjustes = false },
                    salir = ::salir,
                )
            } else {
                Globo(
                    estado = chat,
                    enviar = conversador::enviarTexto,
                    confirmar = conversador::confirmar,
                    cancelar = conversador::cancelar,
                    cerrar = ventanas::cerrarGlobo,
                    abrirAjustes = { verAjustes = true },
                    microfono = conversador::microfono,
                    mirando = mirando,
                    dejarDeMirar = modoPantalla::apagar,
                    nota = paso?.let { idioma.t("Mejora: ", "Miglioramento: ", "Amélioration : ", "Upgrade: ") + it },
                ) {
                    // Se reevalúa cuando cambia el estado del motor o de la descarga.
                    estadoMotor.hashCode()
                    AvisoModelo(
                        gestor.binario() != null, gestor.modelo() != null, progreso, gestor.info.bytes / 1_000_000, gestor::descargar,
                        faltaVision = gestor.faltaVision, megasVision = (gestor.vision?.bytes ?: 0) / 1_000_000,
                        bajandoVision = bajando != null && bajando == gestor.vision,
                    )
                }
            }
        }
    }
}
