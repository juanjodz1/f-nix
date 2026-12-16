package com.fenixasistente.pc.datos

import java.io.File

/**
 * Pasa al vault las notas y los datos que queden en `datos.json` y los quita de ahí, uno por uno (los recordatorios se
 * quedan). Antes guarda una copia, `datos.json.antes-de-obsidian`. Corre en cada arranque: si una vez se cortó a la
 * mitad, la siguiente pasa lo que faltó, sin repetir lo ya pasado. Devuelve cuántas cosas pasó.
 */
suspend fun migrarAObsidian(almacen: AlmacenJson, archivoJson: File, vault: VaultObsidian): Int {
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
