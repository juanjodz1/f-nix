# Fénix para PC — Etapa 1 (Base) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fénix corre en el PC de Juan como bolita flotante con globo de chat escrito, pensando con un modelo local en su
GTX 1070, y sabe subir/bajar el volumen, abrir apps, controlar lo que suena, más calculadora, memoria, notas, clima,
noticias y recordatorios.

**Architecture:** El código sin Android del celular pasa a un módulo Kotlin/JVM `:nucleo` (mismos paquetes
`com.fenixasistente.app.*`, así `:app` no cambia sus imports). Un módulo nuevo `:pc` (Compose Desktop, paquete
`com.fenixasistente.pc`) arma un `Asistente` + `Conversador` del núcleo con herramientas propias del escritorio que
llaman comandos del sistema (`wpctl`, `gtk-launch`, `gdbus`) a través de una interfaz `Comandos` que los tests falsean.
El modelo corre en un proceso `llama-server` (llama.cpp con Vulkan) al que `MotorServidor` le habla por HTTP local.

**Tech Stack:** Kotlin 2.4.21, Compose Multiplatform 1.13.0 (desktop), kotlinx-coroutines 1.11.0,
kotlinx-serialization-json 1.13.0, OkHttp 5.5.1 (+ mockwebserver en tests), JNA 5.19.1, JUnit 4.13.2, llama.cpp
(submódulo `app/src/main/cpp/llama.cpp`, compilado con `GGML_VULKAN`).

**Spec:** `docs/superpowers/specs/2026-12-09-fenix-pc-design.md`

## Global Constraints

- PC de Juan: CachyOS, GNOME sobre Wayland, fish, JDK 21, GTX 1070 (8 GB VRAM), 16 GB RAM. Ningún script analiza la
  salida de `ls` (es un alias con colores): usar globs de fish o `find`.
- Ventanas: `-Dskiko.renderApi=SOFTWARE_FAST` siempre (OpenGL tumba la JVM en su NVIDIA). Bolita y globo son dos
  ventanas sin bordes, transparentes, `alwaysOnTop`, `resizable = false`; nunca se cambia el tamaño de una ventana ya
  mostrada. "Todos los escritorios" = mensajes X11 `_NET_WM_STATE` add `_NET_WM_STATE_STICKY` y
  `_NET_WM_DESKTOP = 0xFFFFFFFF` (código probado en `pruebas-pc/bolita-flotante/src/main/kotlin/Bolita.kt`).
- Nada pensado sale del PC: `llama-server` escucha solo en `127.0.0.1`.
- La app Android no cambia de comportamiento: `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
  :app:bundleRelease` sigue en verde y el total de tests (`:nucleo` + `:app`) es ≥ 303 con 0 fallos.
- Textos para el usuario en español, tuteo, frases cortas que se puedan decir en voz alta.
- Secretos: ninguno en esta etapa. Nada se borra de verdad (no aplica aún).
- Commits terminan con las dos líneas de atribución de la sesión; se suben a `claude/jarvis-movil` y a `main`.
- Modelo PC: `Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf` (4683072032 bytes, sha256
  `9258bf05b12686d097ff3b6b18d968ab393649780aa2b3cd67fec43d50554392`) de
  `https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf`.
  Licencia Apache 2.0. (El `mmproj` de visión llega en la etapa 3.)
- Datos del PC en `~/.local/share/fenix/` (modelo, llama-server, `datos.json`); ajustes en `~/.config/fenix/ajustes.json`.

## Review Focus

1. `llama-server` no instalado o el modelo aún no descargado → el globo dice qué falta y cómo resolverlo; la app no se
   cae. (Test en Task 3: `sinServidorDiceComoInstalar`.)
2. `llama-server` se muere a mitad de una respuesta → Fénix dice "se me cayó el modelo, lo reinicio" y la siguiente
   pregunta funciona. (Test en Task 3: `servidorCaidoSeReinicia`.)
3. "Pon el volumen en 150" o "sube el volumen" estando en 95 → nunca pasa de 100 %. (Test en Task 4:
   `volumenNuncaPasaDeCien`.)
4. Pedir "pausa" o "¿qué suena?" sin ningún reproductor abierto → "No hay nada sonando." en vez de un error de D-Bus.
   (Test en Task 6: `sinReproductoresDiceQueNoHayNada`.)
5. Fénix arrancado dos veces (autoarranque + a mano) → la segunda copia no abre otra bolita ni otro llama-server.
   (Test en Task 8: `segundaInstanciaNoArranca`.)

---

## File Structure

```
settings.gradle.kts                     include(":app", ":nucleo", ":pc")
build.gradle.kts                        + plugins kotlin-jvm, kotlin-serialization (si el núcleo usa @Serializable), compose-multiplatform (apply false)
gradle/libs.versions.toml               + kotlin-jvm, compose-multiplatform, jna-platform, room-common
nucleo/build.gradle.kts                 kotlin("jvm"), jvmToolchain(21)
nucleo/src/main/kotlin/com/fenixasistente/app/
  asistente/      Asistente, Decision, Externo, Gramatica, NombreUsuario         (movidos tal cual)
  conversacion/   Conversador                                                     (movido)
  herramientas/   Herramienta, Confirmacion, Calculadora, Memoria, Notas, Red    (movidos)
                  Coincidencia.kt  ← simplificar/mejorCoincidencia/atajoAbrirApp sacados de Telefono.kt
                  RecordatoriosNucleo.kt ← todo Recordatorios.kt menos HerramientaAlarma y ProgramadorAndroid
  datos/          Entidades.kt  ← Nota, Dato, Recordatorio y los 3 Dao (sacados de BaseDatos.kt)
  llm/            MotorLlm.kt (interfaz, EstadoMotor, MotorNoDisponible), Plantilla, Modelos, Descargador
  voz/            Oido.kt (ResultadoOido, Oido), VozBase.kt (Voz, VozConAviso), Frases
  activacion/     DetectorFrase;  reporte/ Reporte
nucleo/src/test/kotlin/...              los tests de lo movido (git mv desde app/src/test)
app/…                                   lo que queda: Android puro (BaseDatos con @Database, MotorLlama, OidoAndroid…)
pc/build.gradle.kts                     Compose Desktop, mainClass com.fenixasistente.pc.MainKt
pc/src/main/kotlin/com/fenixasistente/pc/
  Main.kt                 arranque, instancia única, arma todo
  ventanas/Bolita.kt      ventana bolita + Orbe;  ventanas/Globo.kt  ventana globo + chat
  ventanas/Escritorios.kt enTodosLosEscritorios(); ventanas/Posicion.kt posicionGlobo()
  sistema/Comandos.kt     interfaz Comandos + ComandosReales (ProcessBuilder)
  sistema/Rutas.kt        carpetas de datos/ajustes
  motor/MotorServidor.kt  MotorLlm sobre llama-server;  motor/Sse.kt  parseo de eventos
  herramientas/Volumen.kt, Apps.kt, Musica.kt, Notificaciones.kt, ProgramadorPc.kt
  datos/AlmacenJson.kt    implementa NotaDao, DatoDao, RecordatorioDao sobre datos.json
  ajustes/AjustesPc.kt    nombre, ciudad, arranque con la sesión
pc/src/test/kotlin/com/fenixasistente/pc/…   tests unitarios + AsistentePcIntegracionTest (opcional, con modelo)
pc/instalar-llama.fish    compila llama-server con Vulkan desde el submódulo
pc/fenix.fish             crea local.properties si falta y lanza ./gradlew :pc:run
pc/LEEME.md               instalación y lista de pruebas para Juan
```

---

### Task 1: Extraer `:nucleo` sin cambiar la app Android

**Files:**
- Create: `nucleo/build.gradle.kts`; Modify: `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`,
  `app/build.gradle.kts` (`implementation(project(":nucleo"))`).
- Move with `git mv` (main y sus tests) según el árbol de arriba. Split: `datos/BaseDatos.kt` (entidades + Dao →
  `nucleo/.../datos/Entidades.kt`; `@Database BaseDatos` se queda), `herramientas/Telefono.kt` (funciones puras →
  `Coincidencia.kt`), `herramientas/Recordatorios.kt`, `llm/MotorLlm.kt` (`MotorLlama` y `HILOS/CONTEXTO` se quedan en
  `app/.../llm/MotorLlama.kt`), `voz/Oido.kt`, `voz/Voz.kt` (interfaces y `VozConAviso` al núcleo; `OidoAndroid`,
  `VozAndroid` se quedan).
- `herramientas/Falsos.kt` (DAOs falsos) va a `nucleo/src/test`; si algún test de `:app` lo usa, se duplica en `:app`
  (son 3 clases de 5 líneas) — no testFixtures.

**Interfaces:**
- Produces: módulo `:nucleo` con los mismos nombres y paquetes de hoy (p. ej. `com.fenixasistente.app.asistente.Asistente`,
  `com.fenixasistente.app.llm.MotorLlm`, `com.fenixasistente.app.datos.RecordatorioDao`,
  `com.fenixasistente.app.herramientas.mejorCoincidencia(nombre: String, apps: List<Pair<String, String>>): String?`).
  Dependencias de `:nucleo`: coroutines-core, serialization-json, okhttp, `androidx.room:room-common` (solo
  anotaciones, JVM).

- [ ] **Step 1: Registrar línea base** — Run: `./gradlew :app:testDebugUnitTest` y anotar el total.
  Expected: 303 tests, 23 skipped, 0 failures.
- [ ] **Step 2: Crear `:nucleo` vacío y compilar** — `nucleo/build.gradle.kts` con `kotlin("jvm")`,
  `kotlin("plugin.serialization")` si el código usa `@Serializable` (verificar con grep), `jvmToolchain(21)`.
  Run: `./gradlew :nucleo:build`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Mover archivos y partir los mixtos** (git mv para conservar historia). Ningún cambio de lógica; solo
  `internal` → `public` donde `:app` lo necesite desde el otro módulo (anotar cada uno en el commit).
- [ ] **Step 4: Verificar todo**
  Run: `./gradlew :nucleo:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:bundleRelease`
  Expected: BUILD SUCCESSFUL; suma de tests de `:nucleo` + `:app` ≥ línea base, 0 failures, mismos skipped.
- [ ] **Step 5: Integración con el modelo del celular** (el test vive donde quede `MotorLlama`, en `:app`):
  Run: `FENIX_LIB_HOST=$SP/pc FENIX_MODELO=$SP/modelos/qwen1.5b.gguf ./gradlew :app:testDebugUnitTest --tests '*Integracion*'`
  Expected: 19/19 como antes.
- [ ] **Step 6: Commit** — `git commit -m "Separar el núcleo sin Android en :nucleo"`

### Task 2: `:pc` con bolita y globo de chat (motor falso)

**Files:**
- Create: `pc/build.gradle.kts`, `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`, `ventanas/Bolita.kt`,
  `ventanas/Globo.kt`, `ventanas/Escritorios.kt`, `ventanas/Posicion.kt`, `pc/fenix.fish`.
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/ventanas/PosicionTest.kt`
- Delete: `pruebas-pc/` entero (la prueba desechable) y su mención en `entregas/` si la hay.

**Interfaces:**
- Consumes: `Conversador`, `EstadoChat`, `Mensaje`, `Asistente` de `:nucleo`.
- Produces: `fun posicionGlobo(bolita: Rectangle, globo: Dimension, pantalla: Rectangle, separacion: Int = 8): Point`;
  `fun enTodosLosEscritorios(ventana: java.awt.Window): String`; `@Composable fun Globo(estado: EstadoChat,
  enviar: (String) -> Unit, confirmar: () -> Unit, cancelar: () -> Unit, cerrar: () -> Unit)`;
  `object OidoNinguno : Oido` (devuelve `ResultadoOido.Error("la voz llega en la etapa 2")`),
  `object VozMuda : Voz` (no hace nada) — en `Main.kt` hasta la etapa 2.

- [ ] **Step 1: Tests de posición**

```kotlin
@Test fun globoEncimaDeLaBolitaAlineadoALaDerecha() {
    val p = posicionGlobo(Rectangle(1160, 680, 96, 96), Dimension(360, 480), Rectangle(0, 0, 1280, 800))
    assertEquals(Point(1160 + 96 - 360, 680 - 480 - 8), p)
}
@Test fun bolitaArribaPoneElGloboDebajo() {   // no cabe encima
    val p = posicionGlobo(Rectangle(600, 20, 96, 96), Dimension(360, 480), Rectangle(0, 0, 1280, 800))
    assertEquals(Point(600 + 96 - 360, 20 + 96 + 8), p)
}
@Test fun bolitaPegadaALaIzquierdaNoSacaElGloboDeLaPantalla() {
    val p = posicionGlobo(Rectangle(10, 680, 96, 96), Dimension(360, 480), Rectangle(0, 0, 1280, 800))
    assertEquals(0, p.x)
}
```

- [ ] **Step 2: Run** `./gradlew :pc:test` — Expected: FAIL (`posicionGlobo` no existe).
- [ ] **Step 3: Implementar** `posicionGlobo` y las ventanas portando la prueba desechable (arrastre con
  `MouseInfo`, tap aparte, globo en ventana propia con `visible`, sticky tras mostrarse). Globo de 360×480: historial
  con burbujas (usuario a la derecha, Fénix a la izquierda), estado ("pensando…", "cargando el modelo…") y caja de texto
  con Enter para enviar; tarjeta de confirmación con «Sí» / «No» cuando `EstadoChat` tenga una pendiente. Colores y
  bolita como `bolita/PaletaBolita.kt` y `bolita/OrbeCanvas.kt` del celular (se portan, no se comparten). La bolita
  cambia de aspecto según `EstadoBolita` del núcleo si está disponible ahí; si no, solo "quieta" y "pensando". Motor:
  un `MotorLlm` falso que responde "Aún no tengo modelo." para poder probar la UI.
  `pc/build.gradle.kts`: `jvmArgs += "-Dskiko.renderApi=SOFTWARE_FAST"`, dependencia `jna-platform`.
  `pc/fenix.fish`: si falta `local.properties` en la raíz, lo crea con `sdk.dir=$HOME/Android/Sdk`; luego
  `./gradlew :pc:run`.
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS. Smoke en Xvfb + openbox: abrir globo, escribir "hola",
  ver "Aún no tengo modelo."; captura revisada.
- [ ] **Step 5: Commit** — "PC: bolita y globo de chat"

### Task 3: `MotorServidor` (llama-server) + descarga del modelo

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/motor/MotorServidor.kt`, `motor/Sse.kt`, `sistema/Rutas.kt`,
  `pc/instalar-llama.fish`; Modify: `nucleo/.../llm/Modelos.kt` (+ `CatalogoModelos.QWEN_VL_7B`).
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/motor/MotorServidorTest.kt`, `SseTest.kt`.

**Interfaces:**
- Consumes: `MotorLlm`, `EstadoMotor`, `MotorNoDisponible`, `Descargador`, `ModeloInfo`.
- Produces: `class MotorServidor(binario: () -> File?, modelo: () -> File?, info: () -> ModeloInfo,
  lanzador: LanzadorServidor, cliente: OkHttpClient, alcance: CoroutineScope) : MotorLlm`;
  `fun interface LanzadorServidor { fun lanzar(binario: File, modelo: File, puerto: Int): ProcesoServidor }`;
  `interface ProcesoServidor { val vivo: Boolean; val puerto: Int; fun detener() }`;
  `fun parsearSse(linea: String): FragmentoSse?` con `data class FragmentoSse(val texto: String, val fin: Boolean)`.

Lanzamiento real: `llama-server -m <modelo> --host 127.0.0.1 --port <libre> -c 4096 -ngl 99`; listo cuando
`GET /health` da 200 (sondeo cada 500 ms, máximo 120 s). `generar` → `POST /completion` con
`{"prompt", "n_predict": maxTokens, "stream": true, "grammar": gramatica?, "cache_prompt": true}`.
Mismo contrato que `MotorLlama`: lanza `MotorNoDisponible` con frase decible.

- [ ] **Step 1: Tests**

```kotlin
@Test fun sseDevuelveTextoYFin() {
    assertEquals(FragmentoSse("Hola", false), parsearSse("""data: {"content":"Hola","stop":false}"""))
    assertEquals(FragmentoSse("", true), parsearSse("""data: {"content":"","stop":true}"""))
    assertNull(parsearSse(""))
}
@Test fun generaEnTrozosYMandaLaGramatica()        // MockWebServer: /health 200, /completion SSE "Ho","la",stop
    // assert: toList() == ["Ho","la"]; cuerpo enviado contiene "grammar" y "n_predict":50
@Test fun sinServidorDiceComoInstalar()            // binario() = null
    // assert: MotorNoDisponible con mensaje que contiene "instalar-llama.fish"; estado es Fallo
@Test fun sinModeloDiceQueFaltaDescargar()          // modelo() = null → estado SinModelo, mensaje contiene "descargar"
@Test fun servidorCaidoSeReinicia()                 // proceso falso vivo=false tras 1ª llamada
    // assert: 1ª generar lanza MotorNoDisponible("se me cayó el modelo, lo reinicio…"); 2ª funciona; lanzar() llamado 2 veces
```

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*motor*'` — Expected: FAIL (clases no existen).
- [ ] **Step 3: Implementar** `MotorServidor`, `parsearSse`, `Rutas` (`~/.local/share/fenix/{modelos,llama}`), el
  modelo en el catálogo con los valores de Global Constraints, y en el globo la descarga con progreso (igual que el
  celular: botón "Descargar modelo (4,7 GB)" cuando el estado es `SinModelo`).
  `instalar-llama.fish`: `sudo pacman -S --needed cmake vulkan-headers vulkan-icd-loader shaderc` (pide confirmación),
  `git submodule update --init app/src/main/cpp/llama.cpp`, `cmake -B ~/.cache/fenix/llama -S app/src/main/cpp/llama.cpp
  -DGGML_VULKAN=ON -DLLAMA_BUILD_SERVER=ON -DLLAMA_CURL=OFF`, `cmake --build … --target llama-server -j6`, copia a
  `~/.local/share/fenix/llama/llama-server`. Vulkan y no CUDA: CUDA 13 ya no compila para Pascal (GTX 1070).
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS. Luego, en el contenedor, compilar llama-server en CPU
  (`-DGGML_VULKAN=OFF`) y probar con `$SP/modelos/qwen1.5b.gguf` que el globo responde.
- [ ] **Step 5: Commit** — "PC: motor con llama-server y descarga del modelo"

### Task 4: `Comandos` + herramienta de volumen

**Files:**
- Create: `pc/.../sistema/Comandos.kt`, `pc/.../herramientas/Volumen.kt`; Test: `VolumenTest.kt`, `ComandosFalsos.kt`.

**Interfaces:**
- Produces: `interface Comandos { suspend fun correr(vararg args: String): Salida }`,
  `data class Salida(val codigo: Int, val texto: String)`, `class ComandosReales(timeoutSeg: Long = 10) : Comandos`,
  `class ComandosFalsos(respuestas: Map<String, Salida>) : Comandos` (en test; registra `llamadas: List<List<String>>`,
  clave = args unidos por espacio; lo no registrado devuelve `Salida(127, "")`).
- `class HerramientaVolumen(comandos: Comandos) : Herramienta` — nombre `"volumen"`, parámetros `accion`
  (`subir|bajar|silenciar|activar|fijar|consultar`) y `nivel` (opcional, 0–100).
  `fun parsearVolumen(salida: String): Pair<Int, Boolean>?` (`"Volume: 0.45 [MUTED]"` → `45 to true`).
  `fun atajoVolumen(t: String): JsonObject?`.

Comandos: `wpctl get-volume @DEFAULT_AUDIO_SINK@`; `wpctl set-volume -l 1.0 @DEFAULT_AUDIO_SINK@ 10%+` / `10%-` /
`0.NN`; `wpctl set-mute @DEFAULT_AUDIO_SINK@ 1|0`. Paso de subir/bajar: 10 puntos. Respuesta: "Volumen al 60 %."

- [ ] **Step 1: Tests**

```kotlin
@Test fun parsea() { assertEquals(45 to true, parsearVolumen("Volume: 0.45 [MUTED]")); assertEquals(100 to false, parsearVolumen("Volume: 1.00")) }
@Test fun atajos() {
    assertEquals("subir", atajoVolumen("sube el volumen")!!.texto("accion"))
    assertEquals("bajar", atajoVolumen("bájale al volumen")!!.texto("accion"))
    assertEquals("silenciar", atajoVolumen("silencia")!!.texto("accion"))
    assertEquals("fijar" to "30", atajoVolumen("pon el volumen en 30")!!.let { it.texto("accion") to it.texto("nivel") })
    assertNull(atajoVolumen("¿qué es el volumen de un cubo?"))
}
@Test fun volumenNuncaPasaDeCien()   // "fijar" 150 → comando con 1.00; "subir" siempre lleva "-l 1.0"
@Test fun subirDiceElNivelNuevo()    // falso: get-volume → "Volume: 0.60" tras el set → Ok("Volumen al 60 %.")
@Test fun sinWpctlDiceQueFalta()     // código 127 → Error que menciona PipeWire
```

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*Volumen*'` — Expected: FAIL.
- [ ] **Step 3: Implementar** y registrar la herramienta en `Main.kt`.
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS.
- [ ] **Step 5: Commit** — "PC: volumen"

### Task 5: Abrir apps

**Files:** Create: `pc/.../herramientas/Apps.kt`; Test: `AppsTest.kt` (con `.desktop` de ejemplo en un `TemporaryFolder`).

**Interfaces:**
- Consumes: `mejorCoincidencia`, `atajoAbrirApp` (de `Coincidencia.kt` del núcleo).
- Produces: `data class AppEscritorio(val id: String, val nombre: String)`;
  `fun leerApps(carpetas: List<File>, idioma: String = "es"): List<AppEscritorio>`;
  `fun carpetasDeApps(env: Map<String, String> = System.getenv()): List<File>` (`$XDG_DATA_HOME/applications` o
  `~/.local/share/applications`, cada `$XDG_DATA_DIRS/applications`, por defecto `/usr/local/share:/usr/share`,
  más `/var/lib/flatpak/exports/share/applications` y `~/.local/share/flatpak/exports/share/applications`);
  `class HerramientaAbrirApp(apps: () -> List<AppEscritorio>, comandos: Comandos) : Herramienta` — nombre `"abrir_app"`,
  parámetro `nombre`, igual que el celular. Ejecuta `gtk-launch <id>` (id = nombre del archivo sin `.desktop`).

- [ ] **Step 1: Tests**

```kotlin
@Test fun leeNombreEnEspanolYSaltaOcultas()  // Name=Calculator, Name[es]=Calculadora → "Calculadora"; NoDisplay=true y Hidden=true no salen; solo [Desktop Entry] cuenta (ignora [Desktop Action …])
@Test fun laPrimeraCarpetaGana()             // mismo id en ~/.local y /usr/share → queda el de ~/.local
@Test fun abreLaQueMasSeParece()             // "abre spotify" → gtk-launch spotify; Ok("Abriendo Spotify.")
@Test fun appQueNoExiste()                   // Error("No encontré la aplicación tetris.")
```

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*Apps*'` — Expected: FAIL.
- [ ] **Step 3: Implementar**; la lista se lee una vez y se relee si una búsqueda falla (por si instaló algo nuevo).
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS.
- [ ] **Step 5: Commit** — "PC: abrir apps"

### Task 6: Controlar lo que suena (MPRIS)

**Files:** Create: `pc/.../herramientas/Musica.kt`; Test: `MusicaTest.kt`.

**Interfaces:**
- Consumes: `Comandos`.
- Produces: `class HerramientaMusica(comandos: Comandos) : Herramienta` — nombre `"musica"`, parámetro `accion`
  (`pausar|reanudar|siguiente|anterior|que_suena`); `fun atajoMusica(t: String): JsonObject?`;
  `fun reproductores(listNames: String): List<String>` (de la salida de gdbus, los que empiezan por
  `org.mpris.MediaPlayer2.`); `fun parsearMetadatos(salida: String): Pair<String?, String?>` (título, artista);
  `fun elegirReproductor(estados: Map<String, String>): String?` (prefiere `Playing`, luego Spotify, luego el primero).

Comandos (todo con `gdbus call --session`): `--dest org.freedesktop.DBus --object-path /org/freedesktop/DBus --method
org.freedesktop.DBus.ListNames`; estado/metadatos con `--dest <rep> --object-path /org/mpris/MediaPlayer2 --method
org.freedesktop.DBus.Properties.Get org.mpris.MediaPlayer2.Player PlaybackStatus|Metadata`; acciones con
`--method org.mpris.MediaPlayer2.Player.Pause|Play|Next|Previous`. Sin depender de `playerctl`.

- [ ] **Step 1: Tests**

```kotlin
@Test fun encuentraReproductores()  // "(['org.freedesktop.DBus', 'org.mpris.MediaPlayer2.spotify', ':1.5'],)" → ["org.mpris.MediaPlayer2.spotify"]
@Test fun parseaMetadatos()         // salida real de gdbus con 'xesam:title': <'Vivir Mi Vida'>, 'xesam:artist': <['Marc Anthony']> → ("Vivir Mi Vida","Marc Anthony")
@Test fun prefiereElQueSuena()      // {firefox: Playing, spotify: Paused} → firefox
@Test fun atajos()                  // "pausa la música"→pausar, "siguiente canción"→siguiente, "¿qué canción es esta?"→que_suena, "pon la anterior"→anterior
@Test fun sinReproductoresDiceQueNoHayNada()  // ListNames sin mpris → Ok("No hay nada sonando.")
@Test fun queSuenaDiceTituloYArtista()        // Ok("Suena Vivir Mi Vida, de Marc Anthony.")
```

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*Musica*'` — Expected: FAIL.
- [ ] **Step 3: Implementar.** (Para obtener una salida de gdbus real de ejemplo para el test: documentada en el formato
  GVariant `(<{'xesam:title': <'…'>, …}>,)`.)
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS.
- [ ] **Step 5: Commit** — "PC: controlar lo que suena"

### Task 7: Datos, herramientas del núcleo y recordatorios en el PC

**Files:** Create: `pc/.../datos/AlmacenJson.kt`, `herramientas/Notificaciones.kt`, `herramientas/ProgramadorPc.kt`;
Modify: `Main.kt`. Test: `AlmacenJsonTest.kt`, `ProgramadorPcTest.kt`.

**Interfaces:**
- Consumes: `NotaDao`, `DatoDao`, `RecordatorioDao`, `Programador`, `Recordatorio`, herramientas del núcleo
  (`HerramientaCalcular`, `HerramientaAnotar`, `HerramientaLeerNotas`, `HerramientaBorrarNota`,
  `HerramientaRecordarDato`, `HerramientaQueSabes`, `HerramientaRecordatorio`, `HerramientaVerRecordatorios`,
  `HerramientaClima`, `HerramientaNoticias`).
- Produces: `class AlmacenJson(archivo: File) { val notas: NotaDao; val datos: DatoDao; val recordatorios: RecordatorioDao }`
  (escritura atómica: archivo temporal + rename; un `Mutex`); `fun interface Notificador { fun avisar(titulo: String,
  texto: String) }` con `NotificadorGnome(comandos)` = `gdbus call --session --dest org.freedesktop.Notifications
  --object-path /org/freedesktop/Notifications --method org.freedesktop.Notifications.Notify Fénix 0 "" <titulo>
  <texto> [] {} -1`; `class ProgramadorPc(dao: RecordatorioDao, notificador: Notificador, alcance: CoroutineScope,
  ahora: () -> Long = System::currentTimeMillis) : Programador` con `suspend fun rearmarAlIniciar()`.

Al sonar: notificación "Fénix" + mensaje, mensaje en el globo, `marcarHecho`. Al iniciar: los pendientes vencidos
suenan ya con el texto "Se te pasó: <mensaje>"; los futuros se programan. `programar` devuelve `true` siempre.
La voz de los recordatorios llega con la etapa 2 (hoy `VozMuda`).

- [ ] **Step 1: Tests**

```kotlin
@Test fun guardaYReleeDesdeDisco()          // insertar nota y dato, nuevo AlmacenJson sobre el mismo archivo → todos() los trae, ids ≥ 1 y únicos
@Test fun archivoDanadoNoTumbaLaApp()       // archivo con "{basura" → empieza vacío y renombra el viejo a datos.json.danado
@Test fun suenaALaHora()                    // runTest: programar a +60 s, advanceTimeBy(60_000) → notificador recibió el mensaje; pendientes() vacío
@Test fun vencidoAlIniciarSeAvisaComoPasado()  // pendiente con cuando < ahora → aviso "Se te pasó: …"
```

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*Almacen*' --tests '*Programador*'` — Expected: FAIL.
- [ ] **Step 3: Implementar** y registrar en `Main.kt` todas las herramientas del núcleo listadas + volumen, apps,
  música. Ciudad y nombre vienen de `AjustesPc` (Task 8; hasta entonces vacíos).
- [ ] **Step 4: Run** `./gradlew :pc:test` — Expected: PASS.
- [ ] **Step 5: Commit** — "PC: memoria, notas, clima, noticias y recordatorios"

### Task 8: Ajustes, instancia única, arranque con la sesión, prueba con modelo y guía para Juan

**Files:** Create: `pc/.../ajustes/AjustesPc.kt`, `pc/.../Instancia.kt`, `pc/LEEME.md`,
`pc/src/test/.../AsistentePcIntegracionTest.kt`; Modify: `Main.kt`, `ventanas/Globo.kt` (pantalla de ajustes),
`README.md` (enlace a `pc/LEEME.md`).

**Interfaces:**
- Produces: `data class AjustesPc(val nombre: String = "", val ciudad: String = "", val arrancarConSesion: Boolean = false)`
  con `fun cargar(archivo: File): AjustesPc` / `fun guardar(archivo: File, a: AjustesPc)`;
  `fun archivoAutoarranque(home: File): File` (= `~/.config/autostart/fenix.desktop`) y
  `fun contenidoAutoarranque(repo: File): String` (`Exec=fish <repo>/pc/fenix.fish`, `X-GNOME-Autostart-enabled=true`);
  `fun tomarInstancia(candado: File): AutoCloseable?` (`FileChannel.tryLock`; null si otra copia la tiene).

- [ ] **Step 1: Tests**

```kotlin
@Test fun ajustesIdaYVuelta()          // guardar y cargar iguales; archivo inexistente → AjustesPc()
@Test fun autoarranqueApuntaAlRepo()   // contenido contiene "Exec=fish /home/x/f-nix/pc/fenix.fish" y "Name=Fénix"
@Test fun segundaInstanciaNoArranca()  // primera tomarInstancia != null; segunda (mismo archivo) == null; tras close() vuelve a poderse
```
  `AsistentePcIntegracionTest` (se salta sin `FENIX_SERVIDOR` y `FENIX_MODELO_PC`): con `MotorServidor` real y las
  herramientas del PC envueltas en `ComoFalsa` (como el test del celular), cada frase debe elegir:
  "sube el volumen" y "pon el volumen al 40" → volumen; "abre Firefox" → abrir_app; "pausa la música" y "¿qué canción
  suena?" → musica; "recuérdame en 20 minutos apagar la estufa" → recordatorio; "cuánto es 15 por 23" → calcular;
  "¿qué clima hace en Cali?" → clima; "hola, ¿cómo estás?" → ninguna herramienta, responde texto. Y mide el tiempo de
  "sube el volumen" por el modelo (sin atajo): debe imprimirse; objetivo < 3 s en la GTX 1070.

- [ ] **Step 2: Run** `./gradlew :pc:test` — Expected: FAIL en los 3 tests nuevos.
- [ ] **Step 3: Implementar.** En `Main.kt`, si `tomarInstancia` da null: imprimir "Fénix ya está abierto." y salir
  sin abrir ventanas ni llama-server. Ajustes en el globo (engranaje): nombre, ciudad, interruptor "Abrir Fénix al
  iniciar sesión" (crea/borra el `.desktop`), y un botón "Cerrar Fénix" (detiene llama-server).
  `pc/LEEME.md`: pasos en fish — `cd ~/f-nix; git pull`, `fish pc/instalar-llama.fish`, `fish pc/fenix.fish`,
  descargar el modelo desde el globo — y la lista de pruebas de la etapa con qué debería pasar en cada una.
- [ ] **Step 4: Run** `./gradlew :pc:test :nucleo:test :app:testDebugUnitTest` — Expected: PASS. Integración en el
  contenedor con llama-server CPU y el modelo 1.5B: anotar cuántas frases acierta (el 1.5B puede fallar alguna; la
  cifra que vale es la de Juan con el 7B).
- [ ] **Step 5: Commit y push** — "PC: ajustes, instancia única, autoarranque y guía"
