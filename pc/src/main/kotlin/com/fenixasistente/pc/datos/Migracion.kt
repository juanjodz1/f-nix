package com.fenixasistente.pc.datos

import java.io.File

/**
 * La primera vez con Obsidian: pasa las notas y los datos de `datos.json` al vault y los quita de ahí (los
 * recordatorios se quedan). Antes guarda una copia, `datos.json.antes-de-obsidian`. Si el vault ya tiene cosas de
 * Fénix, no hace nada. Devuelve cuántas cosas pasó.
 */
suspend fun migrarAObsidian(almacen: AlmacenJson, archivoJson: File, vault: VaultObsidian): Int {
    if (!vault.vacio()) return 0
    val notas = almacen.notas.todos()
    val datos = almacen.datos.todos()
    if (notas.isEmpty() && datos.isEmpty()) return 0
    val copia = File(archivoJson.path + ".antes-de-obsidian")
    if (archivoJson.exists() && !copia.exists()) archivoJson.copyTo(copia)
    // El más viejo primero: así quedan en el mismo orden en el vault.
    notas.reversed().forEach { vault.notas.insertar(it); almacen.notas.borrar(it.id) }
    datos.reversed().forEach { vault.datos.insertar(it); almacen.datos.borrar(it.id) }
    return notas.size + datos.size
}
