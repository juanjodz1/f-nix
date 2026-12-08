package com.fenixasistente.app.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

sealed interface Progreso {
    data class Bajando(val bytes: Long, val total: Long) : Progreso
    data object Verificando : Progreso
    data object Listo : Progreso
    data class Fallo(val mensaje: String) : Progreso
}

/**
 * Descarga (o importa) los modelos a la carpeta privada de la app.
 * Baja a `archivo.part`, puede reanudar, comprueba el SHA-256 y solo entonces lo renombra.
 */
class Descargador(private val dir: File, private val cliente: OkHttpClient) {

    fun ruta(m: ModeloInfo): File = File(dir, m.archivo)

    fun estaDescargado(m: ModeloInfo): Boolean = ruta(m).let { it.exists() && it.length() == m.bytes }

    fun borrar(m: ModeloInfo) {
        ruta(m).delete()
        parte(m).delete()
    }

    fun descargar(m: ModeloInfo): Flow<Progreso> = flow {
        dir.mkdirs()
        val parte = parte(m)
        val previo = if (parte.exists()) parte.length() else 0L
        val peticion = Request.Builder().url(m.url).apply { if (previo > 0) header("Range", "bytes=$previo-") }.build()
        val ok = try {
            cliente.newCall(peticion).execute().use { resp ->
                when (resp.code) {
                    200, 206 -> {
                        val anexar = resp.code == 206
                        copiar(resp.body.byteStream(), parte, desde = if (anexar) previo else 0L, total = m.bytes, anexar = anexar)
                        true
                    }
                    416 -> true   // ya estaba todo descargado: solo falta verificar
                    else -> { emit(Progreso.Fallo("el servidor respondió ${resp.code}")); false }
                }
            }
        } catch (e: java.io.IOException) {
            emit(Progreso.Fallo("no pude descargar (${e.message ?: "sin conexión"}); se reanudará donde quedó"))
            false
        }
        if (ok) verificarYTerminar(m)
    }.flowOn(Dispatchers.IO)

    /** Copia un modelo elegido por el usuario (p. ej. desde Descargas) y lo verifica igual que una descarga. */
    fun importar(entrada: InputStream, m: ModeloInfo): Flow<Progreso> = flow {
        dir.mkdirs()
        entrada.use { copiar(it, parte(m), desde = 0L, total = m.bytes, anexar = false) }
        verificarYTerminar(m)
    }.flowOn(Dispatchers.IO)

    private fun parte(m: ModeloInfo) = File(dir, m.archivo + ".part")

    private suspend fun FlowCollector<Progreso>.copiar(entrada: InputStream, destino: File, desde: Long, total: Long, anexar: Boolean) {
        var llevados = desde
        var ultimoAviso = -1L
        java.io.FileOutputStream(destino, anexar).use { salida ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = entrada.read(buf)
                if (n < 0) break
                salida.write(buf, 0, n)
                llevados += n
                val mb = llevados / (8 * 1024 * 1024)   // avisa cada 8 MB
                if (mb != ultimoAviso) { ultimoAviso = mb; emit(Progreso.Bajando(llevados, total)) }
            }
        }
        emit(Progreso.Bajando(llevados, total))
    }

    private suspend fun FlowCollector<Progreso>.verificarYTerminar(m: ModeloInfo) {
        emit(Progreso.Verificando)
        val parte = parte(m)
        if (sha256(parte) != m.sha256) {
            parte.delete()
            emit(Progreso.Fallo("el archivo quedó dañado; vuelve a intentarlo"))
            return
        }
        ruta(m).delete()
        if (!parte.renameTo(ruta(m))) {
            emit(Progreso.Fallo("no pude guardar el modelo"))
            return
        }
        emit(Progreso.Listo)
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { entrada ->
            val buf = ByteArray(1024 * 1024)
            while (true) {
                val n = entrada.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
