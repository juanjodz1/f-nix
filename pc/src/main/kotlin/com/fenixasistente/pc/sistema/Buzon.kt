package com.fenixasistente.pc.sistema

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Path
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
