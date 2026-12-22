package com.fenixasistente.pc.datos

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.DatoDao
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.NotaDao
import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.datos.RecordatorioDao
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Notas, datos y recordatorios del PC en un archivo JSON (son pocos: no hace falta una base de datos).
 * Cada cambio reescribe el archivo de forma atómica (temporal + renombrar). Si el archivo está dañado,
 * se aparta como `.danado` y se empieza de cero, en vez de impedir que Fénix abra.
 */
class AlmacenJson(private val archivo: File) {
    private val candado = Mutex()
    private val notasL = mutableListOf<Nota>()
    private val datosL = mutableListOf<Dato>()
    private val recordatoriosL = mutableListOf<Recordatorio>()
    private var siguienteId = 1L
    private var congelado = false

    init { cargar() }

    private fun cargar() {
        if (!archivo.exists()) return
        try {
            val o = Json.parseToJsonElement(archivo.readText()).jsonObject
            fun lista(k: String) = o[k]?.jsonArray.orEmpty().map { it.jsonObject }
            fun JsonObject.l(k: String) = getValue(k).jsonPrimitive.long
            fun JsonObject.t(k: String) = getValue(k).jsonPrimitive.content
            lista("notas").forEach { notasL += Nota(it.l("id"), it.t("texto"), it.l("creada")) }
            lista("datos").forEach { datosL += Dato(it.l("id"), it.t("texto"), it.l("creado")) }
            lista("recordatorios").forEach {
                recordatoriosL += Recordatorio(it.l("id"), it.t("mensaje"), it.l("cuando"), it.getValue("hecho").jsonPrimitive.boolean)
            }
            siguienteId = maxOf(o["siguienteId"]?.jsonPrimitive?.long ?: 1L,
                (notasL.map { it.id } + datosL.map { it.id } + recordatoriosL.map { it.id }).maxOrNull()?.plus(1) ?: 1L)
        } catch (e: Exception) {
            notasL.clear(); datosL.clear(); recordatoriosL.clear(); siguienteId = 1L
            archivo.renameTo(File(archivo.path + ".danado"))
            System.err.println("datos.json estaba dañado; lo aparté como datos.json.danado (${e.message})")
        }
    }

    /**
     * Desde aquí no se escribe más en disco: al restaurar una copia, lo que Fénix tiene en memoria es el
     * estado viejo y taparía el recuperado. Espera a la escritura que esté en marcha.
     */
    @Synchronized
    fun congelar() { congelado = true }

    @Synchronized
    private fun guardar() {
        if (congelado) return
        val o = buildJsonObject {
            put("siguienteId", siguienteId)
            put("notas", JsonArray(notasL.map { buildJsonObject { put("id", it.id); put("texto", it.texto); put("creada", it.creada) } }))
            put("datos", JsonArray(datosL.map { buildJsonObject { put("id", it.id); put("texto", it.texto); put("creado", it.creado) } }))
            put("recordatorios", JsonArray(recordatoriosL.map {
                buildJsonObject { put("id", it.id); put("mensaje", it.mensaje); put("cuando", it.cuando); put("hecho", JsonPrimitive(it.hecho)) }
            }))
        }
        archivo.parentFile?.mkdirs()
        val tmp = File(archivo.path + ".tmp")
        tmp.writeText(o.toString())
        Files.move(tmp.toPath(), archivo.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private suspend fun <T> cambio(bloque: () -> T): T = candado.withLock { bloque().also { guardar() } }
    private suspend fun <T> lectura(bloque: () -> T): T = candado.withLock { bloque() }
    private fun nuevoId() = siguienteId++

    val notas: NotaDao = object : NotaDao {
        override suspend fun insertar(n: Nota) = cambio { nuevoId().also { notasL += n.copy(id = it) } }
        override suspend fun todos() = lectura { notasL.sortedWith(compareByDescending<Nota> { it.creada }.thenByDescending { it.id }) }
        override suspend fun borrar(id: Long) { cambio { notasL.removeAll { it.id == id } } }
    }

    val datos: DatoDao = object : DatoDao {
        override suspend fun insertar(d: Dato) = cambio { nuevoId().also { datosL += d.copy(id = it) } }
        override suspend fun todos() = lectura { datosL.sortedWith(compareByDescending<Dato> { it.creado }.thenByDescending { it.id }) }
        override suspend fun borrar(id: Long) { cambio { datosL.removeAll { it.id == id } } }
    }

    val recordatorios: RecordatorioDao = object : RecordatorioDao {
        override suspend fun insertar(r: Recordatorio) = cambio { nuevoId().also { recordatoriosL += r.copy(id = it) } }
        override suspend fun todos() =
            lectura { recordatoriosL.sortedWith(compareByDescending<Recordatorio> { it.cuando }.thenByDescending { it.id }) }
        override suspend fun borrar(id: Long) { cambio { recordatoriosL.removeAll { it.id == id } } }
        override suspend fun pendientes() = lectura { recordatoriosL.filter { !it.hecho }.sortedBy { it.cuando } }
        override suspend fun marcarHecho(id: Long) {
            cambio { recordatoriosL.replaceAll { if (it.id == id) it.copy(hecho = true) else it } }
        }
    }
}
