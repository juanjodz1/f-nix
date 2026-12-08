package com.fenixasistente.app.ajustes

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.app.llm.CatalogoModelos
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.almacen by preferencesDataStore(name = "ajustes")

/** Preferencias del usuario, guardadas en el teléfono. */
class Ajustes(private val context: Context) {
    private object Claves {
        val MODELO = stringPreferencesKey("modelo")
        val CIUDAD = stringPreferencesKey("ciudad")
        val NOMBRE = stringPreferencesKey("nombre")
        val VELOCIDAD = floatPreferencesKey("velocidad_voz")
        val CONVERSACION = intPreferencesKey("segundos_conversacion")
        val OYE_FENIX = booleanPreferencesKey("oye_fenix")
        val SENSIBILIDAD = stringPreferencesKey("sensibilidad")
    }

    val modeloId: Flow<String> = context.almacen.data.map { it[Claves.MODELO] ?: CatalogoModelos.predeterminado.id }
    val ciudad: Flow<String> = context.almacen.data.map { it[Claves.CIUDAD] ?: "" }
    /** Cómo se llama el usuario (lo escribe en la bienvenida); vacío si no lo dio. */
    val nombre: Flow<String> = context.almacen.data.map { it[Claves.NOMBRE] ?: "" }
    val velocidadVoz: Flow<Float> = context.almacen.data.map { it[Claves.VELOCIDAD] ?: 1.0f }
    val segundosConversacion: Flow<Int> = context.almacen.data.map { it[Claves.CONVERSACION] ?: 7 }
    /** Interruptor «Escuchar “Oye Fénix”». */
    val oyeFenix: Flow<Boolean> = context.almacen.data.map { it[Claves.OYE_FENIX] ?: false }
    val sensibilidad: Flow<Sensibilidad> = context.almacen.data.map { p ->
        Sensibilidad.entries.firstOrNull { it.name == p[Claves.SENSIBILIDAD] } ?: Sensibilidad.MEDIA
    }

    suspend fun guardar(
        modeloId: String? = null,
        ciudad: String? = null,
        nombre: String? = null,
        velocidadVoz: Float? = null,
        segundosConversacion: Int? = null,
        oyeFenix: Boolean? = null,
        sensibilidad: Sensibilidad? = null,
    ) {
        context.almacen.edit { p ->
            modeloId?.let { p[Claves.MODELO] = it }
            ciudad?.let { p[Claves.CIUDAD] = it }
            nombre?.let { p[Claves.NOMBRE] = it }
            velocidadVoz?.let { p[Claves.VELOCIDAD] = it }
            segundosConversacion?.let { p[Claves.CONVERSACION] = it }
            oyeFenix?.let { p[Claves.OYE_FENIX] = it }
            sensibilidad?.let { p[Claves.SENSIBILIDAD] = it.name }
        }
    }
}
