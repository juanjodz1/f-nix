# Fénix PC · Etapa 3 (Tu pantalla) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** "¿Qué dice esto?" → Fénix toma una foto de la pantalla por el portal de GNOME y el modelo responde mirándola.

**Architecture:** Una herramienta de PC (`ver_pantalla`) esconde las ventanas de Fénix, pide la captura al portal
`org.freedesktop.portal.Screenshot` por D-Bus (dbus-java), achica la imagen y se la pasa a llama-server, que ahora
arranca con el proyector de visión (`--mmproj`). La respuesta del modelo es el resultado de la herramienta (se muestra
y se dice tal cual, como cualquier `ResultadoHerramienta.Ok`).

**Tech Stack:** Kotlin/JVM 21, Compose Desktop, dbus-java 5.2.2 (core + transport-native-unixsocket), llama.cpp
`llama-server` (submódulo 05446fd, `/completion` con `multimodal_data`), ImageIO.

**Spec:** `docs/superpowers/specs/2026-12-09-fenix-pc-design.md` (Etapa 3 y "Modelo").

## Global Constraints

- Todo local: la captura no sale del PC; el único destino es llama-server en `127.0.0.1`.
- Captura por `org.freedesktop.portal.Screenshot` ("la primera vez GNOME pide permiso").
- Un solo modelo para conversar y ver: Qwen2.5-VL-7B Q4_K_M + su proyector `mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf`
  (853 119 712 bytes, sha256 `2ddb555391bae966e412deab9e07b58afa18bcc06930ba0f1c78a3695ab9e506`,
  `https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf`).
- Sin la pieza de visión el chat sigue funcionando igual que hoy.
- Textos al usuario en español, cortos, sin jerga.
- Tests: `./gradlew :pc:test` en verde (hoy 120, 0 fallos, 9 saltados).

## Review Focus

1. GNOME niega el permiso o Juan cierra el diálogo → mensaje claro, nada colgado (test `negadaDaMensaje`, Task 2).
2. El portal nunca responde (no hay xdg-desktop-portal-gnome) → a los 60 s, mensaje y sin bloquear (test `sinRespuestaVenceElPlazo`, Task 2).
3. Dos monitores: el portal devuelve una imagen muy ancha (3840×1080) → se achica conservando proporción (test `achicaPanoramica`, Task 1).
4. Falta el proyector o llama-server arrancó sin él y luego se bajó → mensaje / se reinicia con visión (tests `sinProyectorDaError`, `reiniciaSiLlegoElProyector`, Task 4).
5. La foto que GNOME guarda en ~/Imágenes queda ahí → se borra apenas se lee (test `borraElArchivoDeLaCaptura`, Task 2).

---

### Task 1: Imagen y respuesta del portal (partes puras)

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/pantalla/Imagen.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/pantalla/Portal.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/pantalla/ImagenTest.kt`, `PortalTest.kt`

**Interfaces — Produces:**
- `fun achicar(png: ByteArray, anchoMax: Int = 1280, altoMax: Int = 1280): ByteArray` — PNG; si ya cabe, lo devuelve igual.
- `sealed interface ResultadoCaptura { data class Ok(val png: ByteArray); object Negada; data class Fallo(val mensaje: String) }`
- `fun interpretarRespuesta(codigo: Int, uri: String?): Pair<ResultadoCaptura?, File?>` — 0+uri `file://` → archivo; 1 → Negada; otro → Fallo.
- `fun rutaSolicitud(nombreUnico: String, token: String): String` — `":1.42"`,`"fenix7"` → `/org/freedesktop/portal/desktop/request/1_42/fenix7`.
- `fun archivoDeUri(uri: String): File?` — decodifica `%20` etc.; null si no es `file://`.

- [ ] Tests: `achicaPanoramica` (3840×1080 → 1280×360), `noAgrandaLaPequena` (800×600 queda 800×600), `rutaSolicitudDelPortal`, `uriConEspaciosYTildes` (`file:///home/j/Im%C3%A1genes/Captura%20de%20pantalla.png`), `codigoUnoEsNegada`, `codigoDosEsFallo`. Ver fallar, implementar, ver pasar, commit.

### Task 2: Captura por el portal (dbus-java) + prueba en el PC de Juan

**Files:**
- Modify: `gradle/libs.versions.toml`, `pc/build.gradle.kts` (dbus-java core + transport-native-unixsocket 5.2.2; tarea `probarCaptura` JavaExec → `com.fenixasistente.pc.pantalla.ProbarCapturaKt`)
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/pantalla/CapturaPortal.kt`, `ProbarCaptura.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/pantalla/CapturaPortalTest.kt`

**Interfaces — Produces:**
- `fun interface Captura { suspend fun capturar(): ResultadoCaptura }`
- `class CapturaPortal(private val bus: BusPortal, private val plazoMs: Long = 60_000) : Captura`
- `interface BusPortal { val nombreUnico: String; fun alResponder(ruta: String, cb: (Int, String?) -> Unit): AutoCloseable; fun pedirCaptura(token: String) }` — la implementación real (`BusPortalReal`) usa dbus-java; las pruebas usan uno falso.
- Orden: suscribirse a `Response` en `rutaSolicitud(...)` ANTES de `Screenshot("", {handle_token, interactive=false})`.
- Tras `Ok`: leer el PNG y **borrar el archivo** (Ruling: GNOME lo deja en ~/Imágenes; es privado y no lo pidió Juan).

- [ ] Tests con bus falso: `okLeeYBorraElArchivo` (= `borraElArchivoDeLaCaptura`), `negadaDaMensaje`, `sinRespuestaVenceElPlazo` (plazo 100 ms → `Fallo`), `seSuscribeAntesDePedir`.
- [ ] `ProbarCaptura.kt`: captura real, guarda en `/tmp/fenix-captura.png`, imprime tamaño o el error. **Checkpoint con Juan**: `./gradlew :pc:probarCaptura` dos veces; ¿pide permiso, y cuántas veces?

### Task 3: Pieza de visión (descarga y arranque con `--mmproj`)

**Files:**
- Modify: `nucleo/.../llm/Modelos.kt` (`CatalogoModelos.QWEN_VL_7B_VISION`, fuera de `todos`), `pc/.../motor/GestorModelo.kt`, `pc/.../motor/MotorServidor.kt` (`LanzadorServidor.lanzar(binario, modelo, proyector: File?, puerto)`; `LanzadorReal` añade `--mmproj <ruta>` si no es null), `pc/.../ventanas/AvisoModelo.kt`, `Main.kt`
- Test: `MotorServidorTest.kt`, nuevo `GestorModeloTest.kt`

**Interfaces — Produces:**
- `GestorModelo(…, vision: ModeloInfo? = null)`; `fun proyector(): File?` (o `FENIX_PROYECTOR`); `descargar()` baja lo que falte, primero modelo y luego visión.
- `AvisoModelo(..., faltaVision: Boolean, megasVision: Long)` — si solo falta la visión: «Para ver tu pantalla me falta una pieza (853 MB).» + botón «Bajar».
- `MotorServidor(binario, modelo, proyector: () -> File?, info, lanzador, cliente, alcance)`.

- [ ] Tests: `lanzaConProyectorSiExiste`, `lanzaSinProyectorSiFalta` (lanzador falso registra el argumento), `gestorBajaSoloLaVisionSiYaHayModelo`. RED→GREEN, commit.

### Task 4: Preguntarle al modelo por una imagen

**Files:** Modify `pc/.../motor/MotorServidor.kt`; Test `MotorServidorTest.kt` (MockWebServer).

**Interfaces — Produces:**
- `suspend fun MotorServidor.verImagen(pregunta: String, png: ByteArray, maxTokens: Int = 400): String`
- `class SinVision : Exception()` — no hay proyector.
- Petición: `POST /completion` con `"prompt": {"prompt_string": P, "multimodal_data": [base64(png)]}`, `"n_predict"`, `"stream": false`; P = `Plantilla.chatml([SISTEMA "Eres Fénix. Mira la imagen de la pantalla de Juan y responde en español, claro y breve.", USUARIO "<__media__>\n" + pregunta])`.
- Si el servidor corre sin proyector y ahora `proyector()` existe → se detiene y vuelve a cargar con él.

- [ ] Tests: `verImagenMandaLaImagenYElMarcador` (cuerpo con `multimodal_data` y `<__media__>`), `sinProyectorDaError`, `reiniciaSiLlegoElProyector`. RED→GREEN, commit.

### Task 5: Herramienta `ver_pantalla`, ventanas escondidas, cableado

**Files:**
- Create: `pc/.../herramientas/Pantalla.kt`; Test `PantallaTest.kt`
- Modify: `pc/.../ventanas/Bolita.kt` (`visible: Boolean`), `Main.kt`, `pc/LEEME.md` (sección «Etapa 3 · Tu pantalla»)

**Interfaces — Produces:**
- `class HerramientaPantalla(captura: Captura, ver: suspend (String, ByteArray) -> String, esconder: suspend (suspend () -> ResultadoCaptura) -> ResultadoCaptura) : Herramienta` — nombre `ver_pantalla`, parámetro `pregunta`.
- `fun atajoPantalla(texto: String): JsonObject?` sobre `simplificar(texto)`: «qué dice esto/aquí», «qué hay en mi/la pantalla», «qué ves», «lee/mira mi/la pantalla», «explícame esto/este error», «qué es esto» → `{"pregunta": texto original}`.
- Mensajes: Negada → «GNOME no me dejó ver la pantalla. Pídemelo otra vez y dale «Permitir».»; Fallo → «No pude tomar la foto de la pantalla: …»; `SinVision` → «Para ver tu pantalla me falta una pieza (853 MB). Bájala desde el globo.»
- `esconder` en Main: `oculto=true` (bolita y globo invisibles), espera 300 ms, captura, `oculto=false` (en `finally`).

- [ ] Tests: `atajoReconoceLasFrases`, `atajoIgnoraOtrasCosas` («qué hora es», «pon música»), `negadaExplicaQueHacer`, `sinVisionDiceQueFalta`, `okDevuelveLoQueDiceElModelo`, `escondeMientrasCaptura`. RED→GREEN, suite completa, commit y push.
- [ ] **Checkpoint con Juan**: «¿qué dice esto?» con un texto en pantalla; anotar tiempo de respuesta y `nvidia-smi`.
