package com.fenixasistente.app.herramientas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import androidx.core.content.ContextCompat

data class Contacto(val nombre: String, val numero: String)

sealed interface BusquedaContacto {
    data class Uno(val c: Contacto) : BusquedaContacto
    data class Varios(val opciones: List<Contacto>) : BusquedaContacto
    data object Ninguno : BusquedaContacto
}

private fun soloDigitos(n: String) = n.filter { it.isDigit() }

/**
 * Busca sin tildes ni mayúsculas. El nombre completo exacto gana; si no, todos los que contienen la consulta como
 * palabras enteras («ana» → Ana López y Ana Ruiz, no Juana). Nunca elige uno entre varios.
 */
fun buscarContacto(consulta: String, todos: List<Contacto>): BusquedaContacto {
    val q = simplificar(consulta).trim('.', ',', '?', '!').removePrefix("a ").trim()
    val r = buscarExacto(q, todos)
    // «mi mamá» → «mamá» (salvo que haya un contacto que se llame así, como «Mi Amor»).
    val sinMi = q.removePrefix("mis ").removePrefix("mi ").trim()
    return if (r == BusquedaContacto.Ninguno && sinMi != q) buscarExacto(sinMi, todos) else r
}

private fun buscarExacto(q: String, todos: List<Contacto>): BusquedaContacto {
    if (q.isEmpty()) return BusquedaContacto.Ninguno
    // El mismo contacto con el mismo número escrito distinto cuenta una vez.
    val unicos = todos.distinctBy { simplificar(it.nombre) to soloDigitos(it.numero).takeLast(10) }
    val exactos = unicos.filter { simplificar(it.nombre) == q }
    val candidatos = exactos.ifEmpty {
        val palabra = Regex("(^|\\s)" + Regex.escape(q) + "(\\s|$)")
        unicos.filter { palabra.containsMatchIn(simplificar(it.nombre)) }
    }
    return when (candidatos.size) {
        0 -> BusquedaContacto.Ninguno
        1 -> BusquedaContacto.Uno(candidatos[0])
        else -> BusquedaContacto.Varios(candidatos)
    }
}

/** Lee los contactos del teléfono; null si no hay permiso. */
fun interface LectorContactos {
    suspend fun todos(): List<Contacto>?
}

class LectorContactosAndroid(private val context: Context) : LectorContactos {
    override suspend fun todos(): List<Contacto>? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val lista = mutableListOf<Pair<Contacto, Boolean>>()
        context.contentResolver.query(
            P.CONTENT_URI, arrayOf(P.DISPLAY_NAME, P.NUMBER, P.TYPE), null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val nombre = c.getString(0) ?: continue
                val numero = c.getString(1) ?: continue
                lista += Contacto(nombre, numero) to (c.getInt(2) == P.TYPE_MOBILE)
            }
        }
        // Un número por nombre: el celular primero.
        return lista.sortedByDescending { it.second }.map { it.first }.distinctBy { simplificar(it.nombre) }
    }
}
