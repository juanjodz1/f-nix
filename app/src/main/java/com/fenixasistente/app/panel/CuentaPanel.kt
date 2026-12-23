package com.fenixasistente.app.panel

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Archivo de preferencias propio de «Mi panel» (excluido de las copias de seguridad: ver res/xml/reglas_copia.xml). */
const val ARCHIVO_CUENTA_PANEL = "panel_cuenta"
private const val CLAVE_CUENTA = "cuenta"

/** Cifra y descifra bytes. En el teléfono, [CifradorKeystore]; en las pruebas, uno de mentira. */
interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(datos: ByteArray): ByteArray
}

/**
 * AES-256-GCM con una clave que vive en Android Keystore y no sale de él. El resultado lleva el IV (12 bytes) delante.
 * Si la clave se pierde (otro teléfono, datos borrados), descifrar falla y la cuenta se toma como no guardada.
 */
class CifradorKeystore(private val alias: String = "fenix_mi_panel") : Cifrador {
    private fun clave(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (almacen.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
        }.generateKey()
    }

    override fun cifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, clave()) }
        return c.iv + c.doFinal(datos)
    }

    override fun descifrar(datos: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, datos, 0, 12)) }
        return c.doFinal(datos, 12, datos.size - 12)
    }
}

/** Correo y contraseña de aplicación de Google. Nunca se escriben en un registro: [toString] no los muestra. */
data class CuentaCorreo(val correo: String, val clave: String) {
    override fun toString() = "CuentaCorreo(***)"
}

/** Lo mínimo para no guardar algo que seguro no sirve. La contraseña de aplicación son 16 letras (Google las muestra con espacios). */
fun cuentaValida(correo: String, clave: String): Boolean =
    Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+").matches(correo.trim()) && clave.filterNot(Char::isWhitespace).length >= 16

/** La cuenta de «Mi panel», cifrada en su propio archivo de preferencias. Sin cuenta, la función está apagada. */
class CuentaPanel(private val prefs: SharedPreferences, private val cifrador: Cifrador) {
    /** Encendida = hay cuenta y se puede descifrar (la misma idea que usa el repositorio). */
    val activa: Boolean get() = leer() != null

    /** Hay algo guardado que ya no se puede descifrar (p. ej. la clave de Keystore se perdió): hay que guardarla otra vez. */
    val ilegible: Boolean get() = prefs.contains(CLAVE_CUENTA) && leer() == null

    fun guardar(correo: String, clave: String) {
        val claro = (correo.trim() + "\u0000" + clave.filterNot(Char::isWhitespace)).toByteArray(Charsets.UTF_8)
        val cifrado = cifrador.cifrar(claro)
        claro.fill(0)
        prefs.edit().putString(CLAVE_CUENTA, Base64.encodeToString(cifrado, Base64.NO_WRAP)).commit()
    }

    fun leer(): CuentaCorreo? {
        val guardado = prefs.getString(CLAVE_CUENTA, null) ?: return null
        return runCatching {
            val partes = cifrador.descifrar(Base64.decode(guardado, Base64.NO_WRAP)).toString(Charsets.UTF_8).split('\u0000')
            if (partes.size == 2 && partes.none(String::isEmpty)) CuentaCorreo(partes[0], partes[1]) else null
        }.getOrNull()
    }

    fun borrar() {
        prefs.edit().remove(CLAVE_CUENTA).commit()
    }
}
