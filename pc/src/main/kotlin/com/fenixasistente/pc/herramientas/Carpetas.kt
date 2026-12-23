package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.archivos.CarpetaUsuario
import com.fenixasistente.pc.archivos.Ejecutor
import com.fenixasistente.pc.archivos.Escaner
import com.fenixasistente.pc.archivos.Informe
import com.fenixasistente.pc.archivos.Paso
import com.fenixasistente.pc.archivos.Planeado
import com.fenixasistente.pc.archivos.ZonaLibre
import com.fenixasistente.pc.archivos.Zonas
import com.fenixasistente.pc.archivos.buscarPorNombre
import com.fenixasistente.pc.archivos.firma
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
    .replace(Regex("\\s+"), " ").trim().removePrefix("fenix ")
    .removeSuffix(" por favor").removeSuffix(" per favore").removeSuffix(" s il te plait").removeSuffix(" please").trim()

/**
 * Para los atajos: solo si la carpeta existe con ese nombre exacto («organiza mis descargas»); si no («ordena una
 * pizza», «limpia la pantalla»), decide el modelo.
 */
private fun carpetaExiste(zonas: suspend () -> Zonas, dicho: String): Boolean =
    runCatching { runBlocking(Dispatchers.IO) { zonas().carpetaPorNombre(dicho, exacta = true) } != null }.getOrDefault(false)

private fun argumentos(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

/** «Listo.» más lo que hubo que saltar o renombrar. */
private fun contar(inf: Informe, hecho: String, idioma: IdiomaActual): String = buildString {
    append(hecho)
    if (inf.renombrados.isNotEmpty()) {
        val n = inf.renombrados.first().second
        append(idioma.t(" Le puse «$n» porque ya había uno con ese nombre.", " L'ho chiamato «$n» perché ce n'era già uno con quel nome.",
            " Je l'ai appelé « $n » parce qu'il y en avait déjà un avec ce nom.", " I named it \"$n\" because there was already one with that name."))
    }
    if (inf.saltados.isNotEmpty()) {
        val n = inf.saltados.size
        val uno = inf.saltados[0]
        append(if (n == 1) idioma.t(" $uno no lo toqué porque cambió.", " $uno non l'ho toccato perché è cambiato.",
            " Je n'ai pas touché à $uno parce qu'il a changé.", " I didn't touch $uno because it changed.")
        else idioma.t(" $n no los toqué porque cambiaron.", " $n non li ho toccati perché sono cambiati.",
            " Je n'ai pas touché à $n parce qu'ils ont changé.", " I didn't touch $n because they changed."))
    }
}

private fun confirmar(pasos: List<Paso>, home: File, lectura: String, ejecutor: Ejecutor, descripcion: String,
                      idioma: IdiomaActual, sinPreguntar: SinPreguntar = SinPreguntar.NUNCA, ajeno: Boolean = false,
                      hecho: (Informe) -> String) =
    ResultadoHerramienta.Confirmar(AccionPendiente(tarjetaPasos(pasos, home, idioma.valor), lectura, sinPreguntar = sinPreguntar, ajeno = ajeno) {
        val inf = withContext(Dispatchers.IO) { ejecutor.ejecutar(pasos, descripcion) }
        contar(inf, hecho(inf), idioma)
    })

/** Al momento solo si todo el plan es de sueltos entre las carpetas libres; si no se puede saber, se pregunta. */
private suspend fun sinPreguntar(libre: () -> ZonaLibre?, pasos: List<Paso>): SinPreguntar = withContext(Dispatchers.IO) {
    if (runCatching { libre()?.permite(pasos) == true }.getOrDefault(false)) SinPreguntar.AL_MOMENTO else SinPreguntar.NUNCA
}

/** «No encontré la carpeta X.» en el idioma. */
private fun sinCarpeta(idioma: IdiomaActual, x: String) = ResultadoHerramienta.Error(idioma.t("No encontré la carpeta $x.",
    "Non ho trovato la cartella $x.", "Je n'ai pas trouvé le dossier $x.", "I couldn't find the folder $x."))

private val ESCANEAR = mapOf(
    Idioma.ES to listOf(
        Regex("^(?:revisa|escanea|analiza|limpia)(?: mis| los| todos mis)? (?:archivos|carpetas)$"),
        Regex("^(?:busca|encuentra|buscame)(?: los| mis)? (?:archivos )?(?:repetidos|basura)$"),
    ),
    Idioma.IT to listOf(
        Regex("^(?:controlla|analizza|scansiona|pulisci)(?: i miei| i| tutti i miei| le mie)? (?:file|cartelle)$"),
        Regex("^(?:trova|cerca)(?: i)? (?:file )?(?:doppi|doppioni|spazzatura)$"),
    ),
    Idioma.FR to listOf(
        Regex("^(?:analyse|verifie|scanne|nettoie)(?: mes| les| tous mes)? (?:fichiers|dossiers)$"),
        Regex("^(?:trouve|cherche)(?: les| mes)? (?:fichiers )?(?:en double|doublons|inutiles)$"),
    ),
    Idioma.EN to listOf(
        Regex("^(?:scan|check|analyze|clean up|clean)(?: my| all my| the)? (?:files|folders)$"),
        Regex("^(?:find|look for|search for)(?: my| the)? (?:duplicate files|duplicates|junk|junk files)$"),
    ),
)
private val LIMPIA = mapOf(
    Idioma.ES to Regex("^limpia (?:la carpeta (?:de )?|mis |mi |la |el )?(.+)$"),
    Idioma.IT to Regex("^(?:pulisci|svuota) (?:la cartella (?:dei |delle |di )?|i miei |le mie |il mio |la mia |i |il |la |lo |le )?(.+)$"),
    Idioma.FR to Regex("^(?:nettoie|vide) (?:le dossier (?:des |de )?|mes |mon |ma |les |le |la |l )?(.+)$"),
    Idioma.EN to Regex("^(?:clean up|clean|tidy up) (?:the folder |my |the )?(.+?)(?: folder)?$"),
)

/** Revisa las carpetas buscando repetidos y basura, y con el «sí» los manda a la papelera. */
class HerramientaEscanear(
    private val zonas: suspend () -> Zonas,
    private val ejecutor: Ejecutor,
    private val escaner: (Zonas) -> Escaner = { Escaner(it) },
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "escanear_archivos"
    override val descripcion = "Busca archivos repetidos y basura en las carpetas del usuario para mandarlos a la papelera."
    override val parametros = mapOf("carpeta" to "solo esta carpeta (opcional)")
    override val opcionales = setOf("carpeta")
    override fun aviso(args: JsonObject) =
        idioma.t("Revisando tus archivos.", "Controllo i tuoi file.", "Je vérifie tes fichiers.", "Checking your files.")

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, porIdioma { t, i ->
        val s = normalizar(t)
        if (ESCANEAR.getValue(i).any { it.matches(s) }) argumentos()
        else LIMPIA.getValue(i).matchEntire(s)?.groupValues?.get(1)?.takeIf { carpetaExiste(zonas, it) }?.let { argumentos("carpeta" to it) }
    })?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val z = zonas()
        val pedida = args.texto("carpeta")
        val raices = if (pedida != null) listOf(z.carpetaPorNombre(pedida) ?: return sinCarpeta(idioma, pedida))
        else z.zonaEscaneo().ifEmpty {
            return ResultadoHerramienta.Error(idioma.t("No encontré tus carpetas de usuario.", "Non ho trovato le tue cartelle utente.",
                "Je n'ai pas trouvé tes dossiers personnels.", "I couldn't find your user folders."))
        }
        val e = withContext(Dispatchers.IO) { escaner(z).escanear(raices) }
        val v = idioma.valor
        if (e.hallazgos.isEmpty()) return ResultadoHerramienta.Ok(lecturaEscaneo(e, v))
        // Tamaño y fecha se toman ahora, al hacer el plan: si algo cambia antes del «sí», no se toca.
        val pasos = withContext(Dispatchers.IO) { pasosLimpieza(e) }
        // La tarjeta lleva los nombres hallados en el disco: marca la conversación.
        return ResultadoHerramienta.Confirmar(AccionPendiente(tarjetaEscaneo(e, z.home, v), lecturaEscaneo(e, v), ajeno = true) {
            val inf = withContext(Dispatchers.IO) { ejecutor.ejecutar(pasos, "limpieza") }
            val n = inf.hechos
            contar(inf, idioma.t("Listo: mandé $n a la papelera.", "Fatto: ne ho spostati $n nel cestino.",
                "C'est fait : j'en ai mis $n à la corbeille.", "Done: I moved $n to the trash."), idioma)
        })
    }
}

private val ORGANIZA = mapOf(
    Idioma.ES to Regex("^(?:organiza|ordena|organizame)(?: la carpeta(?: de)?| mis| mi| la| el)? (.+)$"),
    Idioma.IT to Regex("^(?:organizza|riordina|ordina|sistema)(?: la cartella(?: dei| delle| di)?| i miei| le mie| il mio| la mia| i| il| la| lo| le)? (.+)$"),
    Idioma.FR to Regex("^(?:range|organise|trie)(?: le dossier(?: des| de)?| mes| mon| ma| les| le| la| l)? (.+)$"),
    // Sin «organise»: es francés también, y «organise le bureau» es una orden en francés.
    Idioma.EN to Regex("^(?:organize|sort|tidy)(?: the folder| my| the)? (.+?)(?: folder)?$"),
)

/** Ordena los archivos sueltos de una carpeta en subcarpetas por tipo. */
class HerramientaOrganizar(
    private val zonas: suspend () -> Zonas,
    private val ejecutor: Ejecutor,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val libre: () -> ZonaLibre? = { null },
) : Herramienta {
    override val nombre = "organizar_carpeta"
    override val descripcion = "Ordena los archivos sueltos de una carpeta en subcarpetas por tipo (Imágenes, Documentos…)."
    override val parametros = mapOf("carpeta" to "qué carpeta ordenar")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, porIdioma { t, i ->
        ORGANIZA.getValue(i).matchEntire(normalizar(t))?.groupValues?.get(1)
            ?.takeIf { carpetaExiste(zonas, it) }?.let { argumentos("carpeta" to it) }
    })?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pedida = args.texto("carpeta") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué carpeta ordeno?",
            "Quale cartella riordino?", "Quel dossier je range ?", "Which folder should I sort?"))
        val z = zonas()
        val dir = z.carpetaPorNombre(pedida) ?: return sinCarpeta(idioma, pedida)
        return when (val p = withContext(Dispatchers.IO) { planOrganizar(dir, z, idioma.valor) }) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> {
                val n = p.pasos.count { it is Paso.Mover }
                val d = dir.name
                val lectura = if (n == 1) idioma.t("¿Ordeno el archivo suelto de $d en carpetas por tipo?",
                    "Riordino il file sparso di $d in cartelle per tipo?", "Je range le fichier en vrac de $d dans des dossiers par type ?",
                    "Should I sort the loose file in $d into folders by type?")
                else idioma.t("¿Ordeno los $n archivos sueltos de $d en carpetas por tipo?",
                    "Riordino i $n file sparsi di $d in cartelle per tipo?", "Je range les $n fichiers en vrac de $d dans des dossiers par type ?",
                    "Should I sort the $n loose files in $d into folders by type?")
                // La tarjeta lleva los nombres que hay en la carpeta (una descarga los puso): marca la conversación.
                confirmar(p.pasos, z.home, lectura, ejecutor, "organizar", idioma, sinPreguntar(libre, p.pasos), ajeno = true) {
                    val cosas = it.pasos(idioma)
                    idioma.t("Listo, ordené $cosas en $d.", "Fatto, ho riordinato $cosas in $d.", "C'est fait, j'ai rangé $cosas dans $d.",
                        "Done, I sorted $cosas in $d.")
                }
            }
        }
    }
}

private fun Informe.pasos(idioma: IdiomaActual) =
    if (hechos == 1) idioma.t("1 cosa", "1 cosa", "1 chose", "1 thing") else idioma.t("$hechos cosas", "$hechos cose", "$hechos choses", "$hechos things")

/** Cuando el nombre dicho encaja con varios archivos: cuáles eran y qué se pidió, por un par de minutos. */
class EleccionArchivo(private val reloj: () -> Long = System::currentTimeMillis) {
    private var pendiente: Triple<String, List<File>, JsonObject>? = null
    private var desde = 0L
    fun guardar(duenio: String, candidatos: List<File>, args: JsonObject) { pendiente = Triple(duenio, candidatos, args); desde = reloj() }
    fun de(duenio: String) = pendiente?.takeIf { it.first == duenio && reloj() - desde < 120_000 }
    fun olvidar() { pendiente = null }
}

private val ELECCION = mapOf(
    Idioma.ES to Regex("^(?:el |la )?(?:numero )?(1|2|3|uno|dos|tres|primero|segundo|tercero|primera|segunda|tercera)$"),
    Idioma.IT to Regex("^(?:il |la |lo )?(?:numero )?(1|2|3|uno|due|tre|primo|prima|secondo|seconda|terzo|terza)$"),
    Idioma.FR to Regex("^(?:le |la )?(?:numero )?(1|2|3|un|une|deux|trois|premier|premiere|deuxieme|second|seconde|troisieme)$"),
    Idioma.EN to Regex("^(?:the )?(?:number )?(1|2|3|one|two|three|first|second|third)(?: one)?$"),
)
private fun numero(s: String) = when (s) {
    "1", "uno", "primero", "primera", "primo", "prima", "un", "une", "premier", "premiere", "one", "first" -> 1
    "2", "dos", "segundo", "segunda", "due", "secondo", "seconda", "deux", "deuxieme", "second", "seconde", "two" -> 2
    else -> 3
}

/** Base de mover y renombrar: encontrar el archivo por su nombre dicho y, si hay varios, preguntar cuál. */
abstract class HerramientaConArchivo(
    protected val zonas: suspend () -> Zonas,
    protected val ejecutor: Ejecutor,
    private val eleccion: EleccionArchivo,
    protected val idioma: IdiomaActual,
) : Herramienta {
    protected abstract suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? {
        if (eleccion.de(nombre) == null) return null
        return coincidir(texto, idiomas, porIdioma { t, i ->
            ELECCION.getValue(i).matchEntire(normalizar(t))?.let { argumentos("eleccion" to numero(it.groupValues[1]).toString()) }
        })?.let { (v, i) -> Atajo(v, i) }
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val z = zonas()
        args.texto("eleccion")?.let { n ->
            val (_, candidatos, pedido) = eleccion.de(nombre) ?: return ResultadoHerramienta.Error(idioma.t(
                "Dime otra vez qué archivo.", "Dimmi di nuovo quale file.", "Redis-moi quel fichier.", "Tell me again which file."))
            val f = candidatos.getOrNull(n.toInt() - 1) ?: return ResultadoHerramienta.Error(idioma.t(
                "No tengo el número $n.", "Non ho il numero $n.", "Je n'ai pas le numéro $n.", "I don't have number $n."))
            eleccion.olvidar()
            return conArchivo(f, pedido, z)
        }
        val dicho = args.texto("nombre") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué archivo?", "Quale file?", "Quel fichier ?", "Which file?"))
        val donde = z.zonaEscaneo() + listOfNotNull(args.texto("desde")?.let { z.carpetaPorNombre(it) })
        val sueltos = z.home.listFiles()?.toList().orEmpty()
        val hallados = withContext(Dispatchers.IO) { buscarPorNombre(dicho, donde, z, sueltos = sueltos) }
        return when (hallados.size) {
            0 -> ResultadoHerramienta.Error(idioma.t("No encontré «$dicho».", "Non ho trovato «$dicho».", "Je n'ai pas trouvé « $dicho ».",
                "I couldn't find \"$dicho\"."))
            1 -> { eleccion.olvidar(); conArchivo(hallados[0], args, z) }
            else -> {
                eleccion.guardar(nombre, hallados, args)
                val en = idioma.t("en", "in", "dans", "in")
                val lista = hallados.withIndex().joinToString(", ") { (i, f) ->
                    "${i + 1}) ${f.name} ($en ${f.parentFile.name})"
                }
                val n = hallados.size
                // Los nombres de archivo pueden venir de fuera (una descarga): se dicen tal cual, pero marcan la conversación.
                ResultadoHerramienta.Ok(idioma.t("Encontré $n: $lista. ¿Cuál?", "Ne ho trovati $n: $lista. Quale?",
                    "J'en ai trouvé $n : $lista. Lequel ?", "I found $n: $lista. Which one?"), ajeno = true)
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

class HerramientaMover(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo, idioma: IdiomaActual = IdiomaActual(),
                       private val libre: () -> ZonaLibre? = { null }) :
    HerramientaConArchivo(zonas, ejecutor, eleccion, idioma) {
    override val nombre = "mover_archivo"
    override val descripcion = "Mueve un archivo o carpeta del usuario a otra carpeta."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "destino" to "la carpeta a donde va",
        "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Mueve el pdf del icetex a Documentos" to """{"nombre": "pdf del icetex", "destino": "Documentos"}""")

    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta {
        val destino = args.texto("destino") ?: return ResultadoHerramienta.Error(idioma.t("¿A qué carpeta lo muevo?",
            "In quale cartella lo sposto?", "Dans quel dossier je le déplace ?", "Which folder should I move it to?"))
        if (esPapelera(destino)) return planPapelera(f, z, ejecutor, idioma)
        val dir = z.carpetaPorNombre(destino)
            ?: File(carpetaParaTipo(f, z) ?: return sinCarpeta(idioma, destino), destino.trim())
        return when (val p = planMover(f, dir, zonas = z, idioma = idioma.valor)) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> {
                val (a, d, padre) = Triple(f.name, dir.name, dir.parentFile.name)
                val lectura = if (p.pasos.any { it is Paso.CrearCarpeta })
                    idioma.t("¿Creo la carpeta $d en $padre y muevo $a ahí?", "Creo la cartella $d in $padre e ci sposto $a?",
                        "Je crée le dossier $d dans $padre et j'y déplace $a ?", "Should I create the folder $d in $padre and move $a there?")
                else idioma.t("¿Muevo $a a $d?", "Sposto $a in $d?", "Je déplace $a dans $d ?", "Should I move $a to $d?")
                confirmar(p.pasos, z.home, lectura, ejecutor, "mover", idioma, sinPreguntar(libre, p.pasos)) {
                    if (it.hechos > 0) idioma.t("Listo, moví $a a $d.", "Fatto, ho spostato $a in $d.", "C'est fait, j'ai déplacé $a dans $d.",
                        "Done, I moved $a to $d.")
                    else idioma.t("No pude mover $a.", "Non sono riuscito a spostare $a.", "Je n'ai pas pu déplacer $a.", "I couldn't move $a.")
                }
            }
        }
    }
}

class HerramientaRenombrar(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo, idioma: IdiomaActual = IdiomaActual(),
                           private val libre: () -> ZonaLibre? = { null }) :
    HerramientaConArchivo(zonas, ejecutor, eleccion, idioma) {
    override val nombre = "renombrar_archivo"
    override val descripcion = "Le cambia el nombre a un archivo o carpeta del usuario."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "nuevo" to "el nombre nuevo",
        "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Cámbiale el nombre a foto1 por playa" to """{"nombre": "foto1", "nuevo": "playa"}""")

    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas): ResultadoHerramienta {
        val pedido = args.texto("nuevo") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué nombre le pongo?",
            "Che nome gli do?", "Quel nom je lui donne ?", "What name should I give it?"))
        val ext = partirNombre(f.name).second
        val nuevo = if (f.isFile && partirNombre(pedido).second.isEmpty()) pedido + ext else pedido
        return when (val p = planMover(f, f.parentFile, nuevo, z, idioma.valor)) {
            is Planeado.Rechazado -> ResultadoHerramienta.Error(p.motivo)
            is Planeado.Listo -> {
                val a = f.name
                val lectura = idioma.t("¿Le cambio el nombre a $a por $nuevo?", "Rinomino $a in $nuevo?", "Je renomme $a en $nuevo ?",
                    "Should I rename $a to $nuevo?")
                confirmar(p.pasos, z.home, lectura, ejecutor, "renombrar", idioma, sinPreguntar(libre, p.pasos)) {
                    if (it.hechos > 0) idioma.t("Listo, ahora se llama $nuevo.", "Fatto, ora si chiama $nuevo.",
                        "C'est fait, maintenant il s'appelle $nuevo.", "Done, now it's called $nuevo.")
                    else idioma.t("No pude cambiarle el nombre a $a.", "Non sono riuscito a rinominare $a.", "Je n'ai pas pu renommer $a.",
                        "I couldn't rename $a.")
                }
            }
        }
    }
}

// La papelera en los cuatro idiomas: «la papelera», «the trash/bin», «la corbeille/poubelle», «il cestino».
private val PAPELERA = Regex(
    "^(?:(?:a )?la |(?:to |in )?the |(?:dans )?la |(?:nel |il ))?" +
        "(?:papelera|basura|caneca|reciclaje|trash|trash can|bin|recycle bin|garbage|corbeille|poubelle|cestino)$",
)
private fun esPapelera(destino: String) = PAPELERA.matches(normalizar(destino))

private fun planPapelera(f: File, z: Zonas, ejecutor: Ejecutor, idioma: IdiomaActual): ResultadoHerramienta {
    val a = f.name
    if (!z.movible(f)) return ResultadoHerramienta.Error(idioma.t(
        "$a no lo puedo botar: es de un programa, está oculto o fuera de tu carpeta.",
        "$a non posso buttarlo: è di un programma, è nascosto o fuori dalla tua cartella.",
        "Je ne peux pas jeter $a : il appartient à un programme, il est caché ou hors de ton dossier.",
        "I can't throw $a away: it belongs to a program, it's hidden, or it's outside your folder.",
    ))
    val paso = Paso.Papelera(f.path, firma(f), carpetaEntera = f.isDirectory)
    val lectura = idioma.t("¿Mando $a a la papelera?", "Sposto $a nel cestino?", "Je mets $a à la corbeille ?", "Move $a to the trash?")
    return confirmar(listOf(paso), z.home, lectura, ejecutor, "papelera", idioma) {
        if (it.hechos > 0) idioma.t("Listo, mandé $a a la papelera.", "Fatto, ho spostato $a nel cestino.",
            "C'est fait, j'ai mis $a à la corbeille.", "Done, I moved $a to the trash.")
        else idioma.t("No pude mandar $a a la papelera.", "Non sono riuscito a spostare $a nel cestino.",
            "Je n'ai pas pu mettre $a à la corbeille.", "I couldn't move $a to the trash.")
    }
}

/** Manda un archivo o carpeta a la papelera de GNOME (se puede sacar de ahí o con «deshaz»). */
class HerramientaPapelera(zonas: suspend () -> Zonas, ejecutor: Ejecutor, eleccion: EleccionArchivo, idioma: IdiomaActual = IdiomaActual()) :
    HerramientaConArchivo(zonas, ejecutor, eleccion, idioma) {
    override val nombre = "mandar_a_papelera"
    override val descripcion = "Borra un archivo o carpeta del usuario mandándolo a la papelera."
    override val parametros = mapOf("nombre" to "el archivo, como lo dijo", "desde" to "carpeta donde está (opcional)")
    override val opcionales = setOf("desde")
    override val ejemplos = listOf("Borra el archivo user1.dat" to """{"nombre": "user1.dat"}""")
    override suspend fun conArchivo(f: File, args: JsonObject, z: Zonas) = planPapelera(f, z, ejecutor, idioma)
}

/** Dónde crear algo: la carpeta dicha o Documentos; si no está, el error para decir. */
private fun base(z: Zonas, en: String?, idioma: IdiomaActual): Pair<File?, ResultadoHerramienta.Error?> {
    if (en != null) return z.carpetaPorNombre(en).let { it to (if (it == null) sinCarpeta(idioma, en) else null) }
    val doc = z.usuario[CarpetaUsuario.DOCUMENTOS]
    return doc to (if (doc == null) ResultadoHerramienta.Error(idioma.t("No encontré tu carpeta de Documentos.",
        "Non ho trovato la tua cartella Documenti.", "Je n'ai pas trouvé ton dossier Documents.", "I couldn't find your Documents folder."))
    else null)
}

private fun nombreNoSirve(idioma: IdiomaActual, n: String) = ResultadoHerramienta.Error(idioma.t("Ese nombre no sirve: $n.",
    "Quel nome non va bene: $n.", "Ce nom ne marche pas : $n.", "That name won't work: $n."))

private fun yaExiste(idioma: IdiomaActual, n: String, d: String) = ResultadoHerramienta.Error(idioma.t("Ya existe $n en $d.",
    "Esiste già $n in $d.", "$n existe déjà dans $d.", "$n already exists in $d."))

private fun nombreValido(n: String) = n.isNotBlank() && '/' !in n && !n.startsWith(".")

class HerramientaCrearCarpeta(
    private val zonas: suspend () -> Zonas,
    private val ejecutor: Ejecutor,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "crear_carpeta"
    override val descripcion = "Crea una carpeta nueva (por defecto en Documentos)."
    override val parametros = mapOf("nombre" to "nombre de la carpeta", "en" to "dentro de qué carpeta (opcional)")
    override val opcionales = setOf("en")
    override val ejemplos = listOf("Crea una carpeta Facturas en Documentos" to """{"nombre": "Facturas", "en": "Documentos"}""")

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val n = args.texto("nombre") ?: return ResultadoHerramienta.Error(idioma.t("¿Cómo se llama la carpeta?",
            "Come si chiama la cartella?", "Comment s'appelle le dossier ?", "What's the folder called?"))
        if (!nombreValido(n)) return nombreNoSirve(idioma, n)
        val z = zonas()
        val (dir, error) = base(z, args.texto("en"), idioma)
        if (dir == null) return error!!
        val f = File(dir, n)
        val d = dir.name
        if (f.exists()) return yaExiste(idioma, n, d)
        if (!z.tocable(f)) return ResultadoHerramienta.Error(idioma.t("Ahí no puedo crear carpetas.", "Lì non posso creare cartelle.",
            "Je ne peux pas créer de dossiers ici.", "I can't create folders there."))
        val lectura = idioma.t("¿Creo la carpeta $n en $d?", "Creo la cartella $n in $d?", "Je crée le dossier $n dans $d ?",
            "Should I create the folder $n in $d?")
        return confirmar(listOf(Paso.CrearCarpeta(f.path)), z.home, lectura, ejecutor, "crear", idioma) {
            if (it.hechos > 0) idioma.t("Listo, creé la carpeta $n.", "Fatto, ho creato la cartella $n.", "C'est fait, j'ai créé le dossier $n.",
                "Done, I created the folder $n.")
            else idioma.t("La carpeta $n ya existía.", "La cartella $n esisteva già.", "Le dossier $n existait déjà.", "The folder $n already existed.")
        }
    }
}

class HerramientaCrearArchivo(
    private val zonas: suspend () -> Zonas,
    private val ejecutor: Ejecutor,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "crear_archivo"
    override val descripcion = "Crea un archivo de texto nuevo con lo que el usuario dicte (por defecto en Documentos)."
    override val parametros = mapOf("nombre" to "nombre del archivo", "contenido" to "el texto que lleva",
        "en" to "dentro de qué carpeta (opcional)")
    override val opcionales = setOf("en", "contenido")
    override val ejemplos = listOf(
        "Crea un archivo lista con leche, pan y huevos" to """{"nombre": "lista", "contenido": "leche, pan y huevos"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pedido = args.texto("nombre") ?: return ResultadoHerramienta.Error(idioma.t("¿Cómo se llama el archivo?",
            "Come si chiama il file?", "Comment s'appelle le fichier ?", "What's the file called?"))
        if (!nombreValido(pedido)) return nombreNoSirve(idioma, pedido)
        val n = if (partirNombre(pedido).second.isEmpty()) "$pedido.txt" else pedido
        val z = zonas()
        val (dir, error) = base(z, args.texto("en"), idioma)
        if (dir == null) return error!!
        val f = File(dir, n)
        val d = dir.name
        if (f.exists()) return yaExiste(idioma, n, d)
        if (!z.tocable(f)) return ResultadoHerramienta.Error(idioma.t("Ahí no puedo crear archivos.", "Lì non posso creare file.",
            "Je ne peux pas créer de fichiers ici.", "I can't create files there."))
        val contenido = args.texto("contenido")?.let { "$it\n" } ?: ""
        val lectura = idioma.t("¿Creo el archivo $n en $d?", "Creo il file $n in $d?", "Je crée le fichier $n dans $d ?",
            "Should I create the file $n in $d?")
        return confirmar(listOf(Paso.CrearArchivo(f.path, contenido)), z.home, lectura, ejecutor, "crear", idioma) {
            if (it.hechos > 0) idioma.t("Listo, creé $n.", "Fatto, ho creato $n.", "C'est fait, j'ai créé $n.", "Done, I created $n.")
            else idioma.t("No pude crear $n.", "Non sono riuscito a creare $n.", "Je n'ai pas pu créer $n.", "I couldn't create $n.")
        }
    }
}

private val DESHAZ = mapOf(
    Idioma.ES to Regex("^(?:deshaz|deshacer|deshazlo|desase|desaz)(?: eso| lo ultimo| la ultima| lo que hiciste)?$"),
    Idioma.IT to Regex("^annulla(?: quello| l ultima cosa| cio che hai fatto| quello che hai fatto)?$"),
    Idioma.FR to Regex("^(?:annule|defais)(?: ca| cela| la derniere chose| ce que tu as fait)?$"),
    Idioma.EN to Regex("^undo(?: that| it| the last thing| what you did)?$"),
)

/** Deshace la última operación con archivos; cada vez, la anterior. */
class HerramientaDeshacer(private val ejecutor: Ejecutor, private val zonas: suspend () -> Zonas,
                          private val idioma: IdiomaActual = IdiomaActual(),
                          private val libre: () -> ZonaLibre? = { null }) : Herramienta {
    override val nombre = "deshacer"
    override val descripcion = "Deshace la última operación con archivos (mover, ordenar, limpiar, crear)."
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, porIdioma { t, i ->
        if (DESHAZ.getValue(i).matches(normalizar(t))) argumentos() else null
    })?.let { (v, i) -> Atajo(v, i) }
    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val z = zonas()
        val por = withContext(Dispatchers.IO) { ejecutor.porDeshacer(z) }
        val pasos = por?.pasos
        // Sin nada que deshacer, o una entrada que se rechaza: no se toca ningún archivo, así que se dice y ya.
        if (pasos == null) return ResultadoHerramienta.Ok(withContext(Dispatchers.IO) { ejecutor.deshacer(z, idioma.valor, por) })
        // La vuelta se juzga como cualquier movimiento: de donde está ahora a donde estaba. Lo demás pregunta.
        val vuelta = withContext(Dispatchers.IO) {
            pasos.asReversed().map { if (it is Paso.Mover) Paso.Mover(it.destino, it.origen, firma(File(it.destino))) else it }
        }
        val resumen = pasos.asReversed().joinToString("\n") { p ->
            when (p) {
                is Paso.Mover -> "${corta(p.destino, z.home)} → ${corta(p.origen, z.home)}"
                is Paso.CrearCarpeta -> "✕ ${corta(p.ruta, z.home)}"
                is Paso.CrearArchivo -> "✕ ${corta(p.ruta, z.home)}"
                is Paso.Papelera -> "↩ ${corta(p.ruta, z.home)}"
            }
        }
        return ResultadoHerramienta.Confirmar(AccionPendiente(resumen, pregunta(pasos), sinPreguntar = sinPreguntar(libre, vuelta)) {
            withContext(Dispatchers.IO) { ejecutor.deshacer(z, idioma.valor, por) }
        })
    }

    private fun corta(ruta: String, home: File) = ruta.removePrefix(home.path + File.separator)

    /** Qué se va a deshacer, en una frase. */
    private fun pregunta(pasos: List<Paso>): String {
        val movidos = pasos.filterIsInstance<Paso.Mover>()
        val botados = pasos.filterIsInstance<Paso.Papelera>()
        if (movidos.size == 1 && botados.isEmpty()) {
            val de = File(movidos[0].destino)
            val a = File(movidos[0].origen)
            val (n, v, d) = Triple(de.name, a.name, a.parentFile.name)
            return if (de.parentFile == a.parentFile) idioma.t("¿Le devuelvo a $n su nombre, $v?", "Ridò a $n il suo nome, $v?",
                "Je redonne à $n son nom, $v ?", "Should I give $n back its name, $v?")
            else idioma.t("¿Devuelvo $v a $d?", "Riporto $v in $d?", "Je remets $v dans $d ?", "Should I put $v back in $d?")
        }
        val n = movidos.size
        if (n > 0) return idioma.t("¿Devuelvo $n archivos a su sitio?", "Rimetto $n file al loro posto?",
            "Je remets $n fichiers à leur place ?", "Should I put $n files back where they were?")
        if (botados.isNotEmpty()) {
            val una = File(botados[0].ruta).name
            val c = botados.size
            return if (c == 1) idioma.t("¿Saco $una de la papelera?", "Tolgo $una dal cestino?", "Je sors $una de la corbeille ?",
                "Should I take $una out of the trash?")
            else idioma.t("¿Saco $c cosas de la papelera?", "Tolgo $c cose dal cestino?", "Je sors $c choses de la corbeille ?",
                "Should I take $c things out of the trash?")
        }
        val creado = pasos.joinToString(", ") {
            when (it) {
                is Paso.CrearCarpeta -> File(it.ruta).name
                is Paso.CrearArchivo -> File(it.ruta).name
                else -> ""
            }
        }
        return idioma.t("¿Quito lo que creé: $creado?", "Tolgo quello che ho creato: $creado?", "J'enlève ce que j'ai créé : $creado ?",
            "Should I remove what I created: $creado?")
    }
}
