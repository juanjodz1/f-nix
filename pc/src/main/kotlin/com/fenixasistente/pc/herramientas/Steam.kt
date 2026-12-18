package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.mejorCoincidencia
import com.fenixasistente.app.herramientas.simplificar
import java.io.File

/** Un juego instalado en Steam: su número (para `steam://rungameid/`) y su nombre. */
data class JuegoSteam(val appid: String, val nombre: String)

/** Dónde puede estar Steam: instalación normal, el enlace de siempre y la de Flatpak. Solo las que existen. */
fun carpetasSteam(home: String = System.getProperty("user.home")): List<File> =
    listOf(".local/share/Steam", ".steam/steam", ".var/app/com.valvesoftware.Steam/.local/share/Steam")
        .map { File(home, it) }.filter { it.isDirectory }

private val CLAVE_VALOR = Regex("\"(\\w+)\"\\s+\"([^\"]*)\"")
/** Cosas que Steam instala y no son juegos. */
private val NO_JUEGOS = listOf("proton", "steam linux runtime", "steamworks")

private fun claves(archivo: File, clave: String): List<String> =
    runCatching { archivo.readLines() }.getOrDefault(emptyList())
        .mapNotNull { CLAVE_VALOR.find(it)?.takeIf { m -> m.groupValues[1] == clave }?.groupValues?.get(2) }

/**
 * Juegos instalados en las bibliotecas de Steam de [raices]: cada raíz y las rutas de su `libraryfolders.vdf`
 * (otros discos). Lee `appid` y `name` de cada `appmanifest_*.acf`; lo ilegible se salta.
 */
fun leerJuegosSteam(raices: List<File>): List<JuegoSteam> {
    val bibliotecas = raices.flatMap { r -> listOf(r) + claves(File(r, "steamapps/libraryfolders.vdf"), "path").map(::File) }
        .filter { it.isDirectory }
        .distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.path) }
    val juegos = linkedMapOf<String, JuegoSteam>()
    for (b in bibliotecas) {
        val acfs = File(b, "steamapps").listFiles { f -> f.name.startsWith("appmanifest_") && f.name.endsWith(".acf") } ?: continue
        for (acf in acfs.sortedBy { it.name }) {
            val appid = claves(acf, "appid").firstOrNull() ?: continue
            val nombre = claves(acf, "name").firstOrNull()?.takeIf { it.isNotBlank() } ?: continue
            if (NO_JUEGOS.any { simplificar(nombre).startsWith(it) }) continue
            juegos.putIfAbsent(appid, JuegoSteam(appid, nombre))
        }
    }
    return juegos.values.toList()
}

private fun normalizarJuego(t: String) = simplificar(t).replace(Regex("[^a-z0-9]"), " ").replace(Regex("\\s+"), " ").trim()

/** El juego cuyo nombre encaja con [pedido], sin mirar tildes, mayúsculas ni signos («counter strike» → «Counter-Strike 2»). */
fun buscarJuego(pedido: String, juegos: List<JuegoSteam>): JuegoSteam? =
    mejorCoincidencia(normalizarJuego(pedido), juegos.map { normalizarJuego(it.nombre) to it.appid })
        ?.let { id -> juegos.first { it.appid == id } }
