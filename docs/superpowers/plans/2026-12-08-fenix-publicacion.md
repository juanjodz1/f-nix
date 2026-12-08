# Fénix en Google Play — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Convertir Jarvis en **Fénix**, una app gratis y lista para Google Play: nombre propio, «Fénix, despierta», bolita de fuego, bienvenida para cualquier usuario, botón «Apoya el proyecto» y todo lo que exige la tienda.

**Architecture:** La app actual (Kotlin, Compose, llama.cpp, Vosk) cambia de identidad y se le quita lo personal. Las piezas nuevas siguen el patrón del proyecto: lógica pura con pruebas JVM (paletas, apoyo, bienvenida) y una capa fina de Android encima (Billing, pantallas). La página pública vive en otro repositorio (`juanjodz1/fenix-web`, GitHub Pages).

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.3, Compose Material 3, DataStore, Room, Vosk 0.3.75, llama.cpp; nuevo: Google Play Billing Library (`com.android.billingclient:billing-ktx`).

**Spec:** `docs/superpowers/specs/2026-12-08-fenix-publicacion-design.md`

## Global Constraints

- `applicationId` y `namespace` = `com.fenixasistente.app`; `versionCode = 1`, `versionName = "1.0.0"`.
- Ningún texto visible (app, notificaciones, tienda, web) dice «Jarvis», «Iron Man», «Friday» ni «Marvel».
- Frase de activación: **«Fénix, despierta»** → palabras `["fénix", "despierta"]`. La palabra «félix» **nunca** entra en la gramática.
- Bolita por defecto: paleta **Fuego** (naranja). Zafiro (el azul actual), Esmeralda y Amatista son de agradecimiento.
- Productos de Billing, no consumibles: `apoyo_cafe`, `apoyo_almuerzo`, `apoyo_grande`. Tener cualquiera de ellos y estar `PURCHASED` = apoyador. Pagar no da funciones, solo colores.
- Sin anuncios, sin analítica, sin reportes de errores remotos. Lo único que va a internet: descargas de modelos y Google Play Billing.
- Solo el modelo **Qwen2.5-1.5B** (Apache 2.0). El 3B sale del catálogo por su licencia no comercial.
- Política de privacidad: `https://juanjodz1.github.io/fenix-web/privacidad.html`.
- La clave de firma de Juan nunca entra al repositorio ni al chat; Juan firma en su PC.
- Prohibido el permiso `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Play lo restringe); se usa `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`.
- R8/minify apagado en `release` para la 1.0.
- Solo español.
- Aviso destacado (texto fijo, antes de pedir el micrófono para la escucha en segundo plano):
  «Fénix escuchará el micrófono en segundo plano solo para reconocer “Fénix, despierta”. El audio no sale del teléfono.»

## Review Focus

1. **Instalación limpia sin modelo, sin detector y negando todos los permisos.** El chat por texto funciona y nada se cae. La bienvenida se puede saltar y no vuelve a salir una vez completada.
2. **Billing no disponible, compra pendiente o compra reembolsada.** Una compra `PENDING` no desbloquea. Un reembolso vuelve a bloquear en la siguiente consulta. Sin Billing, el botón «Apoya» no aparece. Las compras se reconocen (acknowledge); si no, Google las reembolsa a los 3 días.
3. **Paleta de apoyo guardada pero ya no es apoyador.** Se ve Fuego, sin errores.
4. **Nombre del usuario raro:** vacío, solo espacios, muy largo, con emojis o con saltos de línea. El prompt queda limpio: recortado a 30 caracteres, en una línea, y si está vacío usa una forma neutra.
5. **Frase de activación.** Solo «fénix despierta» seguidas y con cada palabra por encima del umbral. «Oye Fénix», «despierta» sola y «fénix despierto» no la activan.

---

## Antes de la Tarea 1

Cerrar el plan anterior (`docs/superpowers/plans/2026-12-08-oye-jarvis.md`) con su revisión final de toda la rama, como dicta superpowers:executing-plans, **antes** de renombrar nada. Sus correcciones se hacen sobre los nombres viejos.

### Task 1: Identidad Fénix

**Files:**
- Modify: `app/build.gradle.kts` (namespace, applicationId, versión, variables de prueba `JARVIS_*` → `FENIX_*`, propiedad `jarvis.libHost` → `fenix.libHost`)
- Move: `app/src/main/java/com/jarvis/movil/**` → `app/src/main/java/com/fenixasistente/app/**`; ídem `app/src/test/java/...`
- Modify: `AndroidManifest.xml` (label «Fénix», `.FenixApp`), `res/drawable/ic_launcher_foreground.xml` (llama naranja dentro del anillo), `CMakeLists.txt` + `LlamaNativo.kt` (librería `jarvis_llama` → `fenix_llama`)
- Rename: `JarvisApp` → `FenixApp`, `TemaJarvis` → `TemaFenix`
- Modify: todos los textos visibles: chat («Fénix · hora»), Ajustes, `Avisos.kt`, `Frases.kt`, `README.md`
- Test: `app/src/test/java/com/fenixasistente/app/IdentidadTest.kt`

**Interfaces:**
- Produces: paquete raíz `com.fenixasistente.app`, `class FenixApp : Application`, `@Composable fun TemaFenix(content)`

- [ ] **Step 1: Write the failing test**

```kotlin
class IdentidadTest {
    private val raiz = File("src/main")
    private fun fuentes() = raiz.walkTopDown()
        .filter { it.isFile && (it.extension in setOf("kt", "xml", "txt")) && "cpp/llama.cpp" !in it.path }

    @Test fun ningunaFuenteDiceJarvis() {
        val conJarvis = fuentes().filter { it.readText().contains("jarvis", ignoreCase = true) }.map { it.path }.toList()
        assertEquals(emptyList<String>(), conJarvis)
    }

    @Test fun manifiestoSeLlamaFenix() {
        assertTrue(File(raiz, "AndroidManifest.xml").readText().contains("android:label=\"Fénix\""))
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `./gradlew testDebugUnitTest --tests '*IdentidadTest*'`
Expected: FAIL. La lista trae decenas de archivos (aún en `com/jarvis/movil`).

- [ ] **Step 3: Rename**

Mover los paquetes con `git mv`, reemplazar `com.jarvis.movil` → `com.fenixasistente.app` en todo el código y renombrar las clases y la librería nativa. Reescribir los textos visibles a «Fénix». Los identificadores internos con «oyeJarvis» se renombran en la Tarea 3; por ahora pásalos a `oyeFenix` para que la prueba quede verde. El ícono: el mismo lienzo de 108×108 con una llama estilizada naranja (`#FF7A1A` → `#FFD27A`) dentro del anillo.

- [ ] **Step 4: Run the whole suite and build**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug`
Expected: BUILD SUCCESSFUL y `IdentidadTest` en verde. El APK se instala como «Fénix», al lado del Jarvis viejo, porque tiene otro applicationId.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: la app pasa a llamarse Fénix (com.fenixasistente.app)"
```

### Task 2: Sin «Juan»: nombre del usuario

**Files:**
- Modify: `ajustes/Ajustes.kt` (clave `nombre`; `ciudad` por defecto `""`)
- Modify: `asistente/Asistente.kt` (prompt con nombre), `FenixApp.kt` (pasar el nombre)
- Modify: `conversacion/Conversador.kt` (`Mensaje.deJuan` → `delUsuario`), `ui/PantallaChat.kt`, comentarios que dicen «Juan»
- Test: `asistente/AsistenteTest.kt`, `asistente/NombreUsuarioTest.kt`

**Interfaces:**
- Produces: `fun limpiarNombre(crudo: String): String` (en `asistente/NombreUsuario.kt`): recorta espacios, une las líneas con un espacio, quita caracteres de control y corta a 30 caracteres.
- Produces: `Asistente(..., nombreUsuario: suspend () -> String = { "" }, ciudad: suspend () -> String = { "" })`
- Produces: `Ajustes.nombre: Flow<String>`, `Ajustes.guardar(..., nombre: String? = null)`

- [ ] **Step 1: Write the failing tests**

```kotlin
// NombreUsuarioTest
@Test fun recortaYUneLineas() = assertEquals("Ana María", limpiarNombre("  Ana\nMaría  "))
@Test fun cortaA30() = assertEquals(30, limpiarNombre("x".repeat(80)).length)
@Test fun vacioQuedaVacio() = assertEquals("", limpiarNombre("   \n "))

// AsistenteTest (el motor falso ya registra el prompt que recibe)
@Test fun promptUsaElNombre()      // nombreUsuario = { "Ana" } → el prompt contiene "Eres Fénix, el asistente de voz de Ana"
@Test fun promptSinNombreEsNeutro() // nombreUsuario = { "" }  → contiene "Eres Fénix, un asistente de voz" y no contiene "de ,"
@Test fun promptNuncaDiceJuan()     // con cualquier nombre, el prompt no contiene "Juan"
@Test fun promptSinCiudadNoLaMenciona() // ciudad = { "" } → no contiene "ciudad por defecto"
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*NombreUsuarioTest*' --tests '*AsistenteTest*'`
Expected: FAIL. `limpiarNombre` no existe y el prompt dice «Juan».

- [ ] **Step 3: Implement**

En el prompt, «Juan» → el nombre limpio (o «la persona» si está vacío). En los ejemplos, `Juan:`/`Jarvis:` → `Usuario:`/`Fénix:`. La línea de ciudad solo aparece si no está vacía: «Vive en <ciudad>.». El nombre y la ciudad se leen en cada turno (son `suspend`), igual que `memoria`.

- [ ] **Step 4: Run tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: todo en verde. `AsistenteIntegracionTest` (modelo real, se salta sin `FENIX_MODELO`) sigue compilando.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: Fénix usa el nombre del usuario en vez de uno fijo"
```

### Task 3: «Fénix, despierta»

**Files:**
- Modify: `activacion/DetectorFrase.kt` (`GRAMATICA`, `FRASE`), `activacion/DetectorVosk.kt`, `activacion/ServicioEscucha.kt`, `activacion/Avisos.kt`, `ajustes/Ajustes.kt`, `ui/AjustesViewModel.kt`, `ui/PantallaAjustes.kt`, `MainActivity.kt`
- Modify: `pruebas-pc/vosk/probar_gramatica.py`
- Test: `activacion/AceptadorFraseTest.kt`

**Interfaces:**
- Produces: `val FRASE = listOf("fénix", "despierta")`; `val GRAMATICA` = JSON de `["fénix despierta", "fénix", "despierta", "despierto", "felipe", "fenicio", "oye", "hoy", "[unk]"]`
- Produces: renombres `oyeFenix` → `despertarVoz` (`Ajustes.despertarVoz`, clave `despertar_voz`), `EstadoOyeJarvis` → `EstadoDespertar`, `SeccionOyeJarvis` → `SeccionDespertar`

- [ ] **Step 1: Write the failing tests**

Reemplazar los casos de «oye jarvis» en `AceptadorFraseTest` por estos (umbral MEDIA 0.9):

```kotlin
@Test fun aceptaFenixDespierta()      // [("fénix",0.96),("despierta",1.0)] → true
@Test fun aceptaConRuidoAntes()       // [("[unk]",1.0),("fénix",0.95),("despierta",1.0)] → true
@Test fun rechazaOyeFenix()           // [("oye",1.0),("fénix",1.0)] → false
@Test fun rechazaDespiertaSola()      // [("despierta",1.0)] → false
@Test fun rechazaFenixDespierto()     // [("fénix",1.0),("despierto",1.0)] → false
@Test fun rechazaPalabraInsegura()    // [("fénix",0.55),("despierta",0.95)] → false
@Test fun gramaticaNoTieneFelix()     // GRAMATICA no contiene "félix"
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*AceptadorFraseTest*'`
Expected: FAIL. La frase sigue siendo «oye jarvis».

- [ ] **Step 3: Implement**

Nueva `GRAMATICA` y `FRASE`; el aceptador no cambia. Textos: notificación fija «Fénix escucha “Fénix, despierta”», aviso tras reiniciar «Toca para que Fénix vuelva a escuchar “Fénix, despierta”», sección de Ajustes «Fénix, despierta» e interruptor «Despertar con la voz». En `probar_gramatica.py`, las frases de la prueba del diseño: aceptar «fénix despierta» y «fénix, despierta, qué hora es»; rechazar «oye fénix», «despierta que es tarde», «el fénix renace» y «félix ya despertó».

- [ ] **Step 4: Run tests, build and the PC voice check**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug` y `python -I pruebas-pc/vosk/probar_gramatica.py <modelo>` (venv del scratchpad).
Expected: verde. El script acepta las 2 frases y rechaza las 4.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: Fénix se despierta con «Fénix, despierta»"
```

### Task 4: Bolita de fuego y paletas

**Files:**
- Create: `bolita/PaletaBolita.kt`
- Modify: `bolita/OrbeCanvas.kt` (todos los `Color(...)` salen de la paleta), `bolita/OverlayBolita.kt`, `ajustes/Ajustes.kt` (clave `paleta`), `ui/PantallaAjustes.kt` (selector)
- Test: `bolita/PaletaBolitaTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class PaletaBolita(val nombre: String, val deApoyo: Boolean,
    val nucleo: Color, val halo: Color, val fondoHalo: Color, val anilloDesde: Color, val anilloHasta: Color,
    val marcas: Color, val chispa: Color, val fragmento: Color) { FUEGO, ZAFIRO, ESMERALDA, AMATISTA }
fun paletaVisible(elegida: PaletaBolita, apoyador: Boolean): PaletaBolita
@Composable fun Orbe(estado: EstadoBolita, paleta: PaletaBolita, modifier: Modifier = Modifier)
```

  `Ajustes.paleta: Flow<PaletaBolita>` (por defecto FUEGO; un nombre desconocido también da FUEGO).
- Valores fijos:
  - **FUEGO:** núcleo (255,240,200), halo (255,150,40), fondo del halo (190,60,10), anillos de (255,120,30) a (255,220,120), marcas (255,170,80), chispa (255,190,90), fragmento (255,230,160).
  - **ZAFIRO:** los colores actuales de `OrbeCanvas`.
  - **ESMERALDA y AMATISTA:** a criterio del constructor, con el mismo contraste que Zafiro.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun fuegoEsLibre() = assertFalse(PaletaBolita.FUEGO.deApoyo)
@Test fun lasDemasSonDeApoyo() = assertTrue(PaletaBolita.entries.filter { it != FUEGO }.all { it.deApoyo })
@Test fun apoyadorVeLaQueEligio() = assertEquals(ZAFIRO, paletaVisible(ZAFIRO, apoyador = true))
@Test fun sinApoyoVuelveAFuego() = assertEquals(FUEGO, paletaVisible(ZAFIRO, apoyador = false))
@Test fun fuegoSiempreVisible() = assertEquals(FUEGO, paletaVisible(FUEGO, apoyador = false))
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*PaletaBolitaTest*'`
Expected: FAIL (no existe `PaletaBolita`).

- [ ] **Step 3: Implement**

Pasar los colores de `OrbeCanvas` a la paleta. Los anillos interpolan entre `anilloDesde` y `anilloHasta` según su índice, en lugar del cálculo azul fijo. El overlay y la vista previa de Ajustes leen `paletaVisible(ajustes.paleta, apoyador)`. El apoyador sale de la Tarea 5; mientras tanto se usa un `MutableStateFlow(false)` en `FenixApp` que la Tarea 5 reemplaza. El selector muestra las 4 bolitas en miniatura; las de apoyo llevan un candado si no es apoyador, y tocarlas abre «Apoya el proyecto» (hasta la Tarea 5: no hace nada).

- [ ] **Step 4: Run tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug`
Expected: verde.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: bolita de fuego y colores de agradecimiento"
```

### Task 5: «Apoya el proyecto» (Google Play Billing)

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts` (`billing-ktx`, la versión estable más reciente de Google Maven; anotarla en el ledger)
- Create: `apoyo/Apoyo.kt` (lógica pura), `apoyo/TiendaPlay.kt` (Billing), `ui/PantallaApoyo.kt`
- Modify: `FenixApp.kt` (reemplaza el `apoyador` provisional), `ajustes/Ajustes.kt` (clave `apoyador_cache`), `MainActivity.kt`, `ui/PantallaAjustes.kt` (botón)
- Test: `apoyo/ApoyoTest.kt`

**Interfaces:**
- Produces:

```kotlin
val PRODUCTOS_APOYO = listOf("apoyo_cafe", "apoyo_almuerzo", "apoyo_grande")
enum class EstadoCompra { COMPRADA, PENDIENTE, OTRO }
data class CompraVista(val productos: List<String>, val estado: EstadoCompra, val reconocida: Boolean, val token: String)
data class ProductoApoyo(val id: String, val titulo: String, val precio: String)
fun esApoyador(compras: List<CompraVista>): Boolean
fun porReconocer(compras: List<CompraVista>): List<CompraVista>
interface TiendaApoyo {
    val disponible: StateFlow<Boolean>; val apoyador: StateFlow<Boolean>; val productos: StateFlow<List<ProductoApoyo>>
    suspend fun conectar(); fun comprar(activity: Activity, id: String)
}
class TiendaPlay(context: Context, cache: Ajustes) : TiendaApoyo
```

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun compradaDeApoyoDesbloquea()  // [CompraVista(["apoyo_cafe"], COMPRADA, true, "t")] → esApoyador true
@Test fun pendienteNoDesbloquea()      // estado PENDIENTE → false
@Test fun productoAjenoNoDesbloquea()  // ["otra_cosa"], COMPRADA → false
@Test fun sinComprasNoEsApoyador()     // [] → false (también cubre un reembolso: la compra ya no aparece en la consulta)
@Test fun reconoceSoloCompradasSinReconocer()
    // [COMPRADA no reconocida "a", COMPRADA reconocida "b", PENDIENTE no reconocida "c"] → porReconocer da solo "a"
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*ApoyoTest*'`
Expected: FAIL (no existe el paquete `apoyo`).

- [ ] **Step 3: Implement**

`TiendaPlay`:
- Al abrir la app:
  1. Conectar con `BillingClient` (con `enablePendingPurchases(PendingPurchasesParams...)`).
  2. Consultar `queryPurchasesAsync(INAPP)` y los detalles de los 3 productos.
  3. Calcular `esApoyador` y reconocer con `acknowledgePurchase` las de `porReconocer`.
- Escuchar `PurchasesUpdatedListener` para las compras nuevas.
- Si la conexión falla o no hay Play, `disponible = false` y el `apoyador` sale de la caché de Ajustes (el último estado conocido).

`PantallaApoyo`: texto humilde («Fénix es gratis y lo seguirá siendo. Si te sirve y quieres apoyar a quien lo hace, puedes invitarme…»), un botón por producto con su precio de Play y un «¡Gracias!» con los colores desbloqueados si ya es apoyador. En Ajustes, el botón «Apoya el proyecto» solo aparece con `disponible == true`. Conectar el candado de la Tarea 4 con esta pantalla.

- [ ] **Step 4: Run tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug`
Expected: verde. **Sin probar:** la compra real. Solo funciona con la app en una pista de prueba de Play Console; se prueba en la prueba cerrada con una cuenta de prueba de licencias.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: botón «Apoya el proyecto» con Google Play"
```

### Task 6: Bienvenida

**Files:**
- Create: `bienvenida/Bienvenida.kt` (lógica), `bienvenida/PantallaBienvenida.kt`
- Modify: `ajustes/Ajustes.kt` (clave `bienvenida_completa`), `MainActivity.kt` (muestra la bienvenida si no está completa), `AndroidManifest.xml` (nada de `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
- Test: `bienvenida/BienvenidaTest.kt`

**Interfaces:**
- Consumes: `limpiarNombre` (Tarea 2), las acciones de descarga e importación del modelo y del detector y el permiso de overlay de `AjustesViewModel`, y `Orbe(…, PaletaBolita.FUEGO)` (Tarea 4) como vista previa.
- Produces:

```kotlin
enum class PasoBienvenida { NOMBRE, CEREBRO, VOZ, BOLITA, BATERIA, LISTO }
fun siguiente(paso: PasoBienvenida): PasoBienvenida      // orden lineal; LISTO → LISTO
fun puedeAvanzar(paso: PasoBienvenida, nombre: String): Boolean  // NOMBRE exige limpiarNombre(nombre) no vacío; el resto siempre
```

  `Ajustes.bienvenidaCompleta: Flow<Boolean>`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun ordenLineal() // NOMBRE→CEREBRO→VOZ→BOLITA→BATERIA→LISTO, y LISTO→LISTO
@Test fun nombreVacioNoAvanza() = assertFalse(puedeAvanzar(NOMBRE, "  \n "))
@Test fun nombreValidoAvanza() = assertTrue(puedeAvanzar(NOMBRE, "Ana"))
@Test fun pasosOpcionalesSiempreAvanzan() // CEREBRO, VOZ, BOLITA, BATERIA con nombre "" → true
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*BienvenidaTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Las 5 pantallas del diseño (sección 5). En VOZ se muestra el **aviso destacado** con el texto de las Global Constraints y, solo después de que la persona toca «Entiendo, activar», se piden los permisos y se descarga el detector. CEREBRO, VOZ y BOLITA tienen «Más tarde». BATERIA abre `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`. LISTO guarda el nombre (`limpiarNombre`) y `bienvenidaCompleta = true`, y lleva al chat. Si se cierra la app a mitad de camino, vuelve a empezar desde NOMBRE. Lo que ya se configuró sigue configurado, porque usa los mismos ajustes.

- [ ] **Step 4: Run tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug`
Expected: verde.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: bienvenida para quien instala Fénix por primera vez"
```

### Task 7: Acerca de, licencias y catálogo sin el 3B

**Files:**
- Modify: `llm/Modelos.kt` (quitar `QWEN_3B`), `ui/PantallaAjustes.kt` (entrada «Acerca de Fénix»)
- Create: `ui/PantallaAcercaDe.kt`, `app/src/main/assets/licencias.txt` (textos de MIT de llama.cpp y Apache 2.0 de Vosk, del modelo de Vosk y de Qwen2.5-1.5B)
- Test: `llm/ModelosTest.kt`, `ajustes/` (ver abajo)

**Interfaces:**
- Produces: `const val URL_PRIVACIDAD = "https://juanjodz1.github.io/fenix-web/privacidad.html"` (en `ui/PantallaAcercaDe.kt`)

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun catalogoSoloTiene1_5B() = assertEquals(listOf("qwen2.5-1.5b"), CatalogoModelos.todos.map { it.id })
@Test fun idDesconocidoNoSeEncuentra() = assertNull(CatalogoModelos.porId("qwen2.5-3b"))
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew testDebugUnitTest --tests '*ModelosTest*'`
Expected: FAIL (el catálogo tiene 2).

- [ ] **Step 3: Implement**

Quitar el 3B. Donde se use `porId(id)`, un id desconocido cae en `predeterminado` (revisar `MotorLlm` y `AjustesViewModel`). «Acerca de» muestra la versión (`BuildConfig.VERSION_NAME` o `packageManager`), «Política de privacidad» (abre `URL_PRIVACIDAD`), «Licencias» (muestra `licencias.txt`) y «Página de Fénix» (`https://juanjodz1.github.io/fenix-web/`).

- [ ] **Step 4: Run tests and build**

Run: `./gradlew testDebugUnitTest assembleDebug lintDebug`
Expected: verde.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: Acerca de, licencias y solo el modelo de licencia libre"
```

### Task 8: Compilación de publicación y firma en el PC de Juan

**Files:**
- Modify: `app/build.gradle.kts` (`buildTypes.release`: `isMinifyEnabled = false`, sin `signingConfig`)
- Create: `publicar/crear-clave.fish`, `publicar/firmar.fish`, `publicar/LEEME.md`

**Interfaces:**
- Produces: `app/build/outputs/bundle/release/app-release.aab` sin firmar, y los scripts:
  - `crear-clave.fish`: `keytool -genkeypair -v -keystore ~/fenix-subida.jks -alias fenix -keyalg RSA -keysize 4096 -validity 10000`, que pide las contraseñas por teclado y nunca las recibe por argumento.
  - `firmar.fish <aab>`: `jarsigner -keystore ~/fenix-subida.jks <aab> fenix`, y después `jarsigner -verify`.

- [ ] **Step 1: Build the bundle**

Run: `./gradlew bundleRelease`
Expected: BUILD SUCCESSFUL. Existe `app-release.aab` y pesa menos de 150 MB.

- [ ] **Step 2: Verify signing works with a throwaway key (scratchpad, never committed)**

Run: crear una clave desechable en el scratchpad con `keytool`, copiar el AAB, firmar la copia con los mismos comandos de `firmar.fish` y ejecutar `jarsigner -verify`.
Expected: `jar verified.` Después, borrar la clave desechable.

- [ ] **Step 3: Write `publicar/LEEME.md`**

Pasos en fish para Juan:
1. Instalar JDK (`sudo pacman -S jdk-openjdk`).
2. `crear-clave.fish` una sola vez. **Guarda el archivo `.jks` y sus contraseñas en dos sitios seguros. Si se pierden, Play App Signing permite pedir una clave de subida nueva, pero es un trámite lento.**
3. Descargar el AAB que entrego y ejecutar `firmar.fish`.
4. Subir el AAB a Play Console.

- [ ] **Step 4: Commit**

```bash
git add -A && git commit -m "build: AAB de publicación y scripts para firmar en el PC"
```

### Task 9: Página pública, ficha de la tienda y guía de publicación

**Files (repo `juanjodz1/fenix-web`, en `/home/user/fenix-web`):**
- Create: `index.html` (qué es Fénix, capturas, botón a Google Play; enlace al APK, que se activa cuando Juan suba el primero), `privacidad.html`, `.nojekyll`

**Files (repo de la app):**
- Create: `tienda/ficha.md` (título «Fénix: asistente de voz sin internet» u otro de ≤30 caracteres; descripción corta ≤80; descripción larga ≤4000; sin Marvel), `tienda/icono-512.png`, `tienda/grafico-1024x500.png` (renderizados con Playwright desde HTML), `tienda/guion-video-microfono.md`, `tienda/capturas.md` (lista de capturas que toma Juan), `tienda/seguridad-datos.md` (respuestas del formulario)
- Create: `publicar/GUIA-PLAY.md`

- [ ] **Step 1: Write and check the store texts**

Run: un script de Python que cuente los caracteres de cada campo de `tienda/ficha.md` y busque `jarvis|iron man|friday|marvel` sin distinguir mayúsculas.
Expected: los límites se cumplen y hay 0 coincidencias.

- [ ] **Step 2: Render images**

Run: Playwright con `deviceScaleFactor: 1`, de modo que el viewport sea exactamente el tamaño pedido; comprobar las medidas con `python -c "from PIL import Image…"` o `file`.
Expected: `icono-512.png` 512×512 y `grafico-1024x500.png` 1024×500, PNG de 32 bits o menos.

- [ ] **Step 3: Privacy policy**

`privacidad.html`, en español, con:
- qué se guarda (notas, memoria y ajustes, solo en el teléfono),
- qué se descarga y de dónde (huggingface.co, alphacephei.com),
- el micrófono (para qué sirve, que no sale del teléfono y el aviso),
- el permiso de overlay,
- las compras (las procesa Google; Fénix no ve datos de pago),
- que no hay analítica ni anuncios,
- cómo borrar los datos (desinstalar o borrar datos de la app),
- el contacto (página de GitHub del proyecto)
- y la fecha.

- [ ] **Step 4: Publish the site**

Commit y push a `main` de `fenix-web`. Pages se activa desde Settings → Pages → «Deploy from a branch: main / root». Si no se puede activar desde aquí, queda como paso para Juan en `GUIA-PLAY.md`.
Expected: el push funciona. La URL de `URL_PRIVACIDAD` responde 200 cuando Pages esté activo (se comprueba con `curl -I` si la red lo permite).

- [ ] **Step 5: Write `publicar/GUIA-PLAY.md`**

Los pasos de la sección 7 del diseño, numerados y en orden, con lo que Juan escribe en cada formulario:
- contenido de la app,
- público objetivo (no infantil),
- seguridad de los datos (de `tienda/seguridad-datos.md`),
- declaración de servicio en primer plano de micrófono con el video,
- productos de Billing con sus ids y precios sugeridos,
- prueba cerrada con 12 probadores,
- solicitud de producción a los 14 días.

- [ ] **Step 6: Commit (both repos)**

```bash
git add -A && git commit -m "docs: ficha de la tienda y guía para publicar"
git -C /home/user/fenix-web add -A && git -C /home/user/fenix-web commit -m "feat: página de Fénix y política de privacidad"
```

### Task 10: Paso a paso en el teléfono de Juan

**Files:**
- Modify: `README.md` (reemplaza los pasos de Jarvis por «Probar Fénix»)

- [ ] **Step 1: Write the phone checklist in the README**

1. Instalación limpia y bienvenida completa.
2. «Fénix, despierta» con voz real, incluidas las frases de rechazo.
3. Bolita naranja y candados en los colores.
4. «Apoya» no aparece (APK fuera de Play).
5. Acerca de y Licencias.
6. Chat sin modelo, con todos los permisos negados.

- [ ] **Step 2: Build the delivery**

Run: `./gradlew testDebugUnitTest assembleDebug bundleRelease lintDebug`
Expected: verde. Se entregan `entregas/fenix-1.0.0-prueba.apk` (debug, para el teléfono) y `entregas/fenix-1.0.0.aab` (sin firmar, para Play).

- [ ] **Step 3: Commit and push**

```bash
git add -A && git commit -m "docs: pruebas de Fénix en el teléfono" && git push origin claude/jarvis-movil claude/jarvis-movil:main
```
