package com.fenixasistente.app.panel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** La contraseña y la copia del panel no van en las copias de seguridad de Google ni al pasar a otro teléfono. */
class CopiasDeSeguridadTest {
    private fun archivo(ruta: String) = listOf(File(ruta), File("app/$ruta")).first { it.exists() }

    @Test fun elManifiestoUsaLasReglas() {
        val m = archivo("src/main/AndroidManifest.xml").readText()
        assertTrue(m, "android:dataExtractionRules=\"@xml/reglas_copia\"" in m)
        assertTrue(m, "android:fullBackupContent=\"@xml/copia_completa\"" in m)
    }

    @Test fun lasReglasExcluyenCuentaYCopia() {
        val cuenta = "path=\"$ARCHIVO_CUENTA_PANEL.xml\""
        val nueva = archivo("src/main/res/xml/reglas_copia.xml").readText()
        // Android 12+: copia en la nube y paso a otro teléfono.
        assertTrue(nueva, Regex("<cloud-backup[\\s\\S]*</cloud-backup>").find(nueva)!!.value.let { cuenta in it && "path=\"panel/\"" in it })
        assertTrue(nueva, Regex("<device-transfer[\\s\\S]*</device-transfer>").find(nueva)!!.value.let { cuenta in it && "path=\"panel/\"" in it })
        val vieja = archivo("src/main/res/xml/copia_completa.xml").readText()
        assertTrue(vieja, "domain=\"sharedpref\" $cuenta" in vieja && "domain=\"file\" path=\"panel/\"" in vieja)
    }
}
