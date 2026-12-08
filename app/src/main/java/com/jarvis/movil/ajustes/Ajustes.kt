package com.jarvis.movil.ajustes

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.movil.activacion.Sensibilidad
import com.jarvis.movil.llm.CatalogoModelos
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.almacen by preferencesDataStore(name = "ajustes")

/** Preferencias de Juan, guardadas en el teléfono. */
class Ajustes(private val context: Context) {
    private object Claves {
        val MODELO = stringPreferencesKey("modelo")
        val CIUDAD = stringPreferencesKey("ciudad")
        val VELOCIDAD = floatPreferencesKey("velocidad_voz")
        val CONVERSACION = intPreferencesKey("segundos_conversacion")
        val OYE_JARVIS = booleanPreferencesKey("oye_jarvis")
        val SENSIBILIDAD = stringPreferencesKey("sensibilidad")
    }

    val modeloId: Flow<String> = context.almacen.data.map { it[Claves.MODELO] ?: CatalogoModelos.predeterminado.id }
    val ciudad: Flow<String> = context.almacen.data.map { it[Claves.CIUDAD] ?: "Cali" }
    val velocidadVoz: Flow<Float> = context.almacen.data.map { it[Claves.VELOCIDAD] ?: 1.0f }
    val segundosConversacion: Flow<Int> = context.almacen.data.map { it[Claves.CONVERSACION] ?: 7 }
    /** Interruptor «Escuchar “Oye Jarvis”». */
    val oyeJarvis: Flow<Boolean> = context.almacen.data.map { it[Claves.OYE_JARVIS] ?: false }
    val sensibilidad: Flow<Sensibilidad> = context.almacen.data.map { p ->
        Sensibilidad.entries.firstOrNull { it.name == p[Claves.SENSIBILIDAD] } ?: Sensibilidad.MEDIA
    }

    suspend fun guardar(
        modeloId: String? = null,
        ciudad: String? = null,
        velocidadVoz: Float? = null,
        segundosConversacion: Int? = null,
        oyeJarvis: Boolean? = null,
        sensibilidad: Sensibilidad? = null,
    ) {
        context.almacen.edit { p ->
            modeloId?.let { p[Claves.MODELO] = it }
            ciudad?.let { p[Claves.CIUDAD] = it }
            velocidadVoz?.let { p[Claves.VELOCIDAD] = it }
            segundosConversacion?.let { p[Claves.CONVERSACION] = it }
            oyeJarvis?.let { p[Claves.OYE_JARVIS] = it }
            sensibilidad?.let { p[Claves.SENSIBILIDAD] = it.name }
        }
    }
}
