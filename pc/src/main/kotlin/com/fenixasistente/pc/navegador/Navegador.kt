package com.fenixasistente.pc.navegador

import kotlinx.serialization.json.JsonObject

/** Una pestaña del navegador de Fénix, como se le cuenta a Claude. */
data class Pestana(val id: String, val titulo: String, val url: String, val activa: Boolean)

/**
 * Lo que devolvió una acción del navegador.
 * @param pestanas inventario completo de pestañas tras la acción, o null si no hay nada que contar.
 * @param abiertas ids de pestañas que se abrieron con esta acción (tab_opened).
 */
class ResultadoAccion(
    val texto: String? = null,
    val png: ByteArray? = null,
    val pestanas: List<Pestana>? = null,
    val abiertas: List<String> = emptyList(),
    val error: Boolean = false,
)

/** Texto de un [ResultadoAccion] cuando Juan cerró la ventana del navegador. */
const val CERRADO = "browser_closed"

/** Chromium no se pudo abrir (no está instalado o falló al arrancar). */
class NavegadorNoArranca(mensaje: String) : Exception(mensaje)

/** Un navegador que entiende las acciones de `browser_toolset_20260801` (navigate, read_page, left_click…). */
interface Navegador {
    suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion
    fun cerrar()
}
