package com.fenixasistente.pc.motor

import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.MotorLlm
import com.fenixasistente.app.llm.MotorNoDisponible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.fenixasistente.app.llm.Plantilla
import com.fenixasistente.app.llm.Rol
import com.fenixasistente.app.llm.Turno
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** El proceso llama-server en marcha. */
interface ProcesoServidor {
    val vivo: Boolean
    val puerto: Int
    fun detener()
    /** Espera hasta [ms] a que el proceso termine; true si ya no vive. */
    fun esperarFin(ms: Long): Boolean = !vivo
}

/** Arranca llama-server; en los tests se reemplaza por uno falso. */
fun interface LanzadorServidor {
    /**
     * [proyector]: la pieza de visión (`--mmproj`), o null para arrancar solo con texto.
     * [clave]: la clave de esta vez (va en LLAMA_API_KEY, ver [entornoServidor]); sin ella llama-server no responde.
     */
    fun lanzar(binario: File, modelo: File, proyector: File?, puerto: Int, clave: String): ProcesoServidor
}

const val MENSAJE_SIN_SERVIDOR =
    "Me falta llama-server, el programa que mueve el modelo. En una terminal corre: fish ~/f-nix/pc/instalar-llama.fish"
const val MENSAJE_SIN_MODELO = "Falta descargar el modelo: usa el botón «Descargar modelo» del globo."
private const val SISTEMA_VISION =
    "Eres Fénix. Mira la imagen de la pantalla de Juan y responde en español, claro y breve."

/**
 * Dónde va la imagen dentro del texto. llama-server (desde fines de 2026) inventa esta marca al azar en cada arranque
 * salvo que se la fije con LLAMA_MEDIA_MARKER: sin eso responde 400 («number of media markers … does not match»).
 */
const val MARCA_IMAGEN = "<__media__>"

/**
 * Variables de entorno con que se arranca llama-server. La clave va aquí (LLAMA_API_KEY, igual que `--api-key`) y no en
 * los argumentos: los argumentos los ve cualquier usuario del PC en /proc; el entorno, solo el mismo usuario.
 */
fun entornoServidor(clave: String): Map<String, String> = mapOf("LLAMA_MEDIA_MARKER" to MARCA_IMAGEN, "LLAMA_API_KEY" to clave)

/** Falta la pieza de visión (mmproj): el modelo no puede mirar imágenes. */
class SinVision : Exception("falta la pieza de visión")

const val MENSAJE_CAIDO = "Uy, se me cayó el modelo; lo reinicio. Pregúntame otra vez en un momento."
private const val CONTEXTO = 8192
private const val INACTIVIDAD_MS = 30 * 60 * 1000L
private const val ESPERA_CAIDA_MS = 500L

/**
 * [MotorLlm] del PC: arranca `llama-server` (llama.cpp con la tarjeta gráfica) y le habla por HTTP en 127.0.0.1.
 * Se carga la primera vez que hace falta y se libera tras 30 minutos sin uso (devuelve la memoria de la tarjeta).
 * Si el proceso se cae, lo dice una vez y lo vuelve a arrancar en la siguiente pregunta.
 */
class MotorServidor(
    private val binario: () -> File?,
    private val modelo: () -> File?,
    private val proyector: () -> File?,
    private val info: () -> ModeloInfo,
    private val lanzador: LanzadorServidor,
    cliente: OkHttpClient,
    private val alcance: CoroutineScope,
    private val sondeoMs: Long = 500,
    private val esperaArranqueMs: Long = 120_000,
    private val inactividadMs: Long = INACTIVIDAD_MS,
) : MotorLlm {
    /**
     * Clave nueva en cada arranque de Fénix: sin ella llama-server no le responde a otro programa ni a una página web
     * (que podría leer la conversación o usar el modelo). Nunca se escribe en el registro.
     */
    private val clave = claveAleatoria()
    // Sin reintentos silenciosos: si el servidor se cae, hay que saberlo (y no generar dos veces).
    // Toda petición lleva la clave (también /health, aunque llama-server no la pide ahí).
    private val cliente = cliente.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false)
        .addInterceptor { c -> c.proceed(c.request().newBuilder().header("Authorization", "Bearer $clave").build()) }
        .build()
    private val _estado = MutableStateFlow<EstadoMotor>(EstadoMotor.SinModelo)
    override val estado: StateFlow<EstadoMotor> = _estado.asStateFlow()
    private val candado = Mutex()
    private var proceso: ProcesoServidor? = null
    /** Si [proceso] arrancó con la pieza de visión. */
    private var conVision = false
    private var temporizador: Job? = null

    override suspend fun asegurarCargado(): Boolean = candado.withLock { cargarSinCandado() }

    private suspend fun cargarSinCandado(): Boolean {
        proceso?.let { if (it.vivo) return true else { it.detener(); proceso = null } }
        val bin = binario()
        if (bin == null) { _estado.value = EstadoMotor.Fallo(MENSAJE_SIN_SERVIDOR); return false }
        val mod = modelo()
        if (mod == null) { _estado.value = EstadoMotor.SinModelo; return false }
        _estado.value = EstadoMotor.Cargando
        val vision = proyector()
        val p = withContext(Dispatchers.IO) {
            runCatching { lanzador.lanzar(bin, mod, vision, puertoLibre(), clave) }.getOrNull()
        }
        if (p == null || !esperarSalud(p)) {
            p?.detener()
            _estado.value = EstadoMotor.Fallo("No pude arrancar el modelo. Mira el registro: ~/.local/share/fenix/llama-server.log")
            return false
        }
        proceso = p
        conVision = vision != null
        _estado.value = EstadoMotor.Listo(info(), 0f)
        programarLiberacion()
        return true
    }

    private suspend fun esperarSalud(p: ProcesoServidor): Boolean = withContext(Dispatchers.IO) {
        val limite = System.currentTimeMillis() + esperaArranqueMs
        val peticion = Request.Builder().url("http://127.0.0.1:${p.puerto}/health").build()
        while (System.currentTimeMillis() < limite && p.vivo) {
            val ok = runCatching { cliente.newCall(peticion).execute().use { it.code == 200 } }.getOrDefault(false)
            if (ok) return@withContext true
            delay(sondeoMs)
        }
        false
    }

    override fun generar(prompt: String, gramatica: String?, maxTokens: Int): Flow<String> = channelFlow {
        candado.withLock {
            if (!cargarSinCandado()) throw MotorNoDisponible(motivoNoListo())
            temporizador?.cancel()
            val p = proceso!!
            val cuerpo = buildJsonObject {
                put("prompt", prompt)
                put("n_predict", maxTokens)
                put("stream", true)
                put("cache_prompt", true)
                // Igual que el celular: top-p 0.9 y temperatura 0.3.
                put("temperature", 0.3)
                put("top_p", 0.9)
                put("top_k", 0)
                put("min_p", 0.0)
                if (gramatica != null) put("grammar", JsonPrimitive(gramatica))
            }.toString()
            val peticion = Request.Builder().url("http://127.0.0.1:${p.puerto}/completion")
                .post(cuerpo.toRequestBody("application/json".toMediaType())).build()
            val inicio = System.nanoTime()
            var trozos = 0
            try {
                cliente.newCall(peticion).execute().use { resp ->
                    if (resp.code != 200) throw MotorNoDisponible("El modelo respondió con un error (${resp.code}).")
                    val fuente = resp.body.source()
                    while (isActive) {
                        val linea = fuente.readUtf8Line() ?: break
                        val f = parsearSse(linea) ?: continue
                        if (f.texto.isNotEmpty()) { send(f.texto); trozos++ }
                        if (f.fin) break
                    }
                }
            } catch (e: IOException) {
                // Al morir llama-server el socket se cierra un instante antes de que Java marque el proceso
                // como terminado: se espera un poco antes de decidir si fue una caída.
                if (p.esperarFin(ESPERA_CAIDA_MS)) {
                    proceso = null
                    p.detener()
                    _estado.value = EstadoMotor.Fallo(MENSAJE_CAIDO)
                    throw MotorNoDisponible(MENSAJE_CAIDO)
                }
                throw MotorNoDisponible("Perdí la conexión con el modelo: ${e.message ?: "sin detalle"}")
            }
            val segundos = (System.nanoTime() - inicio) / 1e9f
            if (trozos > 0 && segundos > 0f) _estado.value = EstadoMotor.Listo(info(), trozos / segundos)
            programarLiberacion()
        }
    }.flowOn(Dispatchers.IO)

    private fun motivoNoListo(): String = when (val e = _estado.value) {
        is EstadoMotor.Fallo -> e.mensaje
        EstadoMotor.SinModelo -> MENSAJE_SIN_MODELO
        else -> "el modelo no está listo"
    }

    /**
     * Le muestra al modelo la imagen [png] con la [pregunta] y devuelve su respuesta completa.
     * Lanza [SinVision] si falta la pieza de visión. Si llama-server arrancó sin ella (porque se bajó después),
     * lo reinicia con ella.
     */
    suspend fun verImagen(pregunta: String, png: ByteArray, maxTokens: Int = 400): String = candado.withLock {
        if (proyector() == null) throw SinVision()
        proceso?.takeIf { it.vivo && !conVision }?.let { viejo ->
            withContext(Dispatchers.IO) { viejo.detener(); viejo.esperarFin(10_000) }
            proceso = null
        }
        if (!cargarSinCandado()) throw MotorNoDisponible(motivoNoListo())
        temporizador?.cancel()
        val p = proceso!!
        val prompt = Plantilla.chatml(
            listOf(Turno(Rol.SISTEMA, SISTEMA_VISION), Turno(Rol.USUARIO, "$MARCA_IMAGEN\n$pregunta")),
        )
        val cuerpo = buildJsonObject {
            put("prompt", buildJsonObject {
                put("prompt_string", prompt)
                put("multimodal_data", buildJsonArray { add(Base64.getEncoder().encodeToString(png)) })
            })
            put("n_predict", maxTokens)
            put("stream", false)
            put("temperature", 0.3)
            put("top_p", 0.9)
        }.toString()
        val peticion = Request.Builder().url("http://127.0.0.1:${p.puerto}/completion")
            .post(cuerpo.toRequestBody("application/json".toMediaType())).build()
        try {
            withContext(Dispatchers.IO) {
                cliente.newCall(peticion).execute().use { resp ->
                    if (resp.code != 200) {
                        val motivo = runCatching {
                            Json.parseToJsonElement(resp.body.string()).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                        }.getOrNull()
                        throw MotorNoDisponible("El modelo no pudo mirar la imagen (error ${resp.code}${motivo?.let { ": $it" } ?: ""}).")
                    }
                    Json.parseToJsonElement(resp.body.string()).jsonObject["content"]?.jsonPrimitive?.content?.trim().orEmpty()
                }
            }
        } catch (e: IOException) {
            if (p.esperarFin(ESPERA_CAIDA_MS)) {
                proceso = null
                _estado.value = EstadoMotor.Fallo(MENSAJE_CAIDO)
                throw MotorNoDisponible(MENSAJE_CAIDO)
            }
            throw MotorNoDisponible("Perdí la conexión con el modelo: ${e.message ?: "sin detalle"}")
        } finally {
            programarLiberacion()
        }
    }

    override fun liberar() {
        temporizador?.cancel()
        alcance.launch {
            candado.withLock {
                proceso?.detener()
                proceso = null
                _estado.value = EstadoMotor.SinModelo
            }
        }
    }

    private fun programarLiberacion() {
        temporizador?.cancel()
        temporizador = alcance.launch { delay(inactividadMs); liberar() }
    }

    private fun puertoLibre(): Int = ServerSocket(0).use { it.localPort }
}

fun argumentosServidor(binario: File, modelo: File, proyector: File?, puerto: Int): List<String> = buildList {
    addAll(listOf(binario.path, "-m", modelo.path))
    if (proyector != null) addAll(listOf("--mmproj", proyector.path))
    addAll(listOf("--host", "127.0.0.1", "--port", puerto.toString(), "-c", CONTEXTO.toString()))
    // Sin /slots nadie puede leer lo que está procesando (la clave va en el entorno: entornoServidor).
    add("--no-slots")
}

/** Lanza el llama-server de verdad, con el registro en [registro] y su número de proceso en [archivoPid]. */
class LanzadorReal(private val registro: File, private val archivoPid: File? = null) : LanzadorServidor {
    override fun lanzar(binario: File, modelo: File, proyector: File?, puerto: Int, clave: String): ProcesoServidor {
        registro.parentFile?.mkdirs()
        val proc = ProcessBuilder(argumentosServidor(binario, modelo, proyector, puerto))
            .apply { environment().putAll(entornoServidor(clave)) }
            .redirectErrorStream(true).redirectOutput(registro).start()
        archivoPid?.let { runCatching { it.writeText(proc.pid().toString()) } }
        val gancho = Thread { proc.destroy() }
        Runtime.getRuntime().addShutdownHook(gancho)
        return object : ProcesoServidor {
            override val vivo get() = proc.isAlive
            override val puerto = puerto
            override fun esperarFin(ms: Long) = proc.waitFor(ms, TimeUnit.MILLISECONDS)
            override fun detener() {
                proc.destroy()
                if (!proc.waitFor(5, TimeUnit.SECONDS)) proc.destroyForcibly()
                archivoPid?.delete()
                runCatching { Runtime.getRuntime().removeShutdownHook(gancho) }
            }
        }
    }
}

/** 32 cifras hexadecimales al azar (SecureRandom). */
fun claveAleatoria(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
