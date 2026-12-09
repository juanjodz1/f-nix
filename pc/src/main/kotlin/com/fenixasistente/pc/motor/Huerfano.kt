package com.fenixasistente.pc.motor

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Si Fénix se cerró de golpe (lo mataron, se colgó), su llama-server pudo quedar vivo ocupando la tarjeta gráfica.
 * Al arrancar se cierra ese sobrante, solo si el número guardado sigue siendo un programa llamado [nombre].
 */
fun matarHuerfano(archivoPid: File, nombre: String = "llama-server") {
    val pid = runCatching { archivoPid.readText().trim().toLong() }.getOrNull()
    archivoPid.delete()
    if (pid == null) return
    val proc = ProcessHandle.of(pid).orElse(null) ?: return
    val comando = proc.info().command().orElse("")
    if (File(comando).name != nombre) return
    proc.destroy()
    val murio = runCatching { proc.onExit().get(5, TimeUnit.SECONDS); true }.getOrDefault(false)
    if (!murio) proc.destroyForcibly()
}
