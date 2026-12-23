package com.fenixasistente.pc.motor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/**
 * Un programa local que habla por HTTP en 127.0.0.1 (p. ej. whisper-server): se arranca la primera vez que hace falta,
 * se espera a que `/health` diga 200, y se cierra tras [inactividadMs] sin uso para devolver la memoria de la tarjeta.
 * Si el proceso murió, el siguiente [asegurar] arranca otro.
 * [prefijo]: el comienzo de todas las rutas del servidor («» = ninguno; whisper usa [rutaSecreta]).
 */
class ServidorLocal(
    private val nombre: String,
    private val lanzar: (puerto: Int) -> ProcesoServidor,
    cliente: OkHttpClient,
    private val alcance: CoroutineScope,
    private val sondeoMs: Long = 500,
    private val esperaArranqueMs: Long = 60_000,
    private val inactividadMs: Long = 30 * 60_000L,
    val prefijo: String = "",
) {
    private val cliente = cliente.newBuilder().retryOnConnectionFailure(false).build()
    private val candado = Mutex()
    @Volatile private var proceso: ProcesoServidor? = null
    private var temporizador: Job? = null

    val vivo: Boolean get() = proceso?.vivo == true

    /** Arranca si hace falta y devuelve el puerto; null si no arrancó. */
    suspend fun asegurar(): Int? = candado.withLock {
        proceso?.let { if (it.vivo) { usado(); return it.puerto } else { it.detener(); proceso = null } }
        val p = withContext(Dispatchers.IO) { runCatching { lanzar(puertoLibre()) }.getOrNull() } ?: return null
        // Si cancelan mientras carga (Super+F otra vez, un mensaje escrito), el proceso no puede quedar suelto
        // ocupando la tarjeta gráfica.
        val sano = try {
            esperarSalud(p)
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { p.detener() }
            throw e
        }
        if (!sano) { withContext(Dispatchers.IO) { p.detener() }; return null }
        proceso = p
        usado()
        p.puerto
    }

    /** Reinicia el reloj de inactividad. */
    fun usado() {
        temporizador?.cancel()
        temporizador = alcance.launch { delay(inactividadMs); liberar() }
    }

    fun liberar() {
        temporizador?.cancel()
        alcance.launch(Dispatchers.IO) {
            candado.withLock { proceso?.detener(); proceso = null }
        }
    }

    private suspend fun esperarSalud(p: ProcesoServidor): Boolean = withContext(Dispatchers.IO) {
        val limite = System.currentTimeMillis() + esperaArranqueMs
        val peticion = Request.Builder().url("http://127.0.0.1:${p.puerto}$prefijo/health").build()
        while (System.currentTimeMillis() < limite && p.vivo) {
            val ok = runCatching { cliente.newCall(peticion).execute().use { it.code == 200 } }.getOrDefault(false)
            if (ok) return@withContext true
            delay(sondeoMs)
        }
        false
    }

    private fun puertoLibre(): Int = ServerSocket(0).use { it.localPort }

    override fun toString() = "ServidorLocal($nombre)"
}

/** Lanza whisper-server con su registro y su número de proceso, con las rutas bajo [prefijo] ([rutaSecreta]). */
class LanzadorWhisper(
    private val binario: File,
    private val modelo: File,
    private val registro: File,
    private val archivoPid: File,
    private val prefijo: String,
) : (Int) -> ProcesoServidor {
    override fun invoke(puerto: Int): ProcesoServidor {
        registro.parentFile?.mkdirs()
        val proc = ProcessBuilder(argumentosWhisper(binario, modelo, puerto, prefijo)).redirectErrorStream(true).redirectOutput(registro).start()
        runCatching { archivoPid.writeText(proc.pid().toString()) }
        val gancho = Thread { proc.destroy() }
        Runtime.getRuntime().addShutdownHook(gancho)
        return object : ProcesoServidor {
            override val vivo get() = proc.isAlive
            override val puerto = puerto
            override fun esperarFin(ms: Long) = proc.waitFor(ms, TimeUnit.MILLISECONDS)
            override fun detener() {
                proc.destroy()
                if (!proc.waitFor(5, TimeUnit.SECONDS)) proc.destroyForcibly()
                archivoPid.delete()
                runCatching { Runtime.getRuntime().removeShutdownHook(gancho) }
            }
        }
    }
}

/**
 * Un prefijo de ruta al azar («/» y 32 cifras hex) para whisper-server, nuevo en cada arranque de Fénix: whisper-server
 * v1.9.6 no tiene clave, pero con `--request-path` todas sus rutas (también /load, /inference y /health) quedan debajo,
 * así que otro programa o una página web no las encuentra.
 */
fun rutaSecreta(): String = "/" + claveAleatoria()

/** Argumentos de whisper-server: español, sin marcas de tiempo, solo en 127.0.0.1 y bajo [prefijo]. */
fun argumentosWhisper(binario: File, modelo: File, puerto: Int, prefijo: String): List<String> = listOf(
    binario.path, "-m", modelo.path, "--host", "127.0.0.1", "--port", puerto.toString(), "-l", "es", "-nt",
    "--request-path", prefijo,
)
