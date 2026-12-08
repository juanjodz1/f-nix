package com.fenixasistente.app.ajustes

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.bolita.paletaPorNombre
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
        val PALETA = stringPreferencesKey("paleta")
        val APOYADOR = booleanPreferencesKey("apoyador_cache")
        val BIENVENIDA = booleanPreferencesKey("bienvenida_completa")
        val VELOCIDAD = floatPreferencesKey("velocidad_voz")
        val CONVERSACION = intPreferencesKey("segundos_conversacion")
        val DESPERTAR_VOZ = booleanPreferencesKey("despertar_voz")
        val SENSIBILIDAD = stringPreferencesKey("sensibilidad")
    }

    val modeloId: Flow<String> = context.almacen.data.map { it[Claves.MODELO] ?: CatalogoModelos.predeterminado.id }
    val ciudad: Flow<String> = context.almacen.data.map { it[Claves.CIUDAD] ?: "" }
    /** Cómo se llama el usuario (lo escribe en la bienvenida); vacío si no lo dio. */
    val nombre: Flow<String> = context.almacen.data.map { it[Claves.NOMBRE] ?: "" }
    /** Color elegido para la bolita (puede ser uno de apoyo; lo que se ve lo decide paletaVisible). */
    val paleta: Flow<PaletaBolita> = context.almacen.data.map { paletaPorNombre(it[Claves.PALETA]) }
    /** Último estado de apoyador conocido (para cuando Google Play no responde). */
    val apoyadorCache: Flow<Boolean> = context.almacen.data.map { it[Claves.APOYADOR] ?: false }
    /** true cuando el usuario terminó (o saltó) la bienvenida. */
    val bienvenidaCompleta: Flow<Boolean> = context.almacen.data.map { it[Claves.BIENVENIDA] ?: false }
    val velocidadVoz: Flow<Float> = context.almacen.data.map { it[Claves.VELOCIDAD] ?: 1.0f }
    val segundosConversacion: Flow<Int> = context.almacen.data.map { it[Claves.CONVERSACION] ?: 7 }
    /** Interruptor «Escuchar “Fénix, despierta”». */
    val despertarVoz: Flow<Boolean> = context.almacen.data.map { it[Claves.DESPERTAR_VOZ] ?: false }
    val sensibilidad: Flow<Sensibilidad> = context.almacen.data.map { p ->
        Sensibilidad.entries.firstOrNull { it.name == p[Claves.SENSIBILIDAD] } ?: Sensibilidad.MEDIA
    }

    suspend fun guardar(
        modeloId: String? = null,
        ciudad: String? = null,
        nombre: String? = null,
        paleta: PaletaBolita? = null,
        apoyadorCache: Boolean? = null,
        bienvenidaCompleta: Boolean? = null,
        velocidadVoz: Float? = null,
        segundosConversacion: Int? = null,
        despertarVoz: Boolean? = null,
        sensibilidad: Sensibilidad? = null,
    ) {
        context.almacen.edit { p ->
            modeloId?.let { p[Claves.MODELO] = it }
            ciudad?.let { p[Claves.CIUDAD] = it }
            nombre?.let { p[Claves.NOMBRE] = it }
            paleta?.let { p[Claves.PALETA] = it.name }
            apoyadorCache?.let { p[Claves.APOYADOR] = it }
            bienvenidaCompleta?.let { p[Claves.BIENVENIDA] = it }
            velocidadVoz?.let { p[Claves.VELOCIDAD] = it }
            segundosConversacion?.let { p[Claves.CONVERSACION] = it }
            despertarVoz?.let { p[Claves.DESPERTAR_VOZ] = it }
            sensibilidad?.let { p[Claves.SENSIBILIDAD] = it.name }
        }
    }
}
