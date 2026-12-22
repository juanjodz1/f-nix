package com.fenixasistente.pc.respaldo

import com.fenixasistente.app.idioma.IdiomaActual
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

/** Falló la restauración; las copias de antes (incluida la de justo antes) siguen guardadas. */
class RecuperacionFallida(causa: Throwable) : IOException(causa)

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
) {
    private enum class Aviso { EN_PC, DENTRO, FALLO }

    private class Hecho(val guardada: Boolean, val aviso: Aviso?)

    private val turno = Mutex()
    private val avisados = mutableSetOf<Pair<Aviso, LocalDate>>()

    /** Si hoy no hay copia (ni en la USB ni en el plan B), la hace. Devuelve la frase a anunciar o null. */
    suspend fun siToca(): String? = enArchivos {
        limpiarRestos()
        val dia = hoy()
        val aviso = try {
            val destino = usbParaEscribir()
            // Una USB que vuelve recibe lo que quedó en la PC, aunque hoy ya no toque copiar.
            if (destino != null && copiasEn(destino).none { it.fecha == dia }) ponerAlDia(destino)
            if (copias().any { it.fecha == dia }) null else copiar(dia, podar = true).aviso
        } catch (e: Exception) {
            registrar(e)
            Aviso.FALLO
        }
        // Cada aviso, una vez al día: esto se llama cada hora.
        aviso?.takeIf { avisados.add(it to dia) }?.let(::frase)
    }

    /** Copia ya, aunque hoy ya haya una (la reemplaza). Devuelve la frase para Juan. */
    suspend fun copiarAhora(): String = enArchivos {
        val dia = hoy()
        val aviso = copiar(dia, podar = true).aviso
        if (aviso != null) avisados.add(aviso to dia)
        aviso?.let(::frase) ?: idioma.t(
            "Listo, copié tus recuerdos en la USB.",
            "Fatto, ho copiato i tuoi ricordi sulla chiavetta USB.",
            "C'est fait, j'ai copié tes souvenirs sur la clé USB.",
            "Done, I copied your memories to the USB drive.",
        )
    }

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

    /**
     * Guarda una copia del estado actual y restaura [copia]. Si lanza [RecuperacionFallida], falló al
     * restaurar ([fraseFalloRecuperar]); cualquier otra [IOException] es de antes y no se tocó nada
     * ([fraseSinCambios]).
     */
    suspend fun recuperar(copia: Copia): Unit = enArchivos {
        limpiarRestos()
        val apartada = Files.createTempFile("fenix-recuperar-", ".zip")
        try {
            // Apartada antes de la copia previa: si la elegida es la de hoy, la previa la reemplaza.
            Files.copy(copia.archivo.toPath(), apartada, REPLACE_EXISTING)
            val actual = fuentes()
            // Sin notas no hay nada que guardar (es justo cuando más se necesita restaurar). Sin podar:
            // que la copia previa no se lleve por delante la elegida.
            if (actual.vault.isDirectory && !copiar(hoy(), podar = false).guardada) {
                throw IOException("No se pudo guardar la copia previa")
            }
            try {
                restaurar(apartada.toFile(), actual, papelera)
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

    private fun ponerAlDia(destino: File) {
        try {
            if (!dentroDelVault(planB) && sincronizar(planB, destino) > 0) podar(destino, hoy())
        } catch (e: Exception) {
            registrar(e)
        }
    }

    private fun copiar(dia: LocalDate, podar: Boolean): Hecho = try {
        val dentro = usb()?.let(::dentroDelVault) == true
        val destino = usbParaEscribir()
        when {
            destino != null && copiarEnUsb(destino, dia, podar) -> Hecho(true, null)
            dentroDelVault(planB) -> Hecho(false, Aviso.DENTRO)
            else -> {
                planB.mkdirs()
                hacerCopia(fuentes(), planB, dia)
                if (podar) podar(planB, dia)
                Hecho(true, if (dentro) Aviso.DENTRO else Aviso.EN_PC)
            }
        }
    } catch (e: Exception) {
        registrar(e)
        Hecho(false, Aviso.FALLO)
    }

    /** false si no se pudo escribir (la sacaron, está llena…): toca el plan B. */
    private fun copiarEnUsb(destino: File, dia: LocalDate, podar: Boolean): Boolean {
        ponerAlDia(destino)
        try {
            hacerCopia(fuentes(), destino, dia)
        } catch (e: Exception) {
            registrar(e)
            return false
        }
        // La copia ya está: que falle la limpieza no la manda al plan B.
        try {
            if (podar) podar(destino, dia)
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
        Aviso.FALLO -> idioma.t(
            "No pude hacer la copia de tus recuerdos.",
            "Non sono riuscito a fare la copia dei tuoi ricordi.",
            "Je n'ai pas pu faire la copie de tes souvenirs.",
            "I couldn't make the copy of your memories.",
        )
    }
}
