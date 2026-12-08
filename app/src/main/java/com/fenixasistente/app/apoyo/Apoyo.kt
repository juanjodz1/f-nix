package com.fenixasistente.app.apoyo

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

/** Los productos de «Apoya el proyecto» en Play Console (pago único, no consumibles), de menor a mayor. */
val PRODUCTOS_APOYO = listOf("apoyo_cafe", "apoyo_almuerzo", "apoyo_grande")

enum class EstadoCompra { COMPRADA, PENDIENTE, OTRO }

/** Lo que importa de una compra de Google Play, sin depender de la librería (para poder probarlo). */
data class CompraVista(val productos: List<String>, val estado: EstadoCompra, val reconocida: Boolean, val token: String)

data class ProductoApoyo(val id: String, val titulo: String, val precio: String)

private fun CompraVista.esDeApoyo() = productos.any { it in PRODUCTOS_APOYO }

/** Apoyó si tiene alguna compra de apoyo ya pagada. Una pendiente (p. ej. pago en efectivo) aún no cuenta. */
fun esApoyador(compras: List<CompraVista>): Boolean = compras.any { it.esDeApoyo() && it.estado == EstadoCompra.COMPRADA }

/** Compras pagadas que falta reconocer: si no se reconocen en 3 días, Google las reembolsa. */
fun porReconocer(compras: List<CompraVista>): List<CompraVista> =
    compras.filter { it.esDeApoyo() && it.estado == EstadoCompra.COMPRADA && !it.reconocida }

/**
 * Estado de apoyo tras consultar todas las compras. Si la consulta falló (Play desconectado, sin red), devuelve
 * null: se mantiene el último estado conocido en vez de quitar los colores a quien sí apoyó.
 */
fun apoyoTrasConsulta(consultaOk: Boolean, compras: List<CompraVista>): Boolean? =
    if (consultaOk) esApoyador(compras) else null

/** En el orden de [PRODUCTOS_APOYO] (café, almuerzo, grande). */
fun ordenarProductos(p: List<ProductoApoyo>): List<ProductoApoyo> = p.sortedBy { PRODUCTOS_APOYO.indexOf(it.id) }

/** La tienda de apoyos. Sin Google Play (APK de GitHub, emulador sin Play) `disponible` queda en false. */
interface TiendaApoyo {
    val disponible: StateFlow<Boolean>
    val apoyador: StateFlow<Boolean>
    val productos: StateFlow<List<ProductoApoyo>>
    suspend fun conectar()
    fun comprar(activity: Activity, id: String)
}
