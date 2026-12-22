package com.fenixasistente.pc.mejora

import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val LIMITE_CLAUDE_MS = 1_800_000L
private const val LIMITE_PRUEBAS_MS = 1_800_000L
private const val LIMITE_GIT_MS = 60_000L
private val ESTAMPA = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

/** Lo que nunca se toca al limpiar `mejoras/`. */
private val PERMANENTES = setOf("gradle", "ultima", "aviso.txt")

/** Variables que `git push` necesita para el acceso normal de Juan (agente SSH, llavero por D-Bus). */
private val VARIABLES_PUSH = listOf("SSH_AUTH_SOCK", "DBUS_SESSION_BUS_ADDRESS", "XDG_RUNTIME_DIR")

/**
 * La automejora: copia (un clon aparte) → Claude Code en una caja con red → comprobaciones (commits, archivos
 * protegidos, secretos) → pruebas en una caja sin red sobre una copia limpia del commit → esperar a que
 * Fénix esté libre → merge ff → push → aviso → reinicio. Una sola mejora a la vez.
 *
 * Todo git del host va con hooks y fsmonitor apagados y sin objetos de reemplazo. La caja de Claude solo ve su
 * clon; de él se trae (con fsck) la rama a `refs/mejora-tmp/<id>` y desde ahí todo usa ese hash.
 *
 * [entornoHost]: el entorno del que sale el entorno limpio (en las pruebas, para simular claves de API).
 */
class Mejorador(
    private val repo: File,
    private val datos: File,
    private val alcance: CoroutineScope,
    private val lanzador: Lanzador = LanzadorReal(),
    private val idioma: IdiomaActual = IdiomaActual(),
    private val libre: () -> Boolean,
    private val alPaso: (String?) -> Unit,
    private val anunciar: (String) -> Unit,
    private val reiniciar: () -> Unit,
    private val home: File = File(System.getProperty("user.home")),
    private val comandoClaude: List<String> = listOf("claude"),
    private val probar: (copia: File) -> List<String> = { listOf("./gradlew", "--offline", "--no-daemon", "-q", ":nucleo:test", ":pc:test") },
    private val usarCaja: Boolean = true,
    private val esperaLibreMs: Long = 5_000,
    private val entornoHost: Map<String, String> = System.getenv(),
) {
    private val carpeta = File(datos, "mejoras")
    private val ultima = File(carpeta, "ultima")
    private val aviso = File(carpeta, "aviso.txt")
    private val candado = Any()
    private val candadoRepo = Mutex()
    @Volatile private var trabajo: Job? = null
    /** Desde que empieza la instalación (merge) hasta el reinicio: ya no se puede parar. */
    @Volatile private var instalando = false

    val trabajando: Boolean get() = trabajo?.isCompleted == false

    /** Arranca en segundo plano y devuelve enseguida la frase a decir. */
    fun empezar(pedido: String): String = synchronized(candado) {
        if (trabajando) return t("Ya estoy trabajando en otra mejora.", "Sto già lavorando a un altro miglioramento.",
            "Je travaille déjà sur une autre amélioration.", "I'm already working on another upgrade.")
        instalando = false
        trabajo = alcance.launch { mejorar(pedido) }
        t("Empiezo; te aviso cuando termine.", "Comincio; ti avviso quando ho finito.",
            "Je commence ; je te préviens quand j'ai fini.", "Starting; I'll let you know when I'm done.")
    }

    /** Corta la mejora en curso (el Lanzador mata a Claude o a las pruebas; la limpieza sigue sola). */
    fun parar(): String = synchronized(candado) {
        val j = trabajo
        if (j == null || j.isCompleted) return t("No estoy trabajando en ninguna mejora.", "Non sto lavorando a nessun miglioramento.",
            "Je ne travaille sur aucune amélioration.", "I'm not working on any upgrade.")
        if (instalando) return t("Ya la estoy instalando; no se puede parar.", "Lo sto già installando; non si può fermare.",
            "Je suis déjà en train de l'installer ; on ne peut plus l'arrêter.", "I'm already installing it; it can't be stopped.")
        j.cancel()
        t("Paré la mejora.", "Ho fermato il miglioramento.", "J'ai arrêté l'amélioration.", "I stopped the upgrade.")
    }

    /** Espera a que termine la mejora en curso, limpieza incluida (para las pruebas). */
    internal suspend fun esperar() {
        trabajo?.join()
    }

    /** Deshace la última mejora instalada (revert + push + reinicio). Devuelve la frase si no hay reinicio. */
    suspend fun deshacer(): String? = candadoRepo.withLock {
        // Revertir, subir y reiniciar con una mejora en marcha la mataría sin avisar.
        if (trabajando) return t("Espera a que termine la mejora que estoy haciendo.", "Aspetta che finisca il miglioramento che sto facendo.",
            "Attends que j'aie fini l'amélioration en cours.", "Wait until I finish the upgrade I'm working on.")
        val lineas = ultima.takeIf { it.isFile }?.readLines()?.map { it.trim() }?.filter { it.isNotEmpty() }
        if (lineas == null || lineas.size < 2) return t("No hay ninguna mejora que deshacer.", "Non c'è nessun miglioramento da annullare.",
            "Il n'y a aucune amélioration à annuler.", "There's no upgrade to undo.")
        val (base, nuevo) = lineas
        val estado = git("status", "--porcelain")
        if (git("rev-parse", "HEAD") != nuevo || estado == null || estado.isNotBlank())
            return t("La carpeta de Fénix cambió desde la última mejora; no deshice nada.",
                "La cartella di Fénix è cambiata dall'ultimo miglioramento; non ho annullato niente.",
                "Le dossier de Fénix a changé depuis la dernière amélioration ; je n'ai rien annulé.",
                "Fénix's folder changed since the last upgrade; I didn't undo anything.")
        val rama = git("rev-parse", "--abbrev-ref", "HEAD").orEmpty()
        if (git("revert", "--no-edit", "$base..$nuevo") == null) {
            git("revert", "--abort")
            return t("No pude deshacer la última mejora; la carpeta de Fénix quedó como estaba.",
                "Non sono riuscito ad annullare l'ultimo miglioramento; la cartella di Fénix è rimasta com'era.",
                "Je n'ai pas pu annuler la dernière amélioration ; le dossier de Fénix est resté tel quel.",
                "I couldn't undo the last upgrade; Fénix's folder was left as it was.")
        }
        val subida = subir(rama)
        ultima.delete()
        aviso.writeText(t("Deshice la última mejora.", "Ho annullato l'ultimo miglioramento.",
            "J'ai annulé la dernière amélioration.", "I undid the last upgrade.") + if (subida) "" else noSubi())
        reiniciar()
        null
    }

    /** Al arrancar Fénix: borra copias, ramas `mejora/<id>` y refs `mejora-tmp/<id>` huérfanas y devuelve (y borra) el aviso pendiente. */
    suspend fun alArrancar(): String? {
        if (!trabajando) {
            carpeta.listFiles { f -> f.name !in PERMANENTES }.orEmpty().forEach(::borrarSinSeguirEnlaces)
            git("worktree", "prune")
            git("for-each-ref", "--format=%(refname:short)", "refs/heads/mejora/")
                ?.lines()?.map { it.trim() }?.filter { it.startsWith("mejora/") }
                ?.forEach { git("branch", "-D", it) }
            git("for-each-ref", "--format=%(refname)", "refs/mejora-tmp/")
                ?.lines()?.map { it.trim() }?.filter { it.startsWith("refs/mejora-tmp/") }
                ?.forEach { git("update-ref", "-d", it) }
        }
        val texto = aviso.takeIf { it.isFile }?.readText()?.trim()
        aviso.delete()
        return texto?.ifEmpty { null }
    }

    private suspend fun mejorar(pedido: String) {
        val id = LocalDateTime.now().format(ESTAMPA)
        val copia = File(carpeta, id)
        val rama = "mejora/$id"
        try {
            val mensaje = try {
                intentar(pedido, id, copia, rama)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                algoFallo()
            } finally {
                withContext(NonCancellable) {
                    borrarSinSeguirEnlaces(copia)
                    carpeta.listFiles { f -> f.name.startsWith("$id-") }.orEmpty().forEach(::borrarSinSeguirEnlaces)
                    git("worktree", "prune")
                    git("update-ref", "-d", "refs/mejora-tmp/$id")
                    alPaso(null)
                }
            }
            if (mensaje != null) {
                anunciar(mensaje)
            } else {
                // El push y la limpieza pueden tardar: puede haber empezado otra conversación mientras tanto.
                while (!libre()) delay(esperaLibreMs)
                reiniciar()
            }
        } finally {
            instalando = false
        }
    }

    /** Los pasos de una mejora. Devuelve la frase del fallo, o null si quedó instalada (aviso escrito). */
    private suspend fun intentar(pedido: String, id: String, copia: File, rama: String): String? {
        if (usarCaja && !File("/usr/bin/bwrap").canExecute())
            return t("Me falta bubblewrap para probar las mejoras sin riesgo; instálalo con: sudo pacman -S bubblewrap.",
                "Mi manca bubblewrap per provare i miglioramenti senza rischi; installalo con: sudo pacman -S bubblewrap.",
                "Il me manque bubblewrap pour tester les améliorations sans risque ; installe-le avec : sudo pacman -S bubblewrap.",
                "I need bubblewrap to test upgrades safely; install it with: sudo pacman -S bubblewrap.")
        carpeta.mkdirs()
        val base = git("rev-parse", "HEAD") ?: return algoFallo()
        val ramaRepo = git("rev-parse", "--abbrev-ref", "HEAD") ?: return algoFallo()
        if (ramaRepo == "HEAD") return t("La carpeta de Fénix no está en ninguna rama; no instalé la mejora.",
            "La cartella di Fénix non è su nessun ramo; non ho installato il miglioramento.",
            "Le dossier de Fénix n'est sur aucune branche ; je n'ai pas installé l'amélioration.",
            "Fénix's folder isn't on any branch; I didn't install the upgrade.")
        // La copia es un clon con su propio .git: la caja de Claude nunca ve el .git del repo de Fénix
        // (objetos de reemplazo, objetos sueltos reescritos o un info/exclude no pueden llegar a él).
        git("clone", "--no-hardlinks", "--no-checkout", "-q", repo.path, copia.path) ?: return algoFallo()
        gitEn(copia, "checkout", "-q", "-b", rama, base) ?: return algoFallo()
        gitEn(copia, "remote", "remove", "origin")
        copiarLocalProperties(copia)
        val cajas = CajasMejora(home, carpeta, id, entornoHost)

        // 1. Claude en su caja.
        val resumen = when (val r = trabajarConClaude(pedido, copia, cajas)) {
            is Fallido -> return r.frase
            is Resumen -> r.texto
        }

        // 2. Se trae al repo (con fsck) solo la rama de la copia; desde aquí todo usa ese hash.
        val temporal = "refs/mejora-tmp/$id"
        val fallo = t("Claude no pudo hacer la mejora.", "Claude non è riuscito a fare il miglioramento.",
            "Claude n'a pas pu faire l'amélioration.", "Claude couldn't make the upgrade.")
        git("-c", "transfer.fsckObjects=true", "-c", "fetch.fsckObjects=true", "fetch", "-q", "--no-tags", "--no-write-fetch-head",
            "--upload-pack", subidaDeObjetos(copia), copia.path, "+refs/heads/$rama:$temporal") ?: return fallo
        val nuevo = git("rev-parse", "--verify", "-q", "$temporal^{commit}")
        if (nuevo == null || nuevo == base || git("merge-base", "--is-ancestor", base, nuevo) == null)
            return t("Claude no hizo ningún cambio.", "Claude non ha fatto nessuna modifica.",
                "Claude n'a fait aucun changement.", "Claude didn't make any changes.")
        val rutas = git("diff", "--no-renames", "--no-ext-diff", "--no-textconv", "--name-only", "$base..$nuevo")
            ?.lines()?.filter { it.isNotBlank() } ?: return algoFallo()
        val diff = git("diff", "--no-renames", "--no-ext-diff", "--no-textconv", "--text", "$base..$nuevo") ?: return algoFallo()
        archivoProtegido(rutas)?.let {
            return t("La mejora tocaba $it, que es parte de mi seguridad; eso se cambia en una sesión normal con Claude.",
                "Il miglioramento toccava $it, che fa parte della mia sicurezza; si cambia in una sessione normale con Claude.",
                "L'amélioration touchait $it, qui fait partie de ma sécurité ; ça se change dans une session normale avec Claude.",
                "The upgrade touched $it, which is part of my safety; that's changed in a normal session with Claude.")
        }
        secretoEnDiff(rutas, diff)?.let {
            return t("La mejora tenía algo que parece un secreto en $it; no la instalé.",
                "Il miglioramento aveva qualcosa che sembra un segreto in $it; non l'ho installato.",
                "L'amélioration contenait quelque chose qui ressemble à un secret dans $it ; je ne l'ai pas installée.",
                "The upgrade had something that looks like a secret in $it; I didn't install it.")
        }

        // 3. Pruebas sin red sobre una copia nueva del commit: nada sin commitear ni restos de compilación de Claude.
        borrarSinSeguirEnlaces(copia)
        git("worktree", "prune")
        git("worktree", "add", "--detach", copia.path, nuevo) ?: return algoFallo()
        copiarLocalProperties(copia)
        alPaso(t("Probando la mejora", "Provo il miglioramento", "Je teste l'amélioration", "Testing the upgrade"))
        val orden = probar(copia).let { if (usarCaja) cajas.paraPruebas(it, copia) else it }
        val fin = lanzador.correr(orden, copia, entornoLimpio(entornoHost), LIMITE_PRUEBAS_MS)
        val (total, fallidas) = contarPruebas(copia)
        if (total == 0) return t("Las pruebas no llegaron a correr; no instalé la mejora.", "I test non sono partiti; non ho installato il miglioramento.",
            "Les tests n'ont pas pu tourner ; je n'ai pas installé l'amélioration.", "The tests didn't get to run; I didn't install the upgrade.")
        if (fin.codigo != 0 || fallidas > 0) return t("Las pruebas fallaron: $fallidas de $total; no instalé la mejora.",
            "I test sono falliti: $fallidas su $total; non ho installato il miglioramento.",
            "Les tests ont échoué : $fallidas sur $total ; je n'ai pas installé l'amélioration.",
            "The tests failed: $fallidas of $total; I didn't install the upgrade.")

        // 4. Instalar cuando Fénix esté libre. Desde aquí ya no se puede parar a medias.
        alPaso(t("Esperando para instalar", "Aspetto per installare", "J'attends pour installer", "Waiting to install"))
        while (!libre()) delay(esperaLibreMs)
        val job = currentCoroutineContext()[Job]
        synchronized(candado) {
            if (job?.isActive == false) throw CancellationException()
            instalando = true
        }
        return withContext(NonCancellable) { instalar(base, nuevo, ramaRepo, resumen, total) }
    }

    /** merge ff → ultima → push → aviso. Devuelve la frase del fallo o null si quedó instalada. */
    private suspend fun instalar(base: String, nuevo: String, ramaRepo: String, resumen: String, total: Int): String? {
        candadoRepo.withLock {
            val estado = git("status", "--porcelain") ?: return algoFallo()
            if (estado.isNotBlank()) return t("Tienes cambios sin guardar en la carpeta de Fénix; no instalé la mejora.",
                "Hai modifiche non salvate nella cartella di Fénix; non ho installato il miglioramento.",
                "Tu as des changements non enregistrés dans le dossier de Fénix ; je n'ai pas installé l'amélioration.",
                "You have unsaved changes in Fénix's folder; I didn't install the upgrade.")
            if (git("rev-parse", "--abbrev-ref", "HEAD") != ramaRepo) return t("La carpeta de Fénix cambió de rama; no instalé la mejora.",
                "La cartella di Fénix ha cambiato ramo; non ho installato il miglioramento.",
                "Le dossier de Fénix a changé de branche ; je n'ai pas installé l'amélioration.",
                "Fénix's folder switched branches; I didn't install the upgrade.")
            val cambio = t("La carpeta de Fénix cambió mientras trabajaba; no instalé la mejora.",
                    "La cartella di Fénix è cambiata mentre lavoravo; non ho installato il miglioramento.",
                    "Le dossier de Fénix a changé pendant que je travaillais ; je n'ai pas installé l'amélioration.",
                    "Fénix's folder changed while I was working; I didn't install the upgrade.")
            if (git("rev-parse", "HEAD") != base) return cambio
            // ultima va antes del merge: si Fénix se cae justo después, «deshaz la última mejora» sigue sirviendo.
            val previa = ultima.takeIf { it.isFile }?.readText()
            ultima.writeText("$base\n$nuevo\n")
            if (git("merge", "--ff-only", "-q", nuevo) == null) {
                if (previa != null) ultima.writeText(previa) else ultima.delete()
                return cambio
            }
            // Ya está instalada: nada de aquí en adelante puede acabar en «no instalé…».
            val subida = runCatching { subir(ramaRepo) }.getOrDefault(false)
            val escrito = runCatching { aviso.writeText(t("Instalé la mejora: $resumen Pasaron $total pruebas. Si no te gusta, di «deshaz la última mejora».",
                "Ho installato il miglioramento: $resumen Sono passati $total test. Se non ti piace, di' «annulla l'ultimo miglioramento».",
                "J'ai installé l'amélioration : $resumen $total tests ont réussi. Si elle ne te plaît pas, dis « annule la dernière amélioration ».",
                "I installed the upgrade: $resumen $total tests passed. If you don't like it, say \"undo the last upgrade\".") +
                if (subida) "" else noSubi()) }.isSuccess
            if (!escrito) anunciar(t("Instalé la mejora, pero algo falló al terminar.",
                "Ho installato il miglioramento, ma qualcosa è andato storto alla fine.",
                "J'ai installé l'amélioration, mais quelque chose a échoué à la fin.",
                "I installed the upgrade, but something went wrong at the end."))
        }
        return null
    }

    private sealed interface TrasClaude
    private data class Fallido(val frase: String) : TrasClaude
    private data class Resumen(val texto: String) : TrasClaude

    private suspend fun trabajarConClaude(pedido: String, copia: File, cajas: CajasMejora): TrasClaude {
        val sinClaude = Fallido(t("No encontré Claude Code. Instálalo y entra con tu cuenta Pro; los pasos están en el LEEME.",
            "Non ho trovato Claude Code. Installalo e accedi con il tuo account Pro; i passaggi sono nel LEEME.",
            "Je n'ai pas trouvé Claude Code. Installe-le et connecte-toi avec ton compte Pro ; les étapes sont dans le LEEME.",
            "I couldn't find Claude Code. Install it and sign in with your Pro account; the steps are in the LEEME."))
        var comando = comandoClaude + listOf(
            "-p", instrucciones(pedido), "--output-format", "stream-json", "--verbose", "--permission-mode", "acceptEdits",
            "--allowedTools", "Read,Edit,Write,Glob,Grep,Bash(./gradlew:*),Bash(git add:*),Bash(git commit:*),Bash(git status:*),Bash(git diff:*),Bash(git log:*)",
            "--disallowedTools", "WebFetch,WebSearch,Bash(git push:*)",
        )
        // El clon no tiene la identidad del repo y en la caja no se ve ~/.gitconfig: va por variables.
        val identidad = identidadGit()
        if (usarCaja) {
            // En la caja el PATH del host no sirve: se monta (solo lectura) la carpeta real del programa y la de node.
            val path = entornoHost["PATH"]
            val programa = comandoClaude.first().let { if ('/' in it) File(it).takeIf { f -> f.canExecute() } else buscarPrograma(it, path) }
                ?: return sinClaude
            val carpetas = listOfNotNull(programa.parentFile, buscarPrograma("node", path)?.parentFile).distinct()
            comando = cajas.paraClaude(listOf(programa.path) + comando.drop(1), copia, carpetas, identidad)
        }
        val lineas = ArrayDeque<String>()
        val fin = lanzador.correr(comando, copia, entornoLimpio(entornoHost) + identidad, LIMITE_CLAUDE_MS) { linea ->
            synchronized(lineas) {
                lineas.addLast(linea)
                if (lineas.size > 2_000) lineas.removeFirst()
            }
            pasoLegible(linea, idioma)?.let(alPaso)
        }
        if (fin.codigo == 127) return sinClaude
        if (fin.codigo == 124) return Fallido(t("La mejora tardó más de 30 minutos y la corté.",
            "Il miglioramento ha superato i 30 minuti e l'ho interrotto.",
            "L'amélioration a pris plus de 30 minutes et je l'ai arrêtée.",
            "The upgrade took more than 30 minutes and I stopped it."))
        return when (val r = resultadoClaude(synchronized(lineas) { lineas.toList() }, fin.codigo, idioma)) {
            is ResultadoClaude.Hecho -> Resumen(r.resumen.trim().let { if (it.isEmpty() || it.last() in ".!?…") it else "$it." })
            ResultadoClaude.SinSesion -> Fallido(t("Claude Code no tiene tu sesión: abre una terminal, escribe claude y entra con tu cuenta Pro.",
                "Claude Code non ha la tua sessione: apri un terminale, scrivi claude e accedi con il tuo account Pro.",
                "Claude Code n'a pas ta session : ouvre un terminal, tape claude et connecte-toi avec ton compte Pro.",
                "Claude Code isn't signed in: open a terminal, type claude and sign in with your Pro account."))
            ResultadoClaude.SinCupo -> Fallido(t("Se acabó el cupo de tu plan; inténtalo en unas horas.",
                "La quota del tuo piano è finita; riprova tra qualche ora.",
                "Le quota de ton forfait est épuisé ; réessaie dans quelques heures.",
                "Your plan's quota has run out; try again in a few hours."))
            is ResultadoClaude.Fallo -> Fallido(t("Claude no pudo hacer la mejora.", "Claude non è riuscito a fare il miglioramento.",
                "Claude n'a pas pu faire l'amélioration.", "Claude couldn't make the upgrade."))
        }
    }

    /** Las instrucciones para Claude (no se dicen en voz alta: van siempre en español, el idioma del proyecto). */
    private fun instrucciones(pedido: String) = listOf(
        pedido,
        "",
        "Lee CLAUDE.md y síguelo.",
        "Trabaja con pruebas primero.",
        "Haz commit de todo en esta rama.",
        "Termina con un resumen de una o dos frases en ${idioma.valor.nombre} de lo que cambiaste.",
    ).joinToString("\n")

    /** Quién firma los commits dentro de la caja, donde no se ve el ~/.gitconfig de Juan. */
    private suspend fun identidadGit(): Map<String, String> {
        val nombre = git("config", "user.name")?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val correo = git("config", "user.email")?.takeIf { it.isNotBlank() } ?: return emptyMap()
        return mapOf("GIT_AUTHOR_NAME" to nombre, "GIT_COMMITTER_NAME" to nombre, "GIT_AUTHOR_EMAIL" to correo, "GIT_COMMITTER_EMAIL" to correo)
    }

    /** Copia local.properties a la copia; si allí hay algo con ese nombre (incluso un enlace), lo reemplaza sin seguirlo. */
    private fun copiarLocalProperties(copia: File) {
        val origen = File(repo, "local.properties")
        if (origen.isFile) Files.copy(origen.toPath(), File(copia, "local.properties").toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** `git push origin <rama>` con el acceso normal de Juan; false si no se pudo. */
    private suspend fun subir(rama: String): Boolean {
        val entorno = entornoGit() + VARIABLES_PUSH.mapNotNull { k -> entornoHost[k]?.let { k to it } } +
            ("GIT_SSH_COMMAND" to "ssh -o BatchMode=yes")
        return lanzador.correr(gitArgs("push", "-q", "origin", rama), repo, entorno, LIMITE_GIT_MS).codigo == 0
    }

    /**
     * El upload-pack del fetch desde la copia. Con caja corre en bwrap viendo solo la copia (solo lectura) y el
     * sistema, sin red: unas alternates, objetos enlazados o un gitfile que Claude apunte a otro repo del host no
     * llevan a ningún sitio, así que no puede colar objetos ajenos nombrándolos por su hash.
     * git añade la ruta del repo al final y lo corre con `sh -c`.
     */
    private fun subidaDeObjetos(copia: File): String {
        val upload = listOf("git", "-c", "core.hooksPath=/dev/null", "-c", "core.fsmonitor=false", "upload-pack")
        if (!usarCaja) return upload.joinToString(" ")
        val variables = mapOf("PATH" to "/usr/bin:/bin", "HOME" to home.path, "GIT_NO_REPLACE_OBJECTS" to "1")
        return enCaja(upload, copia, home, escritura = emptyList(), lectura = listOf(copia), conRed = false, variables = variables)
            .joinToString(" ") { "'" + it.replace("'", "'\\''") + "'" }
    }

    private fun gitArgs(vararg args: String) =
        listOf("git", "-c", "core.hooksPath=/dev/null", "-c", "core.fsmonitor=false", "-c", "core.quotePath=false") + args

    /** Entorno de todo git del host: limpio y sin objetos de reemplazo. */
    private fun entornoGit() = entornoLimpio(entornoHost) + ("GIT_NO_REPLACE_OBJECTS" to "1")

    /** git en la carpeta de Fénix, sin hooks ni fsmonitor; la salida entera (sin recortar) o null si falló. */
    private suspend fun git(vararg args: String): String? = gitEn(repo, *args)

    /** git en [dir] (el repo, o la copia recién clonada antes de que Claude la toque). */
    private suspend fun gitEn(dir: File, vararg args: String): String? {
        val salida = StringBuilder()
        val fin = lanzador.correr(gitArgs(*args), dir, entornoGit(), LIMITE_GIT_MS) { linea ->
            synchronized(salida) { salida.append(linea).append('\n') }
        }
        return if (fin.codigo == 0) synchronized(salida) { salida.toString().trimEnd() } else null
    }

    private fun noSubi() = t(" No pude subirla a GitHub.", " Non sono riuscito a caricarlo su GitHub.",
        " Je n'ai pas pu l'envoyer sur GitHub.", " I couldn't push it to GitHub.")

    private fun algoFallo() = t("Algo falló en la mejora; no instalé nada.", "Qualcosa è andato storto nel miglioramento; non ho installato niente.",
        "Quelque chose a échoué dans l'amélioration ; je n'ai rien installé.", "Something went wrong with the upgrade; I didn't install anything.")

    private fun t(es: String, it: String, fr: String, en: String) = idioma.t(es, it, fr, en)
}
