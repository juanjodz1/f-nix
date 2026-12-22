package com.fenixasistente.pc.respaldo

import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.ajustes.cargar
import com.fenixasistente.pc.ajustes.guardar
import com.fenixasistente.pc.archivos.PapeleraSistema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Falló la restauración; las copias de antes (incluida la de justo antes) siguen guardadas. */
class RecuperacionFallida(causa: Throwable) : IOException(causa)

/** Cuántas copias apartadas (de antes de recuperar, de antes de copiar) se guardan en cada carpeta. */
private const val PREVIAS = 3
private val NOMBRE_PREVIA = Regex("""Fénix-antes-de-recuperar-\d{4}-\d{2}-\d{2}-\d{6}\.zip""")
private val NOMBRE_REEMPLAZADA = Regex("""Fénix-antes-de-copiar-\d{4}-\d{2}-\d{2}-\d{6}\.zip""")
private val MOMENTO = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")

/** No casa con el nombre de las copias diarias: ni se listan ni las toca [podar]. */
private fun nombrePrevia(momento: LocalDateTime) = "Fénix-antes-de-recuperar-${momento.format(MOMENTO)}.zip"

/** La copia del día que [Respaldador.copiarAhora] iba a pisar; tampoco casa con las diarias. */
private fun nombreReemplazada(momento: LocalDateTime) = "Fénix-antes-de-copiar-${momento.format(MOMENTO)}.zip"

/**
 * Decide cuándo se copian los recuerdos, a dónde (la USB elegida o, si no está, la PC) y qué decirle
 * a Juan. Las frases nunca llevan el mensaje de la excepción: va al registro.
 */
class Respaldador(
    private val fuentes: () -> Fuentes,
    private val usb: () -> File?,
    private val planB: File,
    private val idioma: IdiomaActual,
    private val papelera: PapeleraSistema,
    private val hoy: () -> LocalDate = { LocalDate.now() },
    private val ahora: () -> LocalDateTime = { LocalDateTime.now() },
    private val casa: File = File(System.getProperty("user.home")),
) {
    private enum class Aviso { EN_PC, DENTRO, FALLO, CASA }

    private val turno = Mutex()
    private val avisados = mutableSetOf<Pair<Aviso, LocalDate>>()

    /** Si hoy no hay copia (ni en la USB ni en el plan B), la hace. Devuelve la frase a anunciar o null. */
    suspend fun siToca(): String? = enArchivos {
        // Antes que nada: ni siquiera se limpian restos alrededor de la carpeta personal.
        if (vaultEsCasa()) return@enArchivos Aviso.CASA.takeIf { apuntar(it, hoy()) }?.let(::frase)
        limpiarRestos()
        // Sin carpeta de notas (recién instalado) no hay nada que copiar ni que contar.
        if (faltanNotas()) return@enArchivos null
        val dia = hoy()
        val aviso = try {
            val destino = usbParaEscribir()
            // Una USB que vuelve recibe lo que quedó en la PC, aunque hoy ya no toque copiar.
            if (destino != null && copiasEn(destino).none { it.fecha == dia }) ponerAlDia(destino)
            if (copias().any { it.fecha == dia }) null else copiar(dia)
        } catch (e: Exception) {
            registrar(e)
            Aviso.FALLO
        }
        // Cada aviso, una vez al día: esto se llama cada hora.
        aviso?.takeIf { apuntar(it, dia) }?.let(::frase)
    }

    /** Copia ya, aunque hoy ya haya una (la anterior se guarda aparte). Devuelve la frase para Juan. */
    suspend fun copiarAhora(): String = enArchivos {
        avisoVaultEsCasa()?.let { return@enArchivos it }
        if (faltanNotas()) {
            return@enArchivos idioma.t(
                "Todavía no tienes notas que copiar.",
                "Non hai ancora note da copiare.",
                "Tu n'as pas encore de notes à copier.",
                "You don't have any notes to copy yet.",
            )
        }
        val dia = hoy()
        val aviso = copiar(dia)
        if (aviso != null) apuntar(aviso, dia)
        aviso?.let(::frase) ?: idioma.t(
            "Listo, copié tus recuerdos en la USB.",
            "Fatto, ho copiato i tuoi ricordi sulla chiavetta USB.",
            "C'est fait, j'ai copié tes souvenirs sur la clé USB.",
            "Done, I copied your memories to the USB drive.",
        )
    }

    /** Por qué no se copia ni se restaura, si la carpeta de notas es la personal (o la contiene); si no, null. */
    fun avisoVaultEsCasa(): String? = if (vaultEsCasa()) frase(Aviso.CASA) else null

    /** Las copias disponibles, de la más nueva a la más vieja; misma fecha en ambas = la de la USB. */
    fun copias(): List<Copia> = try {
        // Para leer no hace falta poder escribir: una USB montada de solo lectura también vale.
        val enUsb = usb()?.takeUnless(::dentroDelVault)?.let(::copiasEn).orEmpty()
        val enPc = if (dentroDelVault(planB)) emptyList() else copiasEn(planB)
        (enUsb + enPc).distinctBy { it.fecha }.sortedByDescending { it.fecha }
    } catch (e: Exception) {
        registrar(e)
        emptyList()
    }

    /** La copia más nueva con fecha <= [fecha], o null. */
    fun copiaPara(fecha: LocalDate): Copia? = copias().firstOrNull { it.fecha <= fecha }

    /** La copia de antes de la última restauración (la más nueva de las dos carpetas), o null. */
    fun ultimaPrevia(): File? = try {
        val enUsb = usb()?.takeUnless(::dentroDelVault)?.let(::previasEn).orEmpty()
        val enPc = if (dentroDelVault(planB)) emptyList() else previasEn(planB)
        // El nombre lleva el momento: el mayor es el más nuevo.
        (enUsb + enPc).maxByOrNull { it.name }
    } catch (e: Exception) {
        registrar(e)
        null
    }

    /**
     * Guarda aparte una copia del estado actual (sin pisar la diaria) y restaura [copia]. Si lanza [RecuperacionFallida], falló al
     * restaurar ([fraseFalloRecuperar]); cualquier otra [IOException] es de antes y no se tocó nada
     * ([fraseSinCambios]).
     */
    suspend fun recuperar(copia: Copia): Unit = restaurarDesde(copia.archivo)

    /** Vuelve a como estaba todo antes de una restauración ([ultimaPrevia]); falla igual que [recuperar]. */
    suspend fun recuperarPrevia(archivo: File): Unit = restaurarDesde(archivo)

    private suspend fun restaurarDesde(origen: File): Unit = enArchivos {
        // Restaurar mandaría a la papelera todo lo que no está en la copia: toda la carpeta personal.
        if (vaultEsCasa()) throw IOException("La carpeta de notas es la carpeta personal")
        limpiarRestos()
        val apartada = archivoApartado()
        try {
            // Aparte: así restaurar no depende de que la USB siga puesta.
            Files.copy(origen.toPath(), apartada, REPLACE_EXISTING)
            val actual = fuentes()
            // Sin notas no hay nada que guardar (es justo cuando más se necesita restaurar).
            if (actual.vault.isDirectory && !copiaPrevia()) {
                throw IOException("No se pudo guardar la copia previa")
            }
            // Las carpetas elegidas son de esta PC de hoy, no de cuando se hizo la copia.
            val antes = cargar(actual.ajustes)
            try {
                restaurar(apartada.toFile(), actual, papelera)
                if (actual.ajustes.isFile) {
                    guardar(
                        actual.ajustes,
                        cargar(actual.ajustes).copy(
                            carpetaObsidian = antes.carpetaObsidian, carpetaRespaldo = antes.carpetaRespaldo,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                registrar(e)
                throw RecuperacionFallida(e)
            }
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            throw IOException(e)
        } finally {
            Files.deleteIfExists(apartada)
        }
    }

    fun fraseFalloRecuperar(): String = idioma.t(
        "No pude recuperar tus recuerdos; tu copia de antes está guardada.",
        "Non sono riuscito a recuperare i tuoi ricordi; la copia di prima è salvata.",
        "Je n'ai pas pu récupérer tes souvenirs ; ta copie d'avant est enregistrée.",
        "I couldn't restore your memories; your copy from before is saved.",
    )

    fun fraseSinCambios(): String = idioma.t(
        "No pude recuperar tus recuerdos; no cambié nada.",
        "Non sono riuscito a recuperare i tuoi ricordi; non ho cambiato niente.",
        "Je n'ai pas pu récupérer tes souvenirs ; je n'ai rien changé.",
        "I couldn't restore your memories; I didn't change anything.",
    )

    private suspend fun <T> enArchivos(bloque: suspend () -> T): T =
        withContext(Dispatchers.IO) { turno.withLock { bloque() } }

    /** La USB si se puede escribir en ella y no está dentro de las notas. */
    private fun usbParaEscribir(): File? = usb()?.takeIf { carpetaUsable(it) && !dentroDelVault(it) }

    /** Una copia dentro del vault se copiaría a sí misma y se perdería junto con las notas. */
    private fun dentroDelVault(carpeta: File): Boolean =
        carpeta.canonicalFile.toPath().startsWith(fuentes().vault.canonicalFile.toPath())

    private fun vaultEsCasa(): Boolean = try {
        casa.canonicalFile.toPath().startsWith(fuentes().vault.canonicalFile.toPath())
    } catch (e: Exception) {
        false // Que lo cuente la copia, que fallará.
    }

    private fun faltanNotas(): Boolean = try {
        !fuentes().vault.isDirectory
    } catch (e: Exception) {
        false // Que lo cuente la copia, que fallará.
    }

    /** true la primera vez de [dia]; solo se recuerdan los del día. */
    private fun apuntar(aviso: Aviso, dia: LocalDate): Boolean {
        avisados.removeAll { it.second != dia }
        return avisados.add(aviso to dia)
    }

    /** Junto a las copias de la PC, no en /tmp: son las notas de Juan. */
    private fun archivoApartado() = if (dentroDelVault(planB)) {
        Files.createTempFile("fenix-recuperar-", ".zip.tmp")
    } else {
        planB.mkdirs()
        Files.createTempFile(planB.toPath(), "fenix-recuperar-", ".zip.tmp")
    }

    /** La copia del estado actual antes de restaurar, donde iría la diaria. false si no se pudo. */
    private fun copiaPrevia(): Boolean {
        val destinos = listOfNotNull(usbParaEscribir(), planB.takeUnless(::dentroDelVault))
        return destinos.any { carpeta ->
            try {
                if (carpeta == planB) planB.mkdirs()
                val momento = momentoLibre(carpeta, ::nombrePrevia)
                hacerCopia(fuentes(), carpeta, momento.toLocalDate(), nombrePrevia(momento))
                podarApartadas(carpeta, NOMBRE_PREVIA)
                true
            } catch (e: Exception) {
                registrar(e)
                false
            }
        }
    }

    /** Ahora, o los segundos siguientes si ya hay una copia con ese nombre: dos seguidas no se pisan. */
    private fun momentoLibre(carpeta: File, nombre: (LocalDateTime) -> String): LocalDateTime =
        generateSequence(ahora()) { it.plusSeconds(1) }.first { !File(carpeta, nombre(it)).exists() }

    private fun apartadasEn(carpeta: File, nombre: Regex): List<File> =
        carpeta.listFiles().orEmpty().filter { it.isFile && nombre.matches(it.name) }

    private fun previasEn(carpeta: File): List<File> = apartadasEn(carpeta, NOMBRE_PREVIA)

    private fun podarApartadas(carpeta: File, nombre: Regex) {
        apartadasEn(carpeta, nombre)
            .sortedByDescending { it.name }
            .drop(PREVIAS)
            .forEach { it.delete() }
    }

    /**
     * La copia del día en [carpeta]. Si ya había una, antes se aparta con otro nombre: la nueva puede
     * salir de unas notas dañadas. Si la nueva no sale, la apartada vuelve a su nombre.
     */
    private fun copiaDelDia(carpeta: File, dia: LocalDate) {
        val delDia = File(carpeta, nombreCopia(dia))
        val apartada = if (delDia.isFile) {
            File(carpeta, nombreReemplazada(momentoLibre(carpeta, ::nombreReemplazada)))
                .also { Files.move(delDia.toPath(), it.toPath()) }
        } else {
            null
        }
        var hecha = false
        try {
            hacerCopia(fuentes(), carpeta, dia)
            hecha = true
        } finally {
            if (!hecha) apartada?.renameTo(delDia)
        }
        // La copia ya está: que falle la limpieza no la da por perdida.
        try {
            podarApartadas(carpeta, NOMBRE_REEMPLAZADA)
        } catch (e: Exception) {
            registrar(e)
        }
    }

    private fun ponerAlDia(destino: File) {
        try {
            if (!dentroDelVault(planB) && sincronizar(planB, destino) > 0) podar(destino, hoy())
        } catch (e: Exception) {
            registrar(e)
        }
    }

    /** Hace la copia diaria; devuelve lo que hay que avisar, o null si quedó en la USB. */
    private fun copiar(dia: LocalDate): Aviso? = try {
        val dentro = usb()?.let(::dentroDelVault) == true
        val destino = usbParaEscribir()
        when {
            destino != null && copiarEnUsb(destino, dia) -> null
            dentroDelVault(planB) -> Aviso.DENTRO
            else -> {
                planB.mkdirs()
                copiaDelDia(planB, dia)
                podar(planB, dia)
                if (dentro) Aviso.DENTRO else Aviso.EN_PC
            }
        }
    } catch (e: Exception) {
        registrar(e)
        Aviso.FALLO
    }

    /** false si no se pudo escribir (la sacaron, está llena…): toca el plan B. */
    private fun copiarEnUsb(destino: File, dia: LocalDate): Boolean {
        ponerAlDia(destino)
        try {
            copiaDelDia(destino, dia)
        } catch (e: Exception) {
            registrar(e)
            return false
        }
        // La copia ya está: que falle la limpieza no la manda al plan B.
        try {
            podar(destino, dia)
        } catch (e: Exception) {
            registrar(e)
        }
        return true
    }

    /** Lo que dejó una restauración cortada a medias (apagón, cierre). */
    private fun limpiarRestos() {
        try {
            fuentes().vault.canonicalFile.parentFile?.listFiles().orEmpty()
                .map { it.toPath() }
                .filter { it.fileName.toString().startsWith(PREFIJO_RESTAURAR) && Files.isDirectory(it, NOFOLLOW_LINKS) }
                .forEach { resto ->
                    // Files.walk no sigue enlaces.
                    Files.walk(resto).use { rutas -> rutas.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
                }
        } catch (e: Exception) {
            registrar(e)
        }
    }

    private fun registrar(e: Exception) = System.err.println("Respaldo: $e")

    private fun frase(aviso: Aviso): String = when (aviso) {
        Aviso.EN_PC -> idioma.t(
            "La USB de respaldo no está conectada; guardé la copia de tus recuerdos en la PC.",
            "La chiavetta USB del backup non è collegata; ho salvato la copia dei tuoi ricordi nel PC.",
            "La clé USB de sauvegarde n'est pas branchée ; j'ai enregistré la copie de tes souvenirs sur le PC.",
            "The backup USB drive isn't connected; I saved the copy of your memories on the PC.",
        )
        Aviso.DENTRO -> idioma.t(
            "La carpeta de respaldo está dentro de tus notas; elige otra en Ajustes.",
            "La cartella di backup è dentro le tue note; scegline un'altra nelle Impostazioni.",
            "Le dossier de sauvegarde est dans tes notes ; choisis-en un autre dans les Réglages.",
            "The backup folder is inside your notes; choose another one in Settings.",
        )
        Aviso.CASA -> idioma.t(
            "Tu carpeta de notas es toda tu carpeta personal; elige en Ajustes una carpeta solo para las notas.",
            "La cartella delle note è tutta la tua cartella personale; scegli nelle Impostazioni una cartella solo per le note.",
            "Ton dossier de notes est tout ton dossier personnel ; choisis dans les Réglages un dossier réservé aux notes.",
            "Your notes folder is your whole home folder; choose a folder just for notes in Settings.",
        )
        Aviso.FALLO -> idioma.t(
            "No pude hacer la copia de tus recuerdos.",
            "Non sono riuscito a fare la copia dei tuoi ricordi.",
            "Je n'ai pas pu faire la copie de tes souvenirs.",
            "I couldn't make the copy of your memories.",
        )
    }
}
