// Copiado de app/.../bolita/PaletaBolita.kt. Si cambias una, cambia la otra.
package com.fenixasistente.pc.ventanas


import androidx.compose.ui.graphics.Color

/**
 * Colores de la bolita. Fuego es el de siempre; los demás se desbloquean como agradecimiento a quien apoya el
 * proyecto (no dan ninguna función extra).
 */
enum class PaletaBolita(
    val nombre: String,
    val deApoyo: Boolean,
    val nucleo: Color,
    val halo: Color,
    val fondoHalo: Color,
    val anilloDesde: Color,
    val anilloHasta: Color,
    val marcas: Color,
    val chispa: Color,
    val fragmento: Color,
) {
    FUEGO(
        "Fuego", false,
        nucleo = Color(255, 240, 200), halo = Color(255, 150, 40), fondoHalo = Color(190, 60, 10),
        anilloDesde = Color(255, 120, 30), anilloHasta = Color(255, 220, 120),
        marcas = Color(255, 170, 80), chispa = Color(255, 190, 90), fragmento = Color(255, 230, 160),
    ),
    ZAFIRO(
        "Zafiro", true,
        nucleo = Color(190, 245, 255), halo = Color(60, 180, 255), fondoHalo = Color(15, 90, 190),
        anilloDesde = Color(70, 170, 255), anilloHasta = Color(205, 255, 255),
        marcas = Color(110, 200, 255), chispa = Color(120, 210, 255), fragmento = Color(170, 235, 255),
    ),
    ESMERALDA(
        "Esmeralda", true,
        nucleo = Color(205, 255, 225), halo = Color(40, 220, 130), fondoHalo = Color(10, 120, 70),
        anilloDesde = Color(60, 200, 120), anilloHasta = Color(190, 255, 215),
        marcas = Color(100, 230, 160), chispa = Color(110, 240, 170), fragmento = Color(170, 255, 210),
    ),
    AMATISTA(
        "Amatista", true,
        nucleo = Color(240, 215, 255), halo = Color(170, 90, 255), fondoHalo = Color(90, 30, 170),
        anilloDesde = Color(150, 80, 240), anilloHasta = Color(235, 200, 255),
        marcas = Color(190, 140, 255), chispa = Color(200, 150, 255), fragmento = Color(230, 200, 255),
    ),
}

/** La que se ve: una de apoyo solo si la persona es apoyadora; si no (o si se reembolsó), Fuego. */
fun paletaVisible(elegida: PaletaBolita, apoyador: Boolean): PaletaBolita =
    if (elegida.deApoyo && !apoyador) PaletaBolita.FUEGO else elegida

/** Lo guardado en Ajustes; un valor desconocido o ausente es Fuego. */
fun paletaPorNombre(nombre: String?): PaletaBolita =
    PaletaBolita.entries.firstOrNull { it.name == nombre } ?: PaletaBolita.FUEGO
