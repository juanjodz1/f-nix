package com.fenixasistente.app.apoyo

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.fenixasistente.app.ajustes.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * «Apoya el proyecto» con Google Play Billing. Si Play no está (APK de GitHub) o falla, `disponible` queda en false
 * y el estado de apoyador sale de la última vez que se supo (guardado en Ajustes).
 * Sin probar hasta subir la app a una pista de prueba de Play Console.
 */
class TiendaPlay(context: Context, private val cache: Ajustes, private val alcance: CoroutineScope) : TiendaApoyo {
    private val _disponible = MutableStateFlow(false)
    private val _apoyador = MutableStateFlow(false)
    private val _productos = MutableStateFlow<List<ProductoApoyo>>(emptyList())
    override val disponible: StateFlow<Boolean> = _disponible.asStateFlow()
    override val apoyador: StateFlow<Boolean> = _apoyador.asStateFlow()
    override val productos: StateFlow<List<ProductoApoyo>> = _productos.asStateFlow()

    private var detalles: Map<String, ProductDetails> = emptyMap()

    private val cliente = BillingClient.newBuilder(context.applicationContext)
        .setListener { r, compras -> if (r.responseCode == BillingClient.BillingResponseCode.OK && compras != null) alcance.launch { procesar(compras, todas = false) } }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    override suspend fun conectar() {
        _apoyador.value = cache.apoyadorCache.first()
        val r = runCatching { iniciar() }.getOrNull()
        if (r?.responseCode != BillingClient.BillingResponseCode.OK) {
            Log.i(TAG, "Google Play Billing no disponible: ${r?.debugMessage}")
            _disponible.value = false
            return
        }
        runCatching {
            val params = QueryProductDetailsParams.newBuilder().setProductList(PRODUCTOS_APOYO.map {
                QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
            }).build()
            val res = cliente.queryProductDetails(params)
            detalles = res.productDetailsList.orEmpty().associateBy { it.productId }
            _productos.value = ordenarProductos(detalles.values.map { d ->
                ProductoApoyo(d.productId, d.name, d.oneTimePurchaseOfferDetails?.formattedPrice ?: "")
            })
            val consulta = cliente.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            )
            val ok = consulta.billingResult.responseCode == BillingClient.BillingResponseCode.OK
            if (!ok) Log.i(TAG, "Consulta de compras falló: ${consulta.billingResult.debugMessage}")
            procesar(consulta.purchasesList, todas = true, consultaOk = ok)
            _disponible.value = detalles.isNotEmpty()
        }.onFailure { Log.w(TAG, "No pude consultar Play", it); _disponible.value = false }
    }

    private suspend fun iniciar(): BillingResult = suspendCancellableCoroutine { cont ->
        cliente.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) { if (cont.isActive) cont.resume(r) }
            override fun onBillingServiceDisconnected() {}
        })
    }

    /** `todas` = la lista completa de Play (sirve para quitar el apoyo tras un reembolso); si no, solo compras nuevas. */
    private suspend fun procesar(compras: List<Purchase>, todas: Boolean, consultaOk: Boolean = true) {
        val vistas = compras.map { it.aVista() }
        porReconocer(vistas).forEach { c ->
            runCatching { cliente.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(c.token).build()) }
                .onSuccess { r ->
                    if (r.responseCode != BillingClient.BillingResponseCode.OK) Log.w(TAG, "No pude reconocer la compra: ${r.debugMessage}")
                }
                .onFailure { Log.w(TAG, "No pude reconocer la compra", it) }
        }
        val apoya = (if (todas) apoyoTrasConsulta(consultaOk, vistas) else esApoyador(vistas).takeIf { it }) ?: return
        _apoyador.value = apoya
        cache.guardar(apoyadorCache = apoya)
    }

    override fun comprar(activity: Activity, id: String) {
        val d = detalles[id] ?: return
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()
        )).build()
        cliente.launchBillingFlow(activity, params)
    }

    private fun Purchase.aVista() = CompraVista(
        productos = products,
        estado = when (purchaseState) {
            Purchase.PurchaseState.PURCHASED -> EstadoCompra.COMPRADA
            Purchase.PurchaseState.PENDING -> EstadoCompra.PENDIENTE
            else -> EstadoCompra.OTRO
        },
        reconocida = isAcknowledged,
        token = purchaseToken,
    )

    private companion object { const val TAG = "Fenix" }
}
