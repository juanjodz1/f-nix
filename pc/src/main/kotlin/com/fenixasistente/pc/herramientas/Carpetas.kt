package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.archivos.CarpetaUsuario
import com.fenixasistente.pc.archivos.Ejecutor
import com.fenixasistente.pc.archivos.Escaner
import com.fenixasistente.pc.archivos.Informe
import com.fenixasistente.pc.archivos.Paso
import com.fenixasistente.pc.archivos.Planeado
import com.fenixasistente.pc.archivos.Zonas
import com.fenixasistente.pc.archivos.buscarPorNombre
import com.fenixasistente.pc.archivos.lecturaEscaneo
import com.fenixasistente.pc.archivos.partirNombre
import com.fenixasistente.pc.archivos.pasosLimpieza
import com.fenixasistente.pc.archivos.planMover
import com.fenixasistente.pc.archivos.planOrganizar
import com.fenixasistente.pc.archivos.tarjetaEscaneo
import com.fenixasistente.pc.archivos.tarjetaPasos
import com.fenixasistente.pc.archivos.tipoDe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

private fun normalizar(texto: String) = simplificar(texto).replace(Regex("[^a-z0-9ñ ]"), " ")
    .replace(Regex("\\s+"), " ").trim().removePrefix("fenix ").removeSuffix(" por favor").trim()

/**
 * Para los atajos: solo si la carpeta existe con ese nombre exacto («organiza mis descargas»); si no («ordena una
 * pizza», «limpia la pantalla»), decide el modelo.
 */
private fun carpetaExiste(zonas: suspend () -> Zonas, dicho: String): Boolean =
    runCatching { runBlocking(Dispatchers.IO) { zonas().carpetaPorNombre(dicho, exacta = true) } != null }.getOrDefault(false)

private fun argumentos(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

/** «Listo.» más lo que hubo que saltar o renombrar. */
private fun contar(inf: Informe, hecho: String): String = buildString {
    append(hecho)
    if (inf.renombrados.isNotEmpty()) append(" Le puse «${inf.renombrados.first().second}» porque ya había uno con ese nombre.")
    if (inf.saltados.isNotEmpty()) {
        val n = inf.saltados.size
        append(if (n == 1) " ${inf.saltados[0]} no lo toqué porque cambió." else " $n no los toqué porque cambiaron.")
    }
}

private fun confirmar(pasos: List<Paso>, home: File, lectura: String, ejecutor: Ejecutor, descripcion: String,
                      hecho: (Informe) -> String) =
    ResultadoHerramienta.Confirmar(AccionPendiente(tarjetaPasos(pasos, home), lectura) {
        val inf = withContext(Dispatchers.IO) { ejecutor.ejecutar(pasos, descripcion) }
        contar(inf, hecho(inf))
    })

private val ESCANEAR = listOf(
    Regex("^(?:revisa|escanea|analiza|limpia)(?: mis| los| todos mis)? (?:archivos|carpetas)$"),
    Regex("^(?:busca|encuentra|buscame)(?: los| mis)? (?:archivos )?(?:repetidos|basura)$"),
)
private val LIMPIA = Regex("^limpia (?:la carpeta (?:de )?|mis |mi |la |el )?(.+)$")

/** Revisa las carpetas buscando repetidos y basura, y con el «sí» los manda a la papelera. */
class HerramientaEscanear(
    private val zonas: suspend () -> Zonas,
    private val ejecutor: Ejecutor,
    private val escaner: (Zonas) -> Escaner = { Escaner(it) },
) : Herramienta {
    override val nombre = "escanear_archivos"
    override val descripcion = "Busca archivos repetidos y basura en las carpetas del usuario para mandarlos a la papelera."
    override val parametros = mapOf("carpeta" to "solo esta carpeta (opcional)")
    override val opcionales = setOf("carpeta")
    override fun aviso(args: JsonObject) = "Revisando tus archivos."

    override fun atajo(texto: String): JsonObject? {
        val s = normalizar(texto)
        if (ESCANEAR.any { it.matches(s) }) return argumentos()
        return LIMPIA.matchEntire(s)?.groupValues?.get(1)?.takeIf { carpetaExiste(zonas, it) }?.let { argumentos("carpeta" to it) }
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val z = zonas()
        val pedida = args.texto("carpeta")
        val raices = if (pedida != null) listOf(z.carpetaPorNombre(pedida) ?: return ResultadoHerramienta.Error("No encontré la carpeta $pedida."))
        else z.zonaEscaneo().ifEmpty { return ResultadoHerramienta.Error("No encontré tus carpetas de usuario.") }
        val e = withContext(Dispatchers.IO) { escaner(z).escanear(raices) }
        if (e.hallazgos.isEmpty()) return ResultadoHerramienta.Ok(lecturaEscaneo(e))
        // Tamaño y fecha se toman ahora, al hacer el plan: si algo cambia antes del «sí», no se toca.
        val pasos = withContext(Dispatchers.IO) { pasosLimpieza(e) }
        return ResultadoHerramienta.Confirmar(AccionPendiente(tarjetaEscaneo(e, z.home), lecturaEscaneo(e)) {
            val inf = withContext(Dispatchers.IO) { ejecutor.ejecutar(pasos, "limpieza") }
            contar(inf, "Listo: mandé ${inf.hechos} a la papelera.")
        })
    }
}

private val ORGANIZA = Regex("^(?:organiza|ordena|organizame)(?: la carpeta(?: de)?| mis| mi| la| el)? (.+)$")

/** Ordena los archivos sueltos de una carpeta en subcarpetas por tipo. */
class HerramientaOrganizar(private val zonas: suspend () -> Zonas, private val ejecutor: Ejecutor) : Herramienta {
    override val nombre = "organizar_carpeta"
    override val descripcion = "Ordena los archivos sueltos de una carpeta en subcarpetas por tipo (Imágenes, Documentos…)."
    override val parametros = mapOf("carpeta" to "qué carpeta ordenar")
    override fun atajo(texto: String) = ORGANIZA.matchEntire(normalizar(texto))?.groupValues?.get(1)
        ?.takeIf { carpetaExiste(zonas, it) }?.let { argumentos("carpeta" to it) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pedida = args.texto("carpeta") ?: return ResultadoHerramienta.Error("¿Qué carpeta ordeno?")
        val z = zonas()
        val dir = z.carpetaPorNombre(pedida) ?: return ResultadoHerramienta.Error("No encontré la carpeta $pedida.")
        return when (val p = withContext(Dispatchers.IO) { planOrganizar(dir, z) }) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> {
                val n = p.pasos.count { it is Paso.Mover }
                val sueltos = if (n == 1) "el archivo suelto" else "los $n archivos sueltos"
                confirmar(p.pasos, z.home, "¿Ordeno $sueltos de ${dir.name} en carpetas por tipo?", ejecutor, "organizar") {
                    "Listo, ordené ${it.pasos()} en ${dir.name}."
                }
            }
        }
    }
}

private fun Informe.pasos() = if (hechos == 1) "1 cosa" else "$hechos cosas"

/** Cuando el nombre dicho encaja con varios archivos: cuáles eran y qué se pidió, por un par de minutos. */
class EleccionArchivo(private val reloj: () -> Long = System::currentTimeMillis) {
    private var pendiente: Triple<String, List<File>, JsonObject>? = null
    private var desde = 0L
    fun guardar(duenio: String, candidatos: List<File>, args: JsonObject) { pendiente = Triple(duenio, candidatos, args); desde = reloj() }
    fun de(duenio: String) = pendiente?.takeIf { it.first == duenio && reloj() - desde < 120_000 }
    fun olvidar() { pendiente = null }
}

private val ELECCION = Regex("^(?:el |la )?(?:numero )?(1|2|3|uno|dos|tres|primero|segundo|tercero|primera|segunda|tercera)$")
private fun numero(s: String) = when (s) {
    "1", "uno", "primero", "primera" -> 1
    "2", "dos", "segundo", "segunda" -> 2
    else -> 3
}

/** Base de mover y renombrar: encontrar el archivo por su nombre dicho y, si hay varios, preguntar cuál. */
abstract class HerramientaConArchivo(
    protected val zonas: suspend () -> Zonas,
    protected val ejecutor: Ejecutor,
    private val eleccion: EleccionArchivo,
) : Herramienta {
    protected abstract suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta

    override fun atajo(texto: String): JsonObject? {
        if (eleccion.de(nombre) == null) return null
        return ELECCION.matchEntire(normalizar(texto))?.let { argumentos("eleccion" to numero(it.groupValues[1]).toString()) }
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val z = zonas()
        args.texto("eleccion")?.let { n ->
            val (_, candidatos, pedido) = eleccion.de(nombre) ?: return ResultadoHerramienta.Error("Dime otra vez qué archivo.")
            val f = candidatos.getOrNull(n.toInt() - 1) ?: return ResultadoHerramienta.Error("No tengo el número $n.")
            eleccion.olvidar()
            return conArchivo(f, pedido, z)
        }
        val dicho = args.texto("nombre") ?: return ResultadoHerramienta.Error("¿Qué archivo?")
        val donde = z.zonaEscaneo() + listOfNotNull(args.texto("desde")?.let { z.carpetaPorNombre(it) })
        val sueltos = z.home.listFiles()?.toList().orEmpty()
        val hallados = withContext(Dispatchers.IO) { buscarPorNombre(dicho, donde, z, sueltos = sueltos) }
        return when (hallados.size) {
            0 -> ResultadoHerramienta.Error("No encontré «$dicho».")
            1 -> { eleccion.olvidar(); conArchivo(hallados[0], args, z) }
            else -> {
                eleccion.guardar(nombre, hallados, args)
                val lista = hallados.withIndex().joinToString(", ") { (i, f) ->
                    "${i + 1}) ${f.name} (en ${f.parentFile.name})"
                }
                ResultadoHerramienta.Ok("Encontré ${hallados.size}: $lista. ¿Cuál?")
            }
        }
    }
}

/** Carpeta de usuario donde crear una carpeta nueva para [f], según su tipo. */
private fun carpetaParaTipo(f: File, z: Zonas): File? = when (tipoDe(f)) {
    "Imágenes" -> z.usuario[CarpetaUsuario.IMAGENES]
    "Música" -> z.usuario[CarpetaUsuario.MUSICA]
    "Vídeos" -> z.usuario[CarpetaUsuario.VIDEOS]
    else -> null
} ?: z.usuario[CarpetaUsuario.DOCUMENTOS]

class HerramientaMover(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo) :
    HerramientaConArchivo(zonas, ejecutor, eleccion) {
    override val nombre = "mover_archivo"
    override val descripcion = "Mueve un archivo o carpeta del usuario a otra carpeta."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "destino" to "la carpeta a donde va",
        "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Mueve el pdf del icetex a Documentos" to """{"nombre": "pdf del icetex", "destino": "Documentos"}""")

    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta {
        val destino = args.texto("destino") ?: return ResultadoHerramienta.Error("¿A qué carpeta lo muevo?")
        if (esPapelera(destino)) return planPapelera(f, z, ejecutor)
        val dir = z.carpetaPorNombre(destino)
            ?: File(carpetaParaTipo(f, z) ?: return ResultadoHerramienta.Error("No encontré la carpeta $destino."), destino.trim())
        return when (val p = planMover(f, dir, zonas = z)) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> {
                val lectura = if (p.pasos.any { it is Paso.CrearCarpeta })
                    "¿Creo la carpeta ${dir.name} en ${dir.parentFile.name} y muevo ${f.name} ahí?"
                else "¿Muevo ${f.name} a ${dir.name}?"
                confirmar(p.pasos, z.home, lectura, ejecutor, "mover") { "Listo, moví ${f.name} a ${dir.name}." }
            }
        }
    }
}

class HerramientaRenombrar(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo) :
    HerramientaConArchivo(zonas, ejecutor, eleccion) {
    override val nombre = "renombrar_archivo"
    override val descripcion = "Le cambia el nombre a un archivo o carpeta del usuario."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "nuevo" to "el nombre nuevo",
        "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Cámbiale el nombre a foto1 por playa" to """{"nombre": "foto1", "nuevo": "playa"}""")

    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta {
        val pedido = args.texto("nuevo") ?: return ResultadoHerramienta.Error("¿Qué nombre le pongo?")
        val ext = partirNombre(f.name).second
        val nuevo = if (f.isFile && partirNombre(pedido).second.isEmpty()) pedido + ext else pedido
        return when (val p = planMover(f, f.parentFile, nuevo, z)) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> confirmar(p.pasos, z.home, "¿Le cambio el nombre a ${f.name} por $nuevo?", ejecutor, "renombrar") {
                "Listo, ahora se llama $nuevo."
            }
        }
    }
}

private val PAPELERA = Regex("^(?:la |a la )?(?:papelera|basura|caneca|trash|reciclaje)$")
private fun esPapelera(destino: String) = PAPELERA.matches(normalizar(destino))

private fun planPapelera(f: File, z: Zonas, ejecutor: Ejecutor): ResultadoHerramienta {
    if (!z.movible(f)) return ResultadoHerramienta.Error("${f.name} no lo puedo botar: es de un programa, está oculto o fuera de tu carpeta.")
    val paso = Paso.Papelera(f.path, com.fenixasistente.pc.archivos.firma(f), carpetaEntera = f.isDirectory)
    return confirmar(listOf(paso), z.home, "¿Mando ${f.name} a la papelera?", ejecutor, "papelera") {
        if (it.hechos > 0) "Listo, mandé ${f.name} a la papelera." else "No pude mandar ${f.name} a la papelera."
    }
}

/** Manda un archivo o carpeta a la papelera de GNOME (se puede sacar de ahí o con «deshaz»). */
class HerramientaPapelera(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo) :
    HerramientaConArchivo(zonas, ejecutor, eleccion) {
    override val nombre = "mandar_a_papelera"
    override val descripcion = "Borra un archivo o carpeta del usuario mandándolo a la papelera."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Borra el archivo user1.dat" to """{"nombre": "user1.dat"}""")
    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas) = planPapelera(f, z, ejecutor)
}

/** Dónde crear algo: la carpeta dicha o Documentos. */
private fun base(z: Zonas, en: String?): Pair<File?, String?> {
    if (en != null) return (z.carpetaPorNombre(en) to (if (z.carpetaPorNombre(en) == null) "No encontré la carpeta $en." else null))
    val doc = z.usuario[CarpetaUsuario.DOCUMENTOS]
    return doc to (if (doc == null) "No encontré tu carpeta de Documentos." else null)
}

private fun nombreValido(n: String) = n.isNotBlank() && '/' !in n && !n.startsWith(".")

class HerramientaCrearCarpeta(private val zonas: suspend () -> Zonas, private val ejecutor: Ejecutor) : Herramienta {
    override val nombre = "crear_carpeta"
    override val descripcion = "Crea una carpeta nueva (por defecto en Documentos)."
    override val parametros = mapOf("nombre" to "nombre de la carpeta", "en" to "dentro de qué carpeta (opcional)")
    override val opcionales = setOf("en")
    override val ejemplos = listOf("Crea una carpeta Facturas en Documentos" to """{"nombre": "Facturas", "en": "Documentos"}""")

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val n = args.texto("nombre") ?: return ResultadoHerramienta.Error("¿Cómo se llama la carpeta?")
        if (!nombreValido(n)) return ResultadoHerramienta.Error("Ese nombre no sirve: $n.")
        val z = zonas()
        val (dir, error) = base(z, args.texto("en"))
        if (dir == null) return ResultadoHerramienta.Error(error!!)
        val f = File(dir, n)
        if (f.exists()) return ResultadoHerramienta.Error("Ya existe $n en ${dir.name}.")
        if (!z.tocable(f)) return ResultadoHerramienta.Error("Ahí no puedo crear carpetas.")
        return confirmar(listOf(Paso.CrearCarpeta(f.path)), z.home, "¿Creo la carpeta $n en ${dir.name}?", ejecutor, "crear") {
            if (it.hechos > 0) "Listo, creé la carpeta $n." else "La carpeta $n ya existía."
        }
    }
}

class HerramientaCrearArchivo(private val zonas: suspend () -> Zonas, private val ejecutor: Ejecutor) : Herramienta {
    override val nombre = "crear_archivo"
    override val descripcion = "Crea un archivo de texto nuevo con lo que el usuario dicte (por defecto en Documentos)."
    override val parametros = mapOf("nombre" to "nombre del archivo", "contenido" to "el texto que lleva",
        "en" to "dentro de qué carpeta (opcional)")
    override val opcionales = setOf("en", "contenido")
    override val ejemplos = listOf(
        "Crea un archivo lista con leche, pan y huevos" to """{"nombre": "lista", "contenido": "leche, pan y huevos"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pedido = args.texto("nombre") ?: return ResultadoHerramienta.Error("¿Cómo se llama el archivo?")
        if (!nombreValido(pedido)) return ResultadoHerramienta.Error("Ese nombre no sirve: $pedido.")
        val n = if (partirNombre(pedido).second.isEmpty()) "$pedido.txt" else pedido
        val z = zonas()
        val (dir, error) = base(z, args.texto("en"))
        if (dir == null) return ResultadoHerramienta.Error(error!!)
        val f = File(dir, n)
        if (f.exists()) return ResultadoHerramienta.Error("Ya existe $n en ${dir.name}.")
        if (!z.tocable(f)) return ResultadoHerramienta.Error("Ahí no puedo crear archivos.")
        val contenido = args.texto("contenido")?.let { "$it\n" } ?: ""
        return confirmar(listOf(Paso.CrearArchivo(f.path, contenido)), z.home, "¿Creo el archivo $n en ${dir.name}?", ejecutor, "crear") {
            if (it.hechos > 0) "Listo, creé $n." else "No pude crear $n."
        }
    }
}

private val DESHAZ = Regex("^(?:deshaz|deshacer|deshazlo|desase|desaz)(?: eso| lo ultimo| la ultima| lo que hiciste)?$")

/** Deshace la última operación con archivos. */
class HerramientaDeshacer(private val ejecutor: Ejecutor) : Herramienta {
    override val nombre = "deshacer"
    override val descripcion = "Deshace la última operación con archivos (mover, ordenar, limpiar, crear)."
    override fun atajo(texto: String) = if (DESHAZ.matches(normalizar(texto))) argumentos() else null
    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta =
        ResultadoHerramienta.Ok(withContext(Dispatchers.IO) { ejecutor.deshacer() })
}
