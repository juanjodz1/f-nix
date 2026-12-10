package com.fenixasistente.pc.pantalla

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * Achica la captura para que el modelo la lea rápido: una pantalla 1920×1080 entera serían ~2600 trozos de imagen
 * para Qwen2.5-VL; a 1280 de ancho, ~1200. Conserva la proporción y nunca agranda.
 */
fun achicar(png: ByteArray, anchoMax: Int = 1280, altoMax: Int = 1280): ByteArray {
    val img = ImageIO.read(png.inputStream()) ?: return png
    val escala = minOf(anchoMax.toDouble() / img.width, altoMax.toDouble() / img.height)
    if (escala >= 1.0) return png
    val ancho = maxOf(1, Math.round(img.width * escala).toInt())
    val alto = maxOf(1, Math.round(img.height * escala).toInt())
    val nueva = BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB)
    val g = nueva.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.drawImage(img, 0, 0, ancho, alto, null)
    g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(nueva, "png", it) }.toByteArray()
}
