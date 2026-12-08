package com.fenixasistente.app.apoyo

import com.fenixasistente.app.apoyo.EstadoCompra.COMPRADA
import com.fenixasistente.app.apoyo.EstadoCompra.PENDIENTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApoyoTest {
    private fun compra(producto: String, estado: EstadoCompra, reconocida: Boolean = true, token: String = "t") =
        CompraVista(listOf(producto), estado, reconocida, token)

    @Test fun productosFijos() = assertEquals(listOf("apoyo_cafe", "apoyo_almuerzo", "apoyo_grande"), PRODUCTOS_APOYO)
    @Test fun compradaDeApoyoDesbloquea() = assertTrue(esApoyador(listOf(compra("apoyo_cafe", COMPRADA))))
    @Test fun cualquieraDeLosTresDesbloquea() = assertTrue(esApoyador(listOf(compra("apoyo_grande", COMPRADA, reconocida = false))))
    @Test fun pendienteNoDesbloquea() = assertFalse(esApoyador(listOf(compra("apoyo_cafe", PENDIENTE))))
    @Test fun productoAjenoNoDesbloquea() = assertFalse(esApoyador(listOf(compra("otra_cosa", COMPRADA))))
    // Un reembolso hace que la compra ya no aparezca en la consulta: lista vacía.
    @Test fun sinComprasNoEsApoyador() = assertFalse(esApoyador(emptyList()))
    @Test fun reconoceSoloCompradasSinReconocer() {
        val compras = listOf(
            compra("apoyo_cafe", COMPRADA, reconocida = false, token = "a"),
            compra("apoyo_almuerzo", COMPRADA, reconocida = true, token = "b"),
            compra("apoyo_grande", PENDIENTE, reconocida = false, token = "c"),
        )
        assertEquals(listOf("a"), porReconocer(compras).map { it.token })
    }
    @Test fun noReconoceProductosAjenos() =
        assertEquals(emptyList<CompraVista>(), porReconocer(listOf(compra("otra_cosa", COMPRADA, reconocida = false))))
    @Test fun ordenaProductosComoLaLista() {
        val desordenados = listOf(ProductoApoyo("apoyo_grande", "G", "$10"), ProductoApoyo("apoyo_cafe", "C", "$2"))
        assertEquals(listOf("apoyo_cafe", "apoyo_grande"), ordenarProductos(desordenados).map { it.id })
    }

    private fun pagada() = CompraVista(listOf("apoyo_cafe"), EstadoCompra.COMPRADA, true, "t")

    @Test fun consultaFallidaNoCambiaElEstado() =
        assertEquals(null, apoyoTrasConsulta(consultaOk = false, compras = emptyList()))

    @Test fun consultaBuenaSinComprasQuitaElApoyo() =
        assertEquals(false, apoyoTrasConsulta(consultaOk = true, compras = emptyList()))

    @Test fun consultaBuenaConCompraDaElApoyo() =
        assertEquals(true, apoyoTrasConsulta(consultaOk = true, compras = listOf(pagada())))

    // Versión de GitHub: enlace a Ko-fi. Versión de Play: sin enlace (Play prohíbe pagos externos), pagos de Google.
    @Test fun conEnlaceUsaKofiAunqueHayaPlay() =
        assertEquals(FormaApoyo.Enlace("https://ko-fi.com/fenix"), formaApoyo("https://ko-fi.com/fenix", playDisponible = true))
    @Test fun sinEnlaceUsaPlay() = assertEquals(FormaApoyo.Play, formaApoyo("", playDisponible = true))
    @Test fun sinEnlaceNiPlayNoSeMuestra() = assertEquals(FormaApoyo.Ninguna, formaApoyo("", playDisponible = false))
    @Test fun enlaceSinHttpsSeIgnora() =
        assertEquals(FormaApoyo.Ninguna, formaApoyo("http://ko-fi.com/fenix", playDisponible = false))

    @Test fun enGithubLosColoresSonLibres() = assertEquals(true, coloresLibres("https://ko-fi.com/fenix", apoyador = false))
    @Test fun enPlaySoloParaQuienApoyo() {
        assertEquals(false, coloresLibres("", apoyador = false))
        assertEquals(true, coloresLibres("", apoyador = true))
    }
}
