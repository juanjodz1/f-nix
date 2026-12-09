# Fénix para PC — Etapa 2 (Voz) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** En el PC, Juan dice «Fénix, despierta» (o pulsa un atajo de teclado, o el botón del micrófono), Fénix
escucha la pregunta, la entiende con whisper.cpp en la GTX 1070 y contesta en voz alta con Piper, igual que en el
celular; todo dentro del PC.

**Architecture:** Lo puro de la activación del celular (`PuertaSonido`, `ModeloVosk`, reglas de reintento) pasa a
`:nucleo`. En `:pc`, el micrófono es un proceso `pw-record` (PipeWire) leído como `FuenteAudio`; el detector usa Vosk
(JVM) con la misma gramática y `AceptadorFrase` del celular; el `Oido` graba una frase con su propio corte por silencio
y la manda a un `whisper-server` local (proceso hijo, como `llama-server`); la `Voz` pasa cada frase por `piper` y la
suena con `pw-play`. El atajo de teclado es un atajo personalizado de GNOME que toca un archivo que Fénix vigila.

**Tech Stack:** lo de la etapa 1 + `com.alphacephei:vosk:0.3.45` (JNA, trae `libvosk` linux-x86-64),
whisper.cpp `v1.9.6` (`whisper-server`, compilado con `GGML_VULKAN`), Piper `2023.11.14-2` (binario oficial
`piper_linux_x86_64.tar.gz`), PipeWire (`pw-record`, `pw-play`), `gsettings`.

**Spec:** `docs/superpowers/specs/2026-12-09-fenix-pc-design.md` (etapa 2). Plan anterior:
`docs/superpowers/plans/2026-12-09-fenix-pc-etapa1.md`.

## Global Constraints

- Todo lo de Global Constraints de la etapa 1 sigue valiendo (CachyOS/GNOME/fish, `SOFTWARE_FAST`, textos en español
  y tuteo, atribución en commits, push a `claude/jarvis-movil` y `main`, la app Android sin cambios de comportamiento:
  `:nucleo` + `:app` en verde con ≥ 304 tests).
- Anti-objetivo: **ningún audio ni texto dicho sale del PC.** whisper-server escucha solo en `127.0.0.1`; Vosk y Piper
  corren en proceso local. Las únicas descargas son las de instalación (abajo), con sha256 verificado.
- Archivos de voz en `~/.local/share/fenix/voz/` (`Rutas.voz`), los pone `pc/instalar-voz.fish`:
  - `whisper-server` — whisper.cpp `v1.9.6`, `-DGGML_VULKAN=ON -DBUILD_SHARED_LIBS=OFF`, objetivo `whisper-server`.
  - `ggml-large-v3-turbo-q5_0.bin` — 574041195 bytes, sha256
    `394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2`, de
    `https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin` (MIT).
  - `piper/` — `https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz`, sha256
    `a50cb45f355b7af1f6d758c1b360717877ba0a398cc8cbe6d2a7a3a26e225992` (MIT; trae sus `.so` y `espeak-ng-data`:
    se usa la carpeta entera, el binario es `piper/piper`).
  - `es_MX-claude-high.onnx` — 63122309 bytes, sha256
    `3ef40a71ea63852cd8ab7e6fa7d2ecdcfa67a0b47c9c48e3f10e02ee02083ea0`, y `es_MX-claude-high.onnx.json` — 4963 bytes,
    sha256 `1afc81f703c0e4cb3b4d7c0dca096b8b54a98806807f0170cf5eb5557723c12d`, de
    `https://huggingface.co/rhasspy/piper-voices/resolve/v1.0.0/es/es_MX/claude/high/` (22050 Hz, mono).
  - `vosk/` — `ModeloVosk.ES_PEQUENO` (mismo zip y sha256 que el celular), descomprimido con `bsdtar` y marcado con
    el archivo `.listo` que espera `ModeloVosk.listo`.
- Audio: micrófono `pw-record --rate 16000 --channels 1 --format s16 -` (16 kHz mono 16 bits, igual que Vosk en el
  celular); salida `pw-play --rate 22050 --channels 1 --format s16 -`.
- Memoria de la tarjeta: llama-server (~5 GB) + whisper turbo q5 (~1 GB) deben caber juntos en 8 GB; whisper-server se
  libera tras 30 min sin uso, como el modelo.
- Frase de activación: la misma del celular (`FRASE`, `GRAMATICA`, `AceptadorFrase`, `Sensibilidad`; MEDIA por defecto).
- Atajo de teclado: `<Super>f`, nombre «Hablar con Fénix», comando
  `sh -c 'mkdir -p "$XDG_RUNTIME_DIR/fenix" && touch "$XDG_RUNTIME_DIR/fenix/hablar"'`.

## Review Focus

1. Silencio o ruido de fondo mandado a whisper → whisper «alucina» frases como «Gracias por ver el video.» o
   «Subtítulos realizados por la comunidad de Amara.org»; Fénix debe tomarlo como silencio, no como orden.
   (Test en Task 4: `alucinacionesSonSilencio`.)
2. Fénix hablando o en medio de una conversación → el detector no debe oírse a sí mismo ni dispararse de nuevo; queda
   parado mientras `Conversador.ocupado` sea true y vuelve al terminar. (Test en Task 9: `detectorParaMientrasConversa`.)
3. Micrófono que no abre o se corta (`pw-record` falta o sale) → el detector reintenta con esperas crecientes sin
   tumbar la app ni girar en vacío; el oído responde un error claro. (Tests en Task 6: `microfonoQueFallaReintenta`;
   Task 4: `sinMicrofonoDiceQuePasa`.)
4. Voz sin instalar (faltan whisper, Piper o Vosk) → el chat escrito sigue igual; el micrófono dice qué falta y que se
   corre `fish ~/f-nix/pc/instalar-voz.fish`; sin Piper responde solo por escrito. (Test en Task 8: `sinVozDiceComoInstalar`.)
5. Atajo o «Fénix, despierta» mientras Fénix habla → se calla en el acto (mata `piper` y `pw-play`, no quedan procesos
   sonando) y escucha. (Test en Task 5: `callarCortaLaFraseEnCurso`.)

---

## File Structure

```
nucleo/.../activacion/PuertaSonido.kt   ← movido de :app (+ PuertaSonidoTest)
nucleo/.../activacion/ModeloVosk.kt     ← movido de :app (+ ModeloVoskTest)
nucleo/.../activacion/ReglasNucleo.kt   ← Situacion, debeEscuchar, Lectura, clasificarLectura, esperaReintento
app/.../activacion/ReglasEscucha.kt     se queda con lo de Android (esLlamada, debeCallar, Pantalla, mostrarBolita, crearSeguro)
pc/build.gradle.kts                     + implementation(libs.vosk.jvm)
pc/instalar-voz.fish                    whisper-server + descargas con sha256
pc/.../sistema/Rutas.kt                 + voz, whisperServidor, whisperModelo, piper, vozPiper, vozPiperJson, vosk, pidWhisper, buzon
pc/.../sistema/Microfono.kt             Microfono, CanalAudio, MicrofonoPipeWire
pc/.../motor/ServidorLocal.kt           proceso hijo con /health, carga bajo demanda, liberación por inactividad
pc/.../motor/Huerfano.kt                (sin cambios: ya recibe el nombre)
pc/.../voz/Grabador.kt                  grabarFrase(): corte por silencio
pc/.../voz/Wav.kt                       wav(muestras, hz): ByteArray
pc/.../voz/OidoWhisper.kt               Oido con whisper-server
pc/.../voz/VozPiper.kt                  VozEnCola + piper → pw-play
pc/.../voz/Tono.kt                      pitido al despertar
pc/.../voz/DetectorPc.kt                DetectorFrase con Vosk + micrófono
pc/.../voz/EstadoVoz.kt                 qué piezas de voz están instaladas
pc/.../sistema/Buzon.kt                 vigila $XDG_RUNTIME_DIR/fenix/hablar
pc/.../sistema/AtajoGnome.kt            crea el atajo <Super>f con gsettings
pc/.../voz/ControlEscucha.kt            cuándo corre el detector y qué hace al despertar
pc/.../ajustes/AjustesPc.kt             + escucharFrase, sensibilidad, responderEnVoz
pc/.../ventanas/Globo.kt, PantallaAjustes.kt, Main.kt
pc/LEEME.md                              + sección Etapa 2
```

---

### Task 1: Pasar a `:nucleo` lo puro de la activación

**Files:**
- Move (`git mv`, main + test): `app/.../activacion/PuertaSonido.kt`, `ModeloVosk.kt`, `PuertaSonidoTest.kt`,
  `ModeloVoskTest.kt` → mismos paquetes en `nucleo/`.
- Split `app/.../activacion/ReglasEscucha.kt`: `Situacion`, `debeEscuchar`, `Lectura`, `clasificarLectura`,
  `esperaReintento` → `nucleo/.../activacion/ReglasNucleo.kt`. Lo que usa `android.media` o es de pantalla se queda.
  `ReglasEscuchaTest` / `CorreccionesRevisionTest` se quedan en `:app` (usan `AudioManager`; mismo paquete, compilan igual).

**Interfaces:**
- Produces (paquete `com.fenixasistente.app.activacion`, en `:nucleo`): `class PuertaSonido(margenDb, colaMs, previoMs,
  muestrasPorTrozo)` con `procesar(trozo: ShortArray): List<ShortArray>` y `abierta`; `object ModeloVosk` (`ES_PEQUENO`,
  `descomprimir`, `carpetaModelo`, `listo`); `data class Situacion(interruptor, modeloListo, enLlamada, conversando)`,
  `debeEscuchar(s): Boolean`, `enum Lectura`, `clasificarLectura(n): Lectura`, `esperaReintento(intento): Long`.

- [ ] **Step 1: Línea base** — Run: `./gradlew :nucleo:test :app:testDebugUnitTest`. Expected: 304 tests (129 + 175),
  23 skipped, 0 failures.
- [ ] **Step 2: Mover y partir** — sin cambios de lógica.
- [ ] **Step 3: Verificar** — Run: `./gradlew :nucleo:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`.
  Expected: BUILD SUCCESSFUL, misma suma de tests, 0 failures.
- [ ] **Step 4: Commit** — `git commit -m "Núcleo: puerta de sonido, modelo Vosk y reglas de escucha"`

### Task 2: Micrófono, WAV y corte por silencio

**Files:**
- Create: `pc/.../sistema/Microfono.kt`, `pc/.../voz/Grabador.kt`, `pc/.../voz/Wav.kt`
- Modify: `nucleo/.../activacion/PuertaSonido.kt` (+ parámetro `ruidoInicialDb: Float? = null`; null = como hoy, el
  primer trozo es el ruido de fondo; el celular no cambia).
- Test: `pc/src/test/.../sistema/MicrofonoTest.kt`, `pc/src/test/.../voz/GrabadorTest.kt`, `pc/src/test/.../voz/WavTest.kt`,
  `nucleo/src/test/.../activacion/PuertaSonidoTest.kt`

**Interfaces:**
- Consumes: `FuenteAudio` (núcleo: `suspend fun leer(buffer: ShortArray): Int`), `PuertaSonido`.
- Produces:
  - `interface CanalAudio : FuenteAudio, AutoCloseable` (leer devuelve -1 al cerrarse el micrófono);
    `fun interface Microfono { fun abrir(): CanalAudio? }` (null = no se pudo abrir).
  - `class MicrofonoPipeWire(private val comando: List<String> = PW_RECORD) : Microfono` — lee el stdout del proceso
    como muestras s16 little-endian; `close()` destruye el proceso.
  - `sealed interface Grabacion { data class Frase(val muestras: ShortArray); data object Silencio; data object Fallo }`
  - `suspend fun grabarFrase(fuente: FuenteAudio, maxSilencioMs: Long, finSilencioMs: Long = 900, maxMs: Long = 15_000): Grabacion`
    — trozos de 480 muestras (30 ms) por una `PuertaSonido(colaMs = finSilencioMs.toInt(), ruidoInicialDb = -60f)`
    (con el atajo, Juan puede empezar a hablar en el primer trozo: no se toma su voz como ruido de fondo); si la puerta no se abre en
    `maxSilencioMs` → `Silencio`; si se abre, junta lo que entrega hasta que se cierra o hasta `maxMs` → `Frase`; una
    lectura negativa antes de cualquier voz → `Fallo`.
  - `fun wav(muestras: ShortArray, hz: Int = 16_000): ByteArray` — WAV PCM 16 bits mono (cabecera de 44 bytes).

- [ ] **Step 1: Tests que fallan**
  - `MicrofonoTest.leeMuestrasDelProceso`: `MicrofonoPipeWire(listOf("printf", "\\001\\000\\002\\000\\377\\377"))`
    → `abrir()!!.leer(buf)` da 3 muestras `[1, 2, -1]`; la siguiente lectura da -1.
  - `MicrofonoTest.programaInexistenteDaNull`: comando `no-existe-xyz` → `abrir()` es null.
  - `GrabadorTest.soloSilencioEsSilencio`: fuente de ceros 2 s, `maxSilencioMs = 1000` → `Grabacion.Silencio`.
  - `GrabadorTest.vozEntreSilenciosEsFrase`: 0,5 s de ceros + 1 s de seno 440 Hz amplitud 8000 + 2 s de ceros →
    `Frase` con entre 1,0 y 2,5 s de muestras (incluye el previo de 300 ms y la cola).
  - `PuertaSonidoTest.ruidoInicialPermiteVozInmediata`: `PuertaSonido(ruidoInicialDb = -60f)`, primer trozo un seno
    de amplitud 8000 → `abierta` true. (Con el valor por defecto sigue cerrada: el test que ya existe no cambia.)
  - `GrabadorTest.hablarDesdeElPrimerTrozo`: 1 s de seno desde la primera muestra + 2 s de ceros → `Frase`.
  - `GrabadorTest.cortaEnElMaximo`: seno sin fin, `maxMs = 3000` → `Frase` de ≤ 3,1 s.
  - `GrabadorTest.microfonoCaidoEsFallo`: fuente que devuelve -1 → `Fallo`.
  - `WavTest.cabeceraCorrecta`: `wav(ShortArray(100))` → 244 bytes, empieza por `RIFF`, `WAVE`, canales 1, 16000 Hz,
    16 bits, tamaño de datos 200.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*MicrofonoTest' --tests '*GrabadorTest' --tests '*WavTest'` —
  Expected: FAIL (no compila: faltan las clases).
- [ ] **Step 3: Implementar** — `PW_RECORD = listOf("pw-record", "--rate", "16000", "--channels", "1", "--format", "s16", "-")`.
  La lectura del proceso en `Dispatchers.IO`; un byte suelto al final se guarda para la siguiente lectura.
- [ ] **Step 4: Run** lo mismo. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "PC: micrófono con PipeWire y corte por silencio"`

### Task 3: `ServidorLocal` — proceso hijo genérico (whisper-server)

**Files:**
- Create: `pc/.../motor/ServidorLocal.kt`; Test: `pc/src/test/.../motor/ServidorLocalTest.kt`
- Modify: `pc/.../sistema/Rutas.kt` (+ `voz`, `whisperServidor`, `whisperModelo`, `piper`, `vozPiper`, `vozPiperJson`,
  `vosk`, `pidWhisper`, `registroWhisper`, `buzon` = `$XDG_RUNTIME_DIR/fenix` o `/tmp/fenix-<usuario>` si no existe).

**Interfaces:**
- Consumes: `ProcesoServidor`, `LanzadorServidor` de `MotorServidor.kt` (etapa 1; no se tocan).
- Produces: `class ServidorLocal(nombre: String, lanzar: (puerto: Int) -> ProcesoServidor, cliente: OkHttpClient,
  alcance: CoroutineScope, sondeoMs: Long = 500, esperaArranqueMs: Long = 60_000, inactividadMs: Long = 30 * 60_000)`
  con `suspend fun asegurar(): Int?` (arranca si hace falta, espera `/health` 200, devuelve el puerto o null),
  `fun usado()` (reinicia el reloj de inactividad), `fun liberar()`, y `val vivo: Boolean`. Si el proceso murió,
  `asegurar()` lo detiene y arranca otro. Mismo patrón que `MotorServidor` (candado `Mutex`, puerto libre con
  `ServerSocket(0)`); `MotorServidor` no se reescribe en esta etapa.
- Produces: `class LanzadorWhisper(binario: File, modelo: File, registro: File, archivoPid: File)` — argumentos
  `-m <modelo> --host 127.0.0.1 --port <p> -l es -nt`, pid en `archivoPid` como `LanzadorReal`.

- [ ] **Step 1: Tests que fallan** (MockWebServer + proceso falso, como `MotorServidorTest`):
  `arrancaYDevuelveElPuerto`, `sinSaludDevuelveNullYDetiene`, `procesoMuertoSeReemplaza`,
  `seLiberaTrasInactividad` (`inactividadMs = 200`, tras `asegurar()` y 800 ms el proceso falso ya no vive),
  `usadoAplazaLaLiberacion`.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*ServidorLocalTest'` — Expected: FAIL (no compila).
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "PC: servidor local genérico para whisper"`

### Task 4: `OidoWhisper`

**Files:**
- Create: `pc/.../voz/OidoWhisper.kt`; Test: `pc/src/test/.../voz/OidoWhisperTest.kt`

**Interfaces:**
- Consumes: `Microfono`, `grabarFrase`, `wav`, `ServidorLocal`, `Oido`/`ResultadoOido` (núcleo).
- Produces: `class OidoWhisper(microfono: Microfono, servidor: ServidorLocal, cliente: OkHttpClient) : Oido` y
  `fun limpiarTranscripcion(texto: String): String?` (null = silencio).
  - `escuchar(maxSilencioMs)`: abre el micrófono (null → `Error(MENSAJE_SIN_MICROFONO)`); a la vez llama
    `servidor.asegurar()` en otra corrutina (la carga ocurre mientras el usuario habla); `grabarFrase`; `Silencio` →
    `ResultadoOido.Silencio`; `Fallo` → `Error(MENSAJE_SIN_MICROFONO)`; `Frase` → POST multipart a
    `http://127.0.0.1:<p>/inference` con `file` (`audio.wav`), `language=es`, `response_format=json`,
    `temperature=0`, `prompt=Fénix` → `{"text": ...}` → `limpiarTranscripcion` → `Texto` o `Silencio`. Servidor que no
    arranca → `Error("No pude arrancar el reconocimiento de voz. Mira ~/.local/share/fenix/whisper-server.log")`.
  - `cancelar()`: cierra el micrófono y cancela la petición en curso.
  - `MENSAJE_SIN_MICROFONO = "No pude usar el micrófono. Revisa que esté conectado y que PipeWire funcione."`
  - `limpiarTranscripcion`: quita espacios y marcas `[...]`/`(...)` (p. ej. `[Música]`); vacío o solo puntuación →
    null; si lo que queda (en minúsculas, sin tildes ni puntuación) es una de las alucinaciones conocidas → null:
    «gracias por ver el video», «gracias por ver», «suscribete», «subtitulos realizados por la comunidad de amaraorg»,
    «gracias», «musica», «adios».

- [ ] **Step 1: Tests que fallan**
  - `transcribeLaFrase`: micrófono falso que da 0,3 s de ceros + 1 s de seno + 2 s de ceros; MockWebServer responde
    `{"text":" Sube el volumen."}` → `Texto("Sube el volumen.")`; el cuerpo recibido contiene `name="language"` y `es`.
  - `alucinacionesSonSilencio`: respuestas `" Gracias por ver el video."`, `"[Música]"`, `" Subtítulos realizados por
    la comunidad de Amara.org"`, `"  "` → `Silencio`.
  - `nadieHablaEsSilencio`: micrófono de ceros, `escuchar(500)` → `Silencio` y el servidor no recibió `/inference`.
  - `sinMicrofonoDiceQuePasa`: `Microfono { null }` → `Error` con el texto de `MENSAJE_SIN_MICROFONO`.
  - `cancelarCierraElMicrofono`: `cancelar()` durante `escuchar` → el `CanalAudio` falso quedó cerrado.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*OidoWhisperTest'` — Expected: FAIL (no compila).
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "PC: oído con whisper.cpp"`

### Task 5: Voz con Piper y tono

**Files:**
- Create: `pc/.../voz/VozPiper.kt`, `pc/.../voz/Tono.kt`; Test: `pc/src/test/.../voz/VozPiperTest.kt`,
  `pc/src/test/.../voz/TonoTest.kt`

**Interfaces:**
- Consumes: `Voz` (núcleo: `decir`, `esperarFin`, `callar`, `velocidad`).
- Produces:
  - `fun interface Locutor { suspend fun hablar(texto: String, velocidad: Float) }` — debe terminar al acabar el audio
    y parar (matando sus procesos) si se cancela la corrutina.
  - `class VozEnCola(locutor: Locutor, alcance: CoroutineScope) : Voz` — frases en orden, una a la vez;
    `callar()` vacía la cola y cancela la que suena; `esperarFin()` vuelve cuando no queda nada; `velocidad = 1f`.
  - `class LocutorPiper(piper: File, voz: File) : Locutor` — `piper --model <voz> --output_raw --length_scale <1/velocidad>`
    con el texto por stdin, su stdout copiado a `pw-play --rate 22050 --channels 1 --format s16 -`; al cancelar,
    `destroyForcibly` de los dos. El stderr de piper a `Rutas.datos/piper.log`.
  - `fun tono(hz: Int = 880, ms: Int = 150, muestreo: Int = 22_050): ShortArray` (seno con subida y bajada de 10 ms) y
    `suspend fun sonarTono(muestras: ShortArray)` vía `pw-play` (fallo silencioso: el tono no es vital).
- [ ] **Step 1: Tests que fallan**
  - `VozPiperTest.hablaEnOrden`: locutor falso que anota textos y tarda 50 ms → `decir("Uno.")`, `decir("Dos.")`,
    `esperarFin()` → anotó `["Uno.", "Dos."]`.
  - `VozPiperTest.callarCortaLaFraseEnCurso`: locutor que espera para siempre; `decir("Larga.")`, `decir("Otra.")`,
    `callar()` → la corrutina de «Larga.» quedó cancelada, «Otra.» nunca se habló, `esperarFin()` vuelve en < 1 s.
  - `VozPiperTest.locutorRealSeMataAlCancelar` (sin Piper): un script temporal `#!/bin/sh\nsleep 30` hace de «piper»
    → cancelar la corrutina de `hablar` y comprobar con `ProcessHandle.current().descendants()` que no queda ningún
    proceso hijo vivo.
  - `TonoTest.duracionYSinChasquido`: `tono()` tiene 3307 muestras; la primera y la última valen 0 (± 50).
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*VozPiperTest' --tests '*TonoTest'` — Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "PC: voz con Piper"`

### Task 6: Detector «Fénix, despierta» con Vosk

**Files:**
- Modify: `gradle/libs.versions.toml` (`vosk-jvm = { group = "com.alphacephei", name = "vosk", version = "0.3.45" }`),
  `pc/build.gradle.kts`.
- Create: `pc/.../voz/DetectorPc.kt`; Test: `pc/src/test/.../voz/DetectorPcTest.kt`

**Interfaces:**
- Consumes: `DetectorFrase`, `AceptadorFrase`, `FRASE`, `GRAMATICA`, `Sensibilidad`, `PuertaSonido`, `clasificarLectura`,
  `esperaReintento` (núcleo); `Microfono`.
- Produces:
  - `interface Reconocedor : AutoCloseable { fun aceptar(t: ShortArray): Boolean; fun resultado(): String;
    fun resultadoFinal(): String; fun reiniciar() }` y `fun interface FabricaReconocedor { fun crear(): Reconocedor? }`.
  - `class FabricaVosk(carpeta: File) : FabricaReconocedor` — carga `org.vosk.Model` una vez (perezoso), crea
    `Recognizer(modelo, 16000f, GRAMATICA)` con `setWords(true)`; `LibVosk.setLogLevel(LogLevel.WARNINGS)`.
  - `class DetectorPc(microfono: Microfono, fabrica: FabricaReconocedor, sensibilidad: () -> Sensibilidad,
    alcance: CoroutineScope, espera: (Int) -> Long = ::esperaReintento) : DetectorFrase` — mismo bucle que
    `DetectorVosk` del celular (puerta → reconocedor → aceptador; al cerrarse la puerta, `resultadoFinal` y
    `reiniciar`); al detectar **cierra el micrófono antes de emitir**; micrófono o modelo que fallan → reintento con
    `espera(intento)`.
- [ ] **Step 1: Tests que fallan** (micrófono y reconocedor falsos)
  - `detectaYSueltaElMicrofono`: reconocedor que a la 3.ª voz devuelve `{"result":[{"word":"fénix","conf":1.0},{"word":"despierta","conf":1.0}]}`
    → `detecciones` emite una vez y el canal ya estaba cerrado al emitir.
  - `confianzaBajaNoDetecta`: mismas palabras con `conf` 0,5 y `Sensibilidad.MEDIA` → no emite.
  - `microfonoQueFallaReintenta`: `Microfono { null }` y `espera = { 10L }` → tras 100 ms se pidió abrir ≥ 3 veces y no
    hubo excepción.
  - `pararSueltaElMicrofono`: `empezar()`, `parar()` → canal cerrado.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*DetectorPcTest'` — Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Run** — Expected: PASS. Además, si hay modelo Vosk en el contenedor, una prueba manual: frase
  «fénix despierta» con `espeak-ng -v es` → `sox` a 16 kHz → `FabricaVosk` acepta (no es test del repo).
- [ ] **Step 5: Commit** — `git commit -m "PC: detector «Fénix, despierta» con Vosk"`

### Task 7: Atajo de teclado (buzón + atajo de GNOME)

**Files:**
- Create: `pc/.../sistema/Buzon.kt`, `pc/.../sistema/AtajoGnome.kt`; Test: `BuzonTest.kt`, `AtajoGnomeTest.kt`

**Interfaces:**
- Consumes: `Comandos`, `ComandosFalsos` (tests).
- Produces:
  - `class Buzon(carpeta: File, alcance: CoroutineScope)` con `val ordenes: Flow<String>` — al crearse borra órdenes
    viejas; vigila la carpeta con `WatchService` (crear/modificar); cada archivo que aparece (`hablar`) se emite por su
    nombre y se borra; `cerrar()`.
  - `const val RUTA_ATAJO = "/org/gnome/settings-daemon/plugins/media-keys/custom-keybindings/fenix/"`
  - `fun agregarRuta(lista: String, ruta: String): String` — entiende la salida de `gsettings get` (`@as []`,
    `['/a/']`, `['/a/', '/b/']`) y devuelve la lista con `ruta` al final, sin duplicarla.
  - `suspend fun crearAtajo(comandos: Comandos): Boolean` — `gsettings get … custom-keybindings`, `set` con
    `agregarRuta`, y `set org.gnome.settings-daemon.plugins.media-keys.custom-keybinding:<RUTA_ATAJO>` `name`,
    `command`, `binding` (`<Super>f`); false si algún comando falla.
- [ ] **Step 1: Tests que fallan**
  - `BuzonTest.tocarElArchivoEmiteLaOrden`: `File(carpeta, "hablar").createNewFile()` → `ordenes` emite `"hablar"` en
    < 3 s y el archivo ya no existe.
  - `BuzonTest.ordenViejaSeIgnora`: el archivo existe antes de crear el `Buzon` → no se emite y se borró.
  - `AtajoGnomeTest.agregarRuta`: `@as []` → `['…/fenix/']`; `['/a/']` → `['/a/', '…/fenix/']`; ya presente → igual.
  - `AtajoGnomeTest.creaElAtajo`: con `ComandosFalsos` que responden `ok("@as []")` al `get` y `ok()` a los `set` →
    true y se llamó `set … binding '<Super>f'` y el comando del buzón de Global Constraints.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*BuzonTest' --tests '*AtajoGnomeTest'` — Expected: FAIL.
- [ ] **Step 3: Implementar.**
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "PC: atajo de teclado para hablar"`

### Task 8: Instalador de la voz y qué está instalado

**Files:**
- Create: `pc/instalar-voz.fish`, `pc/.../voz/EstadoVoz.kt`; Test: `pc/src/test/.../voz/EstadoVozTest.kt`

**Interfaces:**
- Consumes: `Rutas` (Task 3), `ModeloVosk.listo`.
- Produces: `data class EstadoVoz(oido: Boolean, voz: Boolean, frase: Boolean)` (`oido` = whisper-server y modelo;
  `voz` = `piper/piper` y la voz con su `.json`; `frase` = Vosk listo) con `fun revisarVoz(carpeta: File): EstadoVoz`,
  `val falta: String?` (null si todo está),
  `const val MENSAJE_SIN_VOZ = "Me falta la voz. En una terminal corre: fish ~/f-nix/pc/instalar-voz.fish"` y
  `object OidoSinVoz : Oido` (siempre `Error(MENSAJE_SIN_VOZ)`).
- [ ] **Step 1: Tests que fallan** — `EstadoVozTest`: carpeta vacía → todo false y `falta` = `MENSAJE_SIN_VOZ`;
  con los archivos falsos creados (y `vosk/.listo` + `vosk/m/am/final.mdl`) → todo true y `falta` null; solo falta la
  voz de Piper → `oido` y `frase` true, `voz` false; `sinVozDiceComoInstalar`: `OidoSinVoz.escuchar(1000)` →
  `Error(MENSAJE_SIN_VOZ)`.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*EstadoVozTest'` — Expected: FAIL.
- [ ] **Step 3: Implementar** `EstadoVoz` y el script. El script, como `instalar-llama.fish`, en 4 pasos con mensajes:
  1. `sudo pacman -S --needed cmake gcc make vulkan-headers vulkan-icd-loader shaderc spirv-headers pipewire libarchive`;
  2. `git clone --depth 1 --branch v1.9.6 https://github.com/ggml-org/whisper.cpp ~/.cache/fenix/whisper.cpp` (si no
     está), `cmake -DCMAKE_BUILD_TYPE=Release -DGGML_VULKAN=ON -DBUILD_SHARED_LIBS=OFF -DWHISPER_BUILD_EXAMPLES=OFF
     -DWHISPER_BUILD_SERVER=ON -DWHISPER_BUILD_TESTS=OFF`, `--target whisper-server -j6`, copiar a `Rutas.voz`;
  3. descargas con `curl -L --fail -C - -o` y `sha256sum -c` (función fish `bajar url archivo sha`), saltando lo que ya
     está con el sha bueno; Piper con `bsdtar -xf` dentro de `voz/`; Vosk con `bsdtar -xf` en `voz/vosk/` + `touch
     voz/vosk/.listo`;
  4. «Listo. Cierra Fénix (⚙ → Cerrar Fénix) y vuelve a abrirlo.»
  Cada paso que falla dice «Copia el error y pásamelo.» y sale con 1.
- [ ] **Step 4: Run** el test (PASS) y, en el contenedor, `fish pc/instalar-voz.fish` sin `sudo` (paso 1 con
  `FENIX_SIN_PACMAN=1` que lo salta) hasta el final. Expected: «Listo.», los archivos en `~/.local/share/fenix/voz/`
  y `revisarVoz` todo true.
- [ ] **Step 5: Commit** — `git commit -m "PC: instalador de la voz"`

### Task 9: Conectar la voz (control de escucha, globo, ajustes, guía)

**Files:**
- Create: `pc/.../voz/ControlEscucha.kt`; Test: `ControlEscuchaTest.kt`, `pc/src/test/.../VozIntegracionTest.kt`
- Modify: `ajustes/AjustesPc.kt` (+ `escucharFrase: Boolean = true`, `sensibilidad: Sensibilidad = MEDIA`,
  `responderEnVoz: Boolean = true`; un ajustes.json viejo sin esos campos carga con los valores por defecto),
  `ventanas/Globo.kt` (botón 🎤 junto a enviar; mientras `EstadoChat.escuchando` el botón se ve encendido),
  `ventanas/PantallaAjustes.kt` (los tres ajustes + botón «Crear atajo Super+F» que muestra el resultado + estado de
  la voz con `falta`), `Main.kt`, `pc/LEEME.md`.

**Interfaces:**
- Consumes: todo lo anterior; `Conversador` (`ocupado`, `activadoPorVoz`, `inicioRapido`, `microfono`), `debeEscuchar`.
- Produces: `class ControlEscucha(detector: DetectorFrase, ajustes: StateFlow<AjustesPc>, voskListo: () -> Boolean,
  ocupado: StateFlow<Boolean>, alcance: CoroutineScope, alDespertar: suspend () -> Unit)` — combina ajustes y
  `ocupado` en `Situacion(interruptor = escucharFrase, modeloListo = voskListo(), enLlamada = false, conversando =
  ocupado)`; si `debeEscuchar` → `detector.empezar()`, si no → `parar()`; cada detección → `alDespertar()` (que en
  Main es: `sonarTono(tono())`, abrir el globo, `conversador.activadoPorVoz()`); al terminar la conversación, el
  detector vuelve solo.
- Main: `Oido` = `OidoWhisper` si `estado.oido`, si no `OidoSinVoz`; `Voz` =
  `VozEnCola(LocutorPiper)` si `estado.voz` y `responderEnVoz`, si no `VozMuda`; `segundosConversacion = { 7 }`
  (como el celular); `Buzon(Rutas.buzon)`: `"hablar"` → abrir globo y `conversador.inicioRapido()` (o
  `microfono()` si ya está ocupado, que lo corta); whisper-server con `matarHuerfano(Rutas.pidWhisper,
  "whisper-server")` al arrancar y `liberar()` en `salir()`.
- [ ] **Step 1: Tests que fallan**
  - `ControlEscuchaTest.detectorParaMientrasConversa`: detector falso; `ocupado` true → `parar` llamado y no está
    escuchando; `ocupado` false → `empezar` de nuevo.
  - `ControlEscuchaTest.apagadoEnAjustesNoEscucha`: `escucharFrase = false` → nunca `empezar`.
  - `ControlEscuchaTest.despertarLlamaAlDespertar`: el detector emite → `alDespertar` corre una vez.
  - `ControlEscuchaTest.sinVoskNoEscucha`: `voskListo = { false }` → nunca `empezar`.
  - `AjustesPcTest.ajustesViejosCarganConVoz`: `{"nombre":"Juan","ciudad":"Cali","arrancarConSesion":false}` →
    `escucharFrase` true, `sensibilidad` MEDIA, `responderEnVoz` true.
  - `VozIntegracionTest` (se salta sin `FENIX_WHISPER`, `FENIX_WHISPER_MODELO`, `FENIX_PIPER`, `FENIX_VOZ`): Piper
    dice «sube el volumen» → se re-muestrea a 16 kHz (promedio simple) → `grabarFrase` sobre esas muestras + silencio
    → whisper-server real → la transcripción contiene «volumen»; mide y escribe el tiempo de cada parte.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*ControlEscuchaTest' --tests '*AjustesPcTest'` — Expected: FAIL.
- [ ] **Step 3: Implementar** y conectar en Main/Globo/Ajustes.
- [ ] **Step 4: Run** todo: `./gradlew :pc:test :nucleo:test :app:testDebugUnitTest` (Expected: 0 failures) y la
  integración con whisper/Piper en CPU en el contenedor. Smoke en Xvfb: el botón 🎤 sin voz instalada muestra
  `MENSAJE_SIN_VOZ`; con voz instalada y un micrófono falso (`pw-record` no existe aquí) el globo dice el error del
  micrófono sin caerse; los ajustes nuevos se guardan.
- [ ] **Step 5: Guía** — `pc/LEEME.md` sección «Etapa 2 · Voz»: `fish ~/f-nix/pc/instalar-voz.fish`; lista de
  pruebas con lo esperado: 🎤 y preguntar; «Fénix, despierta» con la música sonando y sin ella; atajo (⚙ → «Crear
  atajo Super+F», luego Super+F); hablarle mientras responde (se calla); 10 min de TV o música sin que se active sola
  (contar falsas activaciones); `nvidia-smi` con todo cargado (< 8 GB); qué hacer si no oye (sensibilidad).
- [ ] **Step 6: Commit** — `git commit -m "PC: conversación por voz"`
