package com.fenixasistente.pc

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

/**
 * Asegura que solo haya un Fénix abierto (p. ej. el que arranca con la sesión y otro abierto a mano).
 * Devuelve el candado (ciérralo al salir; el sistema lo suelta solo si el proceso muere) o null si ya hay otro.
 */
fun tomarInstancia(candado: File): AutoCloseable? {
    candado.parentFile?.mkdirs()
    val raf = RandomAccessFile(candado, "rw")
    val lock = try {
        raf.channel.tryLock()
    } catch (_: OverlappingFileLockException) {
        null
    }
    if (lock == null) { raf.close(); return null }
    return AutoCloseable { runCatching { lock.release() }; raf.close() }
}
