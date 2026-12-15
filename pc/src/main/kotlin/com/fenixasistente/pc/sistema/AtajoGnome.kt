package com.fenixasistente.pc.sistema

private const val CARPETA = "/org/gnome/settings-daemon/plugins/media-keys/custom-keybindings"
private const val ESQUEMA = "org.gnome.settings-daemon.plugins.media-keys"

/** El comando que deja la orden [orden] en el buzón de Fénix (ver [Buzon]). */
private fun comandoOrden(orden: String) =
    "sh -c 'mkdir -p \"\$XDG_RUNTIME_DIR/fenix\" && touch \"\$XDG_RUNTIME_DIR/fenix/$orden\"'"

/** Un atajo de teclado de GNOME que manda una orden a Fénix. */
data class AtajoTeclado(val ruta: String, val nombre: String, val tecla: String, val orden: String) {
    val comando: String get() = comandoOrden(orden)
}

const val RUTA_ATAJO = "$CARPETA/fenix/"
const val RUTA_ATAJO_GRANDE = "$CARPETA/fenix-grande/"
const val TECLA_ATAJO = "<Super>f"
val COMANDO_ATAJO = comandoOrden("hablar")

/** Super+F: hablar con Fénix. Super+J: abrir o cerrar la pantalla grande. */
val ATAJOS = listOf(
    AtajoTeclado(RUTA_ATAJO, "Hablar con Fénix", TECLA_ATAJO, "hablar"),
    AtajoTeclado(RUTA_ATAJO_GRANDE, "Pantalla grande de Fénix", "<Super>j", "grande"),
)

/** Agrega [ruta] a la lista de atajos personalizados tal como la da `gsettings get` («@as []», «['/a/']»…). */
fun agregarRuta(lista: String, ruta: String): String {
    val rutas = Regex("'([^']*)'").findAll(lista).map { it.groupValues[1] }.toMutableList()
    if (ruta !in rutas) rutas += ruta
    return rutas.joinToString(", ", "[", "]") { "'$it'" }
}

/** Crea (o rehace) los atajos de [ATAJOS] en GNOME. false si algo falló. */
suspend fun crearAtajo(comandos: Comandos): Boolean {
    val actual = comandos.correr("gsettings", "get", ESQUEMA, "custom-keybindings")
    if (actual.codigo != 0) return false
    val pasos = ATAJOS.flatMap { a ->
        val propio = "$ESQUEMA.custom-keybinding:${a.ruta}"
        listOf(
            arrayOf("gsettings", "set", propio, "name", a.nombre),
            arrayOf("gsettings", "set", propio, "command", a.comando),
            arrayOf("gsettings", "set", propio, "binding", a.tecla),
        )
    } + listOf(arrayOf("gsettings", "set", ESQUEMA, "custom-keybindings",
        ATAJOS.fold(actual.texto) { lista, a -> agregarRuta(lista, a.ruta) }))
    return pasos.all { comandos.correr(*it).codigo == 0 }
}
