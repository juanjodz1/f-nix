# «Oye Jarvis» Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que Juan diga «Oye Jarvis» con el celular en la mesa y la pantalla apagada y Jarvis conteste por voz. Con la pantalla encendida y desbloqueada aparece una bolita azul animada.

**Architecture:**
- Un servicio en primer plano (tipo micrófono) lee el micrófono, pasa el audio por una puerta de sonido y, cuando hay sonido, lo entrega a un detector Vosk con gramática cerrada.
- Al detectar la frase, suelta el micrófono y entrega el turno a un `Conversador` único que vive en `JarvisApp`. Es la lógica que hoy está en `ChatViewModel`, movida para que la usen el chat y el servicio.
- La bolita es una ventana superpuesta con Compose que dibuja el estado del `Conversador`.

**Tech Stack:**
- Kotlin, Compose, Room y DataStore (ya en el proyecto).
- `com.alphacephei:vosk-android` 0.3.75 (teléfono) y `com.alphacephei:vosk` (JVM, solo pruebas opcionales en el PC).
- Modelo `vosk-model-small-es-0.42`.

**Spec:** `docs/superpowers/specs/2026-12-08-oye-jarvis-design.md` (amplía `docs/2026-12-08-jarvis-movil-design.md`; el plan base es `docs/superpowers/plans/2026-12-08-jarvis-movil.md`, sus tareas 8–11 van después de este plan).

## Global Constraints

- Todo lo de `docs/superpowers/plans/2026-12-08-jarvis-movil.md` § Global Constraints sigue valiendo (paquete `com.jarvis.movil`, español, minSdk 29 / targetSdk 36, instrucciones en fish en `README.md`, cada tarea termina con una prueba en el teléfono escrita en el README).
- Frase: **«oye jarvis»**. El detector es 100 % local; la pregunta usa `OidoAndroid` tal cual (prefiere sin conexión, puede usar red: decisión de Juan).
- Sensibilidad en Ajustes: **baja / media / alta**; predeterminada **media**.
- Notificación fija: título «Jarvis escucha “Oye Jarvis”», acción **«Detener»**.
- Tras reiniciar o si el servicio murió con el interruptor activo: notificación «Toca para que Jarvis vuelva a escuchar “Oye Jarvis”».
- Durante una llamada (`AudioManager.mode` = `MODE_IN_CALL` o `MODE_IN_COMMUNICATION`) el detector no escucha.
- Volumen multimedia en 0 → vibrar en lugar de hablar.
- Pantalla apagada o bloqueada → solo voz; abrir apps responde «Desbloquea el celular para abrir ‹app›.».
- Bolita:
  - 96 dp, abajo al centro, fondo oscuro circular, estados reposo / escuchando / pensando / hablando.
  - Etiqueta debajo: «escuchando…», «pensando…», «hablando…».
  - Toque → abre el chat; deslizar hacia abajo → calla y cierra.
  - Desaparece 4 s después de terminar.
  - No sale si la app de Jarvis está a la vista.
  - Su aspecto copia `entregas/boceto-bolita.html`.
- Metas (se miden, no bloquean): < 1 % batería/hora en silencio, < 3 %/hora con TV, < 1 falsa activación/hora.

## Review Focus

1. **Llega una llamada en mitad de una respuesta por «Oye Jarvis».** Jarvis se calla, suelta el micrófono y no vuelve a escuchar hasta colgar. Prueba en Task 3 (`ReglasEscucha`) y en el README (Task 5).
2. **El detector y el chat piden el micrófono a la vez** (Juan toca el micrófono de la app mientras el servicio escucha). El detector se para antes de que empiece el reconocedor y vuelve cuando el `Conversador` deja de estar ocupado. Prueba en Task 3.
3. **El modelo de Vosk falta o está a medias** (descarga cortada, zip corrupto). El interruptor no arranca el servicio y Ajustes dice «Falta descargar el detector»; nunca se cierra la app. Prueba en Task 4.
4. **Ruido constante** (TV). La puerta de sonido sube el nivel de ruido de fondo y no deja abierto el detector para siempre. Prueba en Task 3 (`PuertaSonido` con ruido estable).
5. **Activación sin pregunta** («Oye Jarvis» y luego silencio). Espera 8 s sin decir nada, cuenta la activación como cancelada y vuelve a escuchar «Oye Jarvis». Prueba en Task 2.

---

## Estructura de archivos

```
app/src/main/java/com/jarvis/movil/
  conversacion/Conversador.kt       (nuevo) lógica de ChatViewModel movida aquí; una instancia en JarvisApp
  ui/ChatViewModel.kt               (cambia) envoltorio fino sobre Conversador
  activacion/DetectorFrase.kt       (nuevo) interfaz + AceptadorFrase (lee el JSON de Vosk y decide)
  activacion/DetectorVosk.kt        (nuevo) Vosk con gramática cerrada
  activacion/PuertaSonido.kt        (nuevo) nivel de sonido / ruido de fondo
  activacion/ReglasEscucha.kt       (nuevo) ¿debe escuchar ahora? (interruptor, llamada, conversación)
  activacion/ServicioEscucha.kt     (nuevo) servicio en primer plano
  activacion/ReceptorArranque.kt    (nuevo) aviso tras reiniciar
  activacion/Avisos.kt              (nuevo) canales y notificaciones
  activacion/ModeloVosk.kt          (nuevo) catálogo + descompresión del zip
  bolita/OrbeCanvas.kt              (nuevo) dibujo de la bolita en Compose
  bolita/OverlayBolita.kt           (nuevo) ventana superpuesta, gestos, visibilidad
  voz/Voz.kt                        (cambia) VozConAviso (vibra si el volumen es 0)
  herramientas/Telefono.kt          (cambia) abrir apps con pantalla bloqueada
  ajustes/Ajustes.kt  ui/AjustesViewModel.kt  ui/PantallaAjustes.kt   (cambian) sección «Oye Jarvis»
```

---

### Task 1: Prueba rápida del detector en el PC (vocabulario y gramática)

Resuelve el riesgo 1 del spec antes de construir nada más.

**Files:**
- Create:
  - `activacion/DetectorFrase.kt`
  - `activacion/ModeloVosk.kt` (solo el catálogo)
  - `app/src/test/java/com/jarvis/movil/activacion/AceptadorFraseTest.kt`
  - `app/src/test/java/com/jarvis/movil/activacion/VoskIntegracionTest.kt` (opcional, como `LlamaNativoIntegracionTest`)
- Modify:
  - `gradle/libs.versions.toml` y `app/build.gradle.kts`: `vosk-android` en `implementation`; `com.alphacephei:vosk` en `testImplementation`, solo para la prueba opcional.

**Interfaces:**
- Produces:
  - `interface DetectorFrase { fun empezar(); fun parar(); val detecciones: Flow<Unit> }`
  - `fun interface FuenteAudio { suspend fun leer(buffer: ShortArray): Int }`
  - `class AceptadorFrase(val frase: List<String>, var umbral: Float) { fun acepta(jsonVosk: String): Boolean }`. Acepta si el `result` de Vosk trae exactamente las palabras de `frase` en orden, cada una con `conf >= umbral`.
  - `enum class Sensibilidad(val umbral: Float) { BAJA(0.85f), MEDIA(0.7f), ALTA(0.55f) }`. Son valores iniciales; los ajusta la prueba del paso 3.
  - `val GRAMATICA: String`, el JSON de la gramática.
  - `ModeloVosk.ES_PEQUENO: ModeloInfo` (id `vosk-es`, archivo `vosk-model-small-es-0.42.zip`, url `https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip`, bytes y sha256 medidos en el paso 1).

- [ ] **Step 1: Pedir acceso al host y medir el modelo.** Con `update_environment`, añadir `alphacephei.com` (y el CDN al que redirija). Avisar a Juan en una línea antes. Descargar el zip en el scratchpad, anotar bytes y SHA-256, descomprimir y buscar `jarvis` en `graph/words.txt`.
  - Si la palabra no está: probar secuencias del vocabulario que suenen igual («yarvis», «jar vis», «jarbis») y quedarse con la que mejor funcione en el paso 3.
  - Si ninguna funciona: **parar y avisar a Juan** antes de seguir (el spec lo exige).
- [ ] **Step 2: Escribir las pruebas que deben fallar (`AceptadorFraseTest`).**
  - `acepta("""{"result":[{"word":"oye","conf":0.9},{"word":"jarvis","conf":0.8}],"text":"oye jarvis"}""") == true` con umbral 0.7.
  - Con la misma frase y `conf` 0.6 en «jarvis» → `false`.
  - `"text":"jarvis"` solo → `false`.
  - `"text":"[unk] oye jarvis"`: decide y documenta la regla. Recomendado: aceptar si la frase está al final, para que «bueno, oye jarvis» funcione.
  - JSON vacío o mal formado → `false` sin lanzar excepción.
- [ ] **Step 3: Implementar `AceptadorFrase` y la gramática.** Prueba opcional `VoskIntegracionTest`, que se salta si falta `JARVIS_VOSK`:
  - Genera audio de 16 kHz con `espeak-ng -v es` (instalarlo en el contenedor si hace falta) para «oye jarvis», «oye javier», «hoy hace calor» y «jarvis».
  - Comprueba que solo «oye jarvis» se acepta con `MEDIA`.
  - Anota los valores de `conf` que salen. Ajusta los umbrales de `Sensibilidad` si es necesario y deja el motivo en un comentario.
- [ ] **Step 4:** `./gradlew testDebugUnitTest` → PASS (y la opcional con `JARVIS_VOSK=<ruta del modelo>`).
- [ ] **Step 5: Commit** `feat: aceptador de «Oye Jarvis» y gramática de Vosk`. Registrar en el ledger la palabra elegida y las `conf` medidas.

### Task 2: `Conversador` compartido

**Files:**
- Create: `conversacion/Conversador.kt`
- Modify:
  - `ui/ChatViewModel.kt` (delegar todo)
  - `JarvisApp.kt` (una instancia; ahí se crean `Asistente`, `OidoAndroid` y `VozAndroid`)
  - `MainActivity.kt`
- Test: mover `ui/ChatViewModelTest.kt` → `conversacion/ConversadorTest.kt`, con las mismas pruebas, más las nuevas.

**Interfaces:**
- Consumes: `Oido`, `Voz`, `EventoTurno`, `AccionPendiente`, `Confirmaciones` (ya existen).
- Produces:
  - `class Conversador(oido: Oido, voz: Voz, responder: (String) -> Flow<EventoTurno>, segundosConversacion: () -> Int, faltaModelo: () -> Boolean, alcance: CoroutineScope)`.
  - Métodos que ya existían en `ChatViewModel` y se mueven tal cual: `estado: StateFlow<EstadoChat>`, `microfono()`, `enviarTexto(t)`, `confirmar()`, `cancelar()`, `permisoDenegado()`, `revisarModelo()`.
  - `val ocupado: StateFlow<Boolean>`: true desde que empieza un turno hasta que termina el modo conversación.
  - `fun activadoPorVoz()`: empieza a escuchar en el acto (el tono ya lo pone el servicio), con 8 s de espera. Si hay silencio, no dice nada y cuenta la activación como cancelada. Si hay texto, sigue igual que `microfono()`. Siempre suma 1 a `activaciones`.
  - `fun callar()`: lo que hace el gesto de deslizar. Cancela el turno sin decir nada y deja `ocupado = false`.
  - `val contadores: StateFlow<Contadores>`, con `data class Contadores(val dia: LocalDate, val activaciones: Int, val canceladas: Int)`. Se reinicia al cambiar de día.
  - `fun precargar()`: lo usa el servicio para lanzar `motor.asegurarCargado()` sin bloquear. El `Conversador` recibe el motor como lambda `precargarModelo: suspend () -> Unit = {}`.
- `ChatViewModel` expone las mismas funciones que hoy y llama a `JarvisApp.conversador`. Las pruebas de UI existentes no cambian de comportamiento.

- [ ] **Step 1: Mover las pruebas a `ConversadorTest`** y añadir:
  - `activadoPorVozConSilencioNoHablaYCuentaCancelada`: `OidoFalso(Silencio)` → `voz.dicho` vacío; `contadores.value.activaciones == 1`, `canceladas == 1`; `ocupado.value == false`.
  - `activadoPorVozConPreguntaResponde`: `OidoFalso(Texto("hola"), Silencio)` → `voz.dicho == ["Dijiste: hola."]`; primera espera 8000 ms.
  - `ocupadoDuranteElTurno`: un `responder` que suspende en un `CompletableDeferred` → `ocupado.value == true`; al completarlo y terminar el modo conversación → `false`.
  - `callarCortaSinDecirNada`: durante la respuesta, `callar()` → no se dice nada más y `ocupado == false`.
  - `contadoresSeReinicianAlCambiarDeDia`: inyecta `hoy: () -> LocalDate`.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*ConversadorTest*'` → FAIL (no existe `Conversador`).
- [ ] **Step 3: Implementar.** Mover la lógica de `ChatViewModel` a `Conversador` y añadir lo nuevo. `ChatViewModel` queda en unas 30 líneas.
- [ ] **Step 4:** `./gradlew testDebugUnitTest assembleDebug` → PASS.
- [ ] **Step 5: Commit** `refactor: Conversador compartido entre chat y activación por voz`.

### Task 3: Puerta de sonido y reglas de escucha (lógica pura)

**Files:**
- Create: `activacion/PuertaSonido.kt`, `activacion/ReglasEscucha.kt`
- Test: `activacion/PuertaSonidoTest.kt`, `activacion/ReglasEscuchaTest.kt`

**Interfaces:**
- Produces:
  - `class PuertaSonido(margenDb: Float = 10f, colaMs: Int = 1500, previoMs: Int = 300, muestrasPorTrozo: Int = 480)`. Una llamada a `fun procesar(trozo: ShortArray): List<ShortArray>` devuelve los trozos que hay que pasar al detector: vacía con la puerta cerrada; al abrirse incluye los `previoMs` anteriores.
    - `ruidoDb` se sigue con una media lenta solo mientras la puerta está cerrada, y con una subida lenta (≈ 1 dB/s) si el nivel se queda estable más de 10 s. Así la TV constante termina cerrando la puerta.
    - `val abierta: Boolean`.
  - `data class Situacion(val interruptor: Boolean, val modeloListo: Boolean, val enLlamada: Boolean, val conversando: Boolean)` y `fun debeEscuchar(s: Situacion): Boolean`.
  - `enum class Pantalla { APAGADA_O_BLOQUEADA, LIBRE }` y `fun mostrarBolita(p: Pantalla, appVisible: Boolean, permisoOverlay: Boolean): Boolean`.

- [ ] **Step 1: Escribir las pruebas que deben fallar.** Audio sintético: seno de 440 Hz a varios niveles + silencio.
  - `silencioNoAbre`: 2 s de amplitud 30 → `procesar` siempre vacío.
  - `vozAbreYDevuelveElPrevio`: 1 s de silencio y luego un trozo de amplitud 8000 → devuelve 1 + `previoMs/10` trozos.
  - `cierraTrasLaCola`: después de la voz, 1,6 s de silencio → cerrada.
  - `ruidoConstanteTerminaCerrando` *(Review Focus 4)*: 60 s de amplitud 3000 constante → `abierta == false` al final.
  - `debeEscuchar`: falso si `enLlamada` *(Review Focus 1)*, si `conversando` *(Review Focus 2)*, si falta el interruptor o el modelo; verdadero solo con todo bien.
  - `mostrarBolita`: solo con `LIBRE`, sin la app visible y con permiso.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3: Implementar.** El nivel es el RMS en dB de cada trozo; la puerta se abre con `nivel > ruidoDb + margenDb`.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5: Commit** `feat: puerta de sonido y reglas de escucha`.

### Task 4: Modelo de Vosk y sección «Oye Jarvis» en Ajustes

**Files:**
- Modify:
  - `activacion/ModeloVosk.kt`: `descomprimir(zip: File, destino: File): Boolean` y `fun listo(dir: File): Boolean`.
  - `ajustes/Ajustes.kt`: claves `oye_jarvis` (Boolean, predeterminado false) y `sensibilidad` (String, predeterminado `MEDIA`).
  - `ui/AjustesViewModel.kt` y `ui/PantallaAjustes.kt`.
  - `JarvisApp.kt`: ruta `filesDir/vosk`.
- Test: `activacion/ModeloVoskTest.kt`

**Interfaces:**
- Consumes: `Descargador` (ya existe; el zip es un `ModeloInfo` más) y `ModeloVosk.ES_PEQUENO` (Task 1).
- Produces:
  - `ModeloVosk.listo(dir)`: true si existe `dir/vosk-model-small-es-0.42/am` (o el subdirectorio que trae el zip) y el marcador `dir/.listo`.
  - Ajustes expone `oyeJarvis: Flow<Boolean>` y `sensibilidad: Flow<Sensibilidad>`, y `guardar(oyeJarvis = …, sensibilidad = …)`.
  - La pantalla de Ajustes tiene la sección «Oye Jarvis», en este orden:
    - fila del detector: descargar / importar / borrar con progreso, igual que la de los modelos;
    - interruptor «Escuchar “Oye Jarvis”»;
    - fila del permiso «Mostrar sobre otras apps»: estado + botón que abre `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`;
    - sensibilidad;
    - contadores de hoy (`Conversador.contadores`).

- [ ] **Step 1: Escribir las pruebas que deben fallar.**
  - `descomprimeYMarcaListo`: un zip de prueba con `vosk-model-small-es-0.42/am/final.mdl` → `listo == true`.
  - `zipCorruptoNoQuedaListo` *(Review Focus 3)*: bytes aleatorios → `descomprimir == false`, `listo == false`, sin excepción y sin carpeta a medias.
  - `zipConRutaMaliciosa`: una entrada `../fuera.txt` → se rechaza y no escribe fuera de `destino`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3: Implementar.**
  - Descomprimir en `destino.tmp` y renombrar al terminar.
  - Al activar el interruptor sin el modelo listo: no lo guarda y muestra «Falta descargar el detector».
  - Al activarlo con el modelo listo: pide `RECORD_AUDIO` y `POST_NOTIFICATIONS` si faltan y llama a `ServicioEscucha.iniciar(context)` (Task 5; en esta tarea, un stub que no hace nada).
- [ ] **Step 4:** `./gradlew testDebugUnitTest assembleDebug` → PASS.
- [ ] **Step 5: Commit** `feat: descarga del detector y ajustes de «Oye Jarvis»`.

### Task 5: Servicio de escucha (pantalla apagada, solo voz)

**Files:**
- Create:
  - `activacion/DetectorVosk.kt`
  - `activacion/ServicioEscucha.kt`
  - `activacion/Avisos.kt`
  - `activacion/ReceptorArranque.kt`
- Modify:
  - `AndroidManifest.xml`:
    - permisos `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`, `SYSTEM_ALERT_WINDOW`;
    - `<service android:foregroundServiceType="microphone" android:exported="false">`;
    - el receptor de `BOOT_COMPLETED`.
  - `voz/Voz.kt`: `class VozConAviso(base: Voz, volumenMultimedia: () -> Int, vibrar: () -> Unit) : Voz`.
  - `herramientas/Telefono.kt`: `HerramientaAbrirApp(context, bloqueado: () -> Boolean)`.
  - `README.md`: Paso 6.
- Test:
  - `voz/VozConAvisoTest.kt`
  - `herramientas/TelefonoTest.kt` (añadir)

**Interfaces:**
- Consumes:
  - `DetectorFrase`, `AceptadorFrase`, `GRAMATICA` y `Sensibilidad` (Task 1);
  - `PuertaSonido`, `debeEscuchar` y `Situacion` (Task 3);
  - `Conversador.ocupado`, `activadoPorVoz()` y `precargar()` (Task 2);
  - `ModeloVosk.listo` y `Ajustes.oyeJarvis/sensibilidad` (Task 4).
- Produces:
  - `ServicioEscucha.iniciar(context)` y `ServicioEscucha.detener(context)`;
  - `ServicioEscucha.vivo: StateFlow<Boolean>`, que usa la Task 6.
- **Bucle del servicio:**
  1. Mientras `debeEscuchar`, `AudioRecord` (16 kHz mono, fuente `VOICE_RECOGNITION`) → `PuertaSonido` → `Recognizer.acceptWaveForm` → `AceptadorFrase`.
  2. Al detectar:
     - parar `AudioRecord`;
     - tono `ToneGenerator(STREAM_MUSIC).startTone(TONE_PROP_BEEP, 150)`;
     - `conversador.precargar()`;
     - `conversador.activadoPorVoz()`.
  3. Esperar `ocupado == false` y volver al paso 1.
  4. `AudioManager.mode` se revisa cada segundo y con `OnModeChangedListener` (API 31+).
- **Notificaciones** (`Avisos`):
  - canal «Escucha» (importancia baja) para la fija;
  - canal «Avisos» para el «Toca para que Jarvis vuelva a escuchar».
  - `ReceptorArranque` publica ese aviso si `oyeJarvis == true`.
  - El mismo aviso sale al abrir la app si `oyeJarvis == true` y el servicio no está vivo (p. ej., tras `adb install`).

- [ ] **Step 1: Escribir las pruebas que deben fallar.**
  - `VozConAvisoTest.volumenCeroVibraYNoHabla`: `volumenMultimedia = { 0 }` → `base.dicho` vacío y `vibrar` llamado una vez por turno, no por frase.
  - `volumenNormalHabla`.
  - `TelefonoTest.abrirConPantallaBloqueada`: la regla `mensajeBloqueado("WhatsApp") == "Desbloquea el celular para abrir WhatsApp."`. Prueba la función pura; el `HerramientaAbrirApp` la usa cuando `bloqueado()`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3: Implementar** el servicio, el detector, los avisos y el receptor según las interfaces. Detalles:
  - El servicio fija la `Sensibilidad` al empezar y la vuelve a leer en cada cambio de Ajustes.
  - `JarvisApp` crea la voz como `VozConAviso(VozAndroid(...), …)`.
  - `bloqueado = { keyguard.isKeyguardLocked || !power.isInteractive }`.
- [ ] **Step 4:** `./gradlew testDebugUnitTest assembleDebug` → PASS.
- [ ] **Step 5: README «Paso 6 — Oye Jarvis con la pantalla apagada».** Contenido:
  - activar el interruptor;
  - poner Jarvis en «Batería: sin restricciones» (Ajustes de Android → Apps → Jarvis → Batería);
  - con la pantalla apagada y el celular en la mesa: «Oye Jarvis» → tono → «¿qué hora es?»;
  - «Oye Jarvis» y callarse;
  - «oye Javier»;
  - una llamada entrante en medio;
  - volumen multimedia en 0;
  - «abre WhatsApp» con la pantalla bloqueada;
  - reiniciar el teléfono → aviso;
  - medir una hora en silencio y una con TV (Ajustes de Android → Batería), y anotar los contadores.
  - **Riesgo 2 del spec:** si con la pantalla apagada el reconocedor no oye la pregunta, Juan lo reporta y se añade la Task 5b (abajo).
- [ ] **Step 6: Commit** `feat: escucha «Oye Jarvis» con la pantalla apagada`. Entregar el APK y esperar el resultado de Juan antes de la Task 6.

### Task 5b (solo si falla el riesgo 2): pregunta con Vosk en dictado libre

**Files:**
- Create: `voz/OidoVosk.kt`, que implementa `Oido` con `Recognizer` sin gramática.
- Modify: `JarvisApp.kt`, para elegir `OidoVosk` cuando la activación es por voz y la pantalla está apagada.

- [ ] **Step 1:** Prueba `OidoVoskTest` con una `FuenteAudio` falsa y un reconocedor falso: el texto final de Vosk llega como `ResultadoOido.Texto`; 8 s sin voz dan `Silencio`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implementar. **Step 4:** Run → PASS.
- [ ] **Step 5: Commit** `feat: pregunta con Vosk cuando la pantalla está apagada`.

### Task 6: La bolita

**Files:**
- Create: `bolita/OrbeCanvas.kt`, `bolita/OverlayBolita.kt`
- Modify:
  - `activacion/ServicioEscucha.kt`: muestra y oculta la bolita.
  - `MainActivity.kt`: avisa al `Conversador` o a `JarvisApp` si la app está a la vista (`appVisible`).
  - `README.md`: Paso 7.
- Test: `bolita/EstadoBolitaTest.kt`

**Interfaces:**
- Consumes: `Conversador.estado` / `ocupado` (Task 2), `mostrarBolita` y `Pantalla` (Task 3), `ServicioEscucha` (Task 5).
- Produces:
  - `enum class EstadoBolita { REPOSO, ESCUCHANDO, PENSANDO, HABLANDO }` y `fun estadoBolita(e: EstadoChat): EstadoBolita`:
    - `escuchando` → ESCUCHANDO;
    - `"pensando…"`, `"cargando…"` o `"usando …"` → PENSANDO;
    - `"hablando…"` → HABLANDO;
    - el resto → REPOSO.
  - `fun etiquetaBolita(e: EstadoChat): String`: el texto que va debajo; durante una confirmación, el `resumen` de la acción.
  - `@Composable fun Orbe(estado: EstadoBolita, modifier: Modifier)`:
    - el mismo dibujo y los mismos parámetros por estado que `entregas/boceto-bolita.html` (`PARAMS`), con transición suave;
    - 10 anillos y 220 chispas (menos que el boceto, para gastar menos batería).
  - `class OverlayBolita(context, conversador)` con `mostrar()` y `ocultar()`:
    - ventana `TYPE_APPLICATION_OVERLAY` con `FLAG_NOT_FOCUSABLE`, abajo al centro;
    - toque → abre `MainActivity` con `FLAG_ACTIVITY_NEW_TASK`;
    - arrastre hacia abajo de más de 48 dp → `conversador.callar()` y `ocultar()`;
    - se oculta 4 s después de `ocupado == false`.

- [ ] **Step 1: Escribir las pruebas que deben fallar** de `estadoBolita` y `etiquetaBolita` para cada estado, incluida la confirmación (etiqueta = `resumen`).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implementar; mostrar la bolita solo si `mostrarBolita(...)`. **Step 4:** `./gradlew testDebugUnitTest assembleDebug` → PASS.
- [ ] **Step 5: README «Paso 7 — La bolita».** Pruebas:
  - conceder «Mostrar sobre otras apps»;
  - con la pantalla encendida en el inicio: «Oye Jarvis» → bolita con sus estados;
  - tocarla → chat con la conversación;
  - deslizarla hacia abajo → se calla y se cierra;
  - «borra la nota 1» → el resumen aparece bajo la bolita;
  - con Jarvis abierto no aparece;
  - sin el permiso → solo voz.
- [ ] **Step 6: Commit** `feat: bolita de Jarvis sobre otras apps`. Entregar el APK y el zip del código.
