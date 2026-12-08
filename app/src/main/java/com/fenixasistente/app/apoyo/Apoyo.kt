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

/** Cómo se apoya en esta versión de Fénix. */
sealed interface FormaApoyo {
    /** Versión de Play: con los pagos de Google («Apoya el proyecto»). */
    data object Play : FormaApoyo
    /** Versión de GitHub: abre la página de donaciones (Ko-fi) en el navegador. */
    data class Enlace(val url: String) : FormaApoyo
    /** Sin Play ni enlace (p. ej. compilada a mano): no se muestra el botón. */
    data object Ninguna : FormaApoyo
}

/**
 * [enlaceDonar] solo viene lleno en el APK de GitHub (`-Pdonar=…` al compilar): Google Play prohíbe enlaces a pagos
 * externos, así que el AAB de Play no lo lleva (ni siquiera el texto «ko-fi»: que sea de Ko-fi lo exige build.gradle).
 */
fun formaApoyo(enlaceDonar: String, playDisponible: Boolean): FormaApoyo = when {
    enlaceDonar.startsWith("https://") -> FormaApoyo.Enlace(enlaceDonar)
    playDisponible -> FormaApoyo.Play
    else -> FormaApoyo.Ninguna
}

/** En la versión de GitHub no hay forma de comprobar quién donó: los colores de la bolita quedan libres para todos. */
fun coloresLibres(enlaceDonar: String, apoyador: Boolean): Boolean =
    apoyador || formaApoyo(enlaceDonar, playDisponible = false) is FormaApoyo.Enlace

/** La tienda de apoyos. Sin Google Play (APK de GitHub, emulador sin Play) `disponible` queda en false. */
interface TiendaApoyo {
    val disponible: StateFlow<Boolean>
    val apoyador: StateFlow<Boolean>
    val productos: StateFlow<List<ProductoApoyo>>
    suspend fun conectar()
    fun comprar(activity: Activity, id: String)
}
