package com.fenixasistente.pc.sistema

const val RUTA_ATAJO = "/org/gnome/settings-daemon/plugins/media-keys/custom-keybindings/fenix/"
const val COMANDO_ATAJO = "sh -c 'mkdir -p \"\$XDG_RUNTIME_DIR/fenix\" && touch \"\$XDG_RUNTIME_DIR/fenix/hablar\"'"
const val TECLA_ATAJO = "<Super>f"
private const val ESQUEMA = "org.gnome.settings-daemon.plugins.media-keys"

/** Agrega [ruta] a la lista de atajos personalizados tal como la da `gsettings get` («@as []», «['/a/']»…). */
fun agregarRuta(lista: String, ruta: String): String {
    val rutas = Regex("'([^']*)'").findAll(lista).map { it.groupValues[1] }.toMutableList()
    if (ruta !in rutas) rutas += ruta
    return rutas.joinToString(", ", "[", "]") { "'$it'" }
}

/** Crea (o rehace) el atajo «Hablar con Fénix» = Super+F en GNOME. false si algo falló. */
suspend fun crearAtajo(comandos: Comandos): Boolean {
    val actual = comandos.correr("gsettings", "get", ESQUEMA, "custom-keybindings")
    if (actual.codigo != 0) return false
    val propio = "$ESQUEMA.custom-keybinding:$RUTA_ATAJO"
    val pasos = listOf(
        arrayOf("gsettings", "set", propio, "name", "Hablar con Fénix"),
        arrayOf("gsettings", "set", propio, "command", COMANDO_ATAJO),
        arrayOf("gsettings", "set", propio, "binding", TECLA_ATAJO),
        arrayOf("gsettings", "set", ESQUEMA, "custom-keybindings", agregarRuta(actual.texto, RUTA_ATAJO)),
    )
    return pasos.all { comandos.correr(*it).codigo == 0 }
}
