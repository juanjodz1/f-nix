package com.fenixasistente.pc.motor

import com.fenixasistente.app.llm.CatalogoModelos
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/**
 * llama-server de verdad con un modelo de visión (cualquiera pequeño sirve, p. ej. SmolVLM-256M).
 * FENIX_SERVIDOR=…/llama-server FENIX_MODELO_VISION=…gguf FENIX_PROYECTOR=…mmproj.gguf ./gradlew :pc:test --tests '*VisionIntegracion*'
 */
class VisionIntegracionTest {
    @Test fun elModeloMiraLaImagen() = runBlocking {
        val servidor = System.getenv("FENIX_SERVIDOR")
        val modelo = System.getenv("FENIX_MODELO_VISION")
        val proyector = System.getenv("FENIX_PROYECTOR")
        assumeTrue("sin llama-server ni modelo de visión", servidor != null && modelo != null && proyector != null)
        val img = BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply {
            color = Color.WHITE; fillRect(0, 0, 640, 360)
            color = Color.BLACK; font = Font(Font.SANS_SERIF, Font.BOLD, 96); drawString("HELLO", 150, 220)
            dispose()
        }
        val png = ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
        val motor = MotorServidor({ File(servidor) }, { File(modelo) }, { File(proyector) }, { CatalogoModelos.QWEN_VL_7B },
            LanzadorReal(Files.createTempFile("llama", ".log").toFile()), OkHttpClient(), GlobalScope)
        try {
            val r = motor.verImagen("What word is written in the image?", png, maxTokens = 30)
            println("Respuesta del modelo: $r")
            assertTrue(r, r.isNotBlank())
        } finally {
            motor.liberar()
            Thread.sleep(1000)
        }
    }
}
