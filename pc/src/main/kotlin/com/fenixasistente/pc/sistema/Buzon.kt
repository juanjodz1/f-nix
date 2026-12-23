package com.fenixasistente.pc.sistema

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.util.concurrent.TimeUnit

/**
 * Órdenes de fuera (el atajo de teclado de GNOME): cada archivo que aparece en [carpeta] es una orden con su nombre
 * («hablar»); se emite y se borra. Las que quedaron de antes de abrir Fénix se ignoran.
 */
class Buzon(private val carpeta: File, alcance: CoroutineScope) {
    private val _ordenes = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val ordenes: Flow<String> = _ordenes
    private val vigia = FileSystems.getDefault().newWatchService()

    init {
        carpeta.mkdirs()
        carpeta.listFiles()?.forEach { it.delete() }
        carpeta.toPath().register(vigia, ENTRY_CREATE, ENTRY_MODIFY)
        alcance.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    val llave = vigia.poll(500, TimeUnit.MILLISECONDS) ?: continue
                    for (e in llave.pollEvents()) {
                        val nombre = (e.context() as? Path)?.toString() ?: continue
                        val f = File(carpeta, nombre)
                        if (f.delete()) _ordenes.tryEmit(nombre)
                    }
                    if (!llave.reset()) break
                }
            } catch (_: ClosedWatchServiceException) {
            }
        }
    }

    fun cerrar() {
        runCatching { vigia.close() }
    }
}

private val SOLO_DUENO = PosixFilePermissions.fromString("rwx------")
private val ESCRITURA_AJENA = setOf(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE)

/**
 * El buzón de respaldo vive en /tmp, donde cualquier usuario puede crear cosas: solo vale si es una carpeta de verdad
 * (no un enlace) del usuario [uid] y con permisos 700. Si no existe, se crea así. Si no cumple, null: otro usuario pudo
 * prepararla para mandarle órdenes a Fénix. Con escritura para el grupo u otros no se arregla sola: mientras estuvo
 * abierta alguien pudo dejar algo.
 */
fun buzonPrivado(carpeta: File, uid: Int = uidActual()): File? {
    val p = carpeta.toPath()
    if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
        try {
            Files.createDirectory(p, PosixFilePermissions.asFileAttribute(SOLO_DUENO))
            // El umask solo quita permisos, pero igual se fijan para que queden exactos.
            Files.setPosixFilePermissions(p, SOLO_DUENO)
        } catch (_: FileAlreadyExistsException) {
            // Otro la creó en ese instante: se revisa como cualquiera.
        } catch (_: Exception) {
            return null
        }
    }
    return try {
        val a = Files.readAttributes(p, PosixFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        val dueno = Files.getAttribute(p, "unix:uid", LinkOption.NOFOLLOW_LINKS) as Int
        if (!a.isDirectory || a.isSymbolicLink || dueno != uid) return null
        // Una vieja (Fénix antes la creaba 755) que nadie más pudo escribir se cierra a 700; con escritura para otros, no.
        if (a.permissions() != SOLO_DUENO && a.permissions().none { it in ESCRITURA_AJENA }) Files.setPosixFilePermissions(p, SOLO_DUENO)
        carpeta.takeIf { Files.getPosixFilePermissions(p, LinkOption.NOFOLLOW_LINKS) == SOLO_DUENO }
    } catch (_: Exception) {
        null
    }
}

/** El uid de este proceso (el dueño de /proc/self); -1 si no se sabe. */
fun uidActual(): Int = runCatching { Files.getAttribute(Path.of("/proc/self"), "unix:uid") as Int }.getOrDefault(-1)
