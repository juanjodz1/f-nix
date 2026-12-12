# Fénix PC en cuatro idiomas — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fénix PC detecta si Juan le habla en español, italiano, francés o inglés y responde en ese idioma (modelo, frases fijas, atajos, «sí» y voz), sin cambiar nada en Android.

**Architecture:** Un `IdiomaActual` compartido (en `:nucleo`) con los idiomas aceptados: Android usa el de por defecto (solo español) y el PC uno con los cuatro. El Conversador lo actualiza con el idioma que trae Whisper (o un detector por palabras para texto escrito). Asistente, herramientas y voz lo leen: frases fijas con `idioma.t(es, it, fr, en)`, atajos con `atajoEn(texto, idiomas)` que informa en qué idioma coincidió, y una voz de Piper por idioma.

**Tech Stack:** Kotlin, Compose Desktop, kotlinx.serialization, OkHttp + mockwebserver (pruebas), whisper.cpp server v1.9.6, Piper, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-12-fenix-pc-idiomas-design.md`

## Global Constraints

- Android no cambia de comportamiento: todo parámetro nuevo en `:nucleo` tiene valor por defecto que deja «solo español», y las pruebas de `:nucleo` que ya existen pasan sin tocar sus valores esperados (salvo la regla de idioma del prompt, sección 3 del spec).
- Las descripciones, parámetros y ejemplos de herramientas que lee el modelo siguen en español. El prompt de sistema no crece más de ~100 caracteres.
- El idioma del turno va en el mensaje del usuario (`[fecha] [responde en inglés] texto`), nunca en el prompt de sistema. El historial guarda el texto sin esa marca.
- Regla de prompt exacta: `- El texto va en el idioma que indica el mensaje del usuario (en español si no indica ninguno), breve y natural (se lee en voz alta): una o dos frases, sin listas, emojis ni formato.`
- Traducciones breves, naturales y con tuteo (inglés «you», francés «tu», italiano «tu»).
- Voces (huggingface.co/rhasspy/piper-voices, v1.0.0), con SHA-256:
  - `it/it_IT/paola/medium/it_IT-paola-medium.onnx` `6fc918b5a0ea6137382833dddfa567bffbe6a5060c02043c87192ee59c04210c`; `.onnx.json` `aea19c0a7fce29fbc359b93f10e7902854401e4c95ae2ea328ae516b15d296cf` (22050 Hz)
  - `fr/fr_FR/tom/medium/fr_FR-tom-medium.onnx` `bf65074ccdeeeeaa832e75edb1c0a513c01c9a972bdf085ff8a6e71ea234fd41`; `.onnx.json` `2f7f885ad5a0aad802e3cc24e4f57239febdcb142b4876de5d238094674361cc` (**44100 Hz**)
  - `en/en_US/ryan/high/en_US-ryan-high.onnx` `b3990d7606e183ec8dbfba70a4607074f162de1a0c412e0180d1ff60bb154eca`; `.onnx.json` `c6d3b98f08315cb4bebf0d49d50fc4ff491b503c64b940cd3d5ca28543b48011` (22050 Hz)
- whisper.cpp v1.9.6 `verbose_json`: el campo `"language"` trae el nombre completo en inglés y minúsculas (`spanish`, `italian`, `french`, `english`). Pedir `no_language_probabilities=true` (las probabilidades cuestan una segunda detección).
- Commits con el trailer de la sesión; push a `claude/jarvis-movil` y `main` con reintentos.

## Review Focus

1. Whisper devuelve `"language": "unknown"`, un código corto o nada → se trata como «no detectado»: se queda el idioma actual y no se rompe (Task 4: `idiomaRaroSeQuedaElActual`).
2. La voz francesa es de 44100 Hz: `pw-play` tiene que sonar a 44100 con esa voz, o se oye lenta y grave (Task 5: `vozFrancesaSuenaA44100`).
3. Una respuesta ya encolada no cambia de voz si el idioma cambia a mitad (Task 5: `fraseEncoladaGuardaSuIdioma`).
4. Texto escrito en español con nombres en inglés («abre visual studio code», «pon the beatles») no cambia el idioma (Task 1: `nombresEnInglesNoCambianElIdioma`).
5. «no», «non», «no thanks», «oui mais non» en los 10 s del «sí» cancelan (Task 1: `noEnOtrosIdiomasNoConfirma`).

---

### Task 1: Núcleo — idioma, reglas, «sí» y atajos multilingües

**Files:**
- Create: `nucleo/src/main/kotlin/com/fenixasistente/app/idioma/Idioma.kt`, `.../idioma/ReglaIdioma.kt`, `.../idioma/DetectorTexto.kt`, `.../idioma/Atajos.kt`
- Modify: `nucleo/.../herramientas/Herramienta.kt`, `nucleo/.../herramientas/Confirmacion.kt`, `nucleo/.../voz/Oido.kt`
- Test: `nucleo/src/test/kotlin/com/fenixasistente/app/idioma/IdiomaTest.kt`, `.../idioma/DetectorTextoTest.kt`, `nucleo/src/test/.../herramientas/ConfirmacionTest.kt` (crear si no existe; si existe, ampliar)

**Interfaces:**
- Produces:
  - `enum class Idioma(val codigo: String, val nombre: String, val whisper: String, val locale: Locale)`: `ES("es","español","spanish", es-CO)`, `IT("it","italiano","italian", it-IT)`, `FR("fr","francés","french", fr-FR)`, `EN("en","inglés","english", en-US)`. El orden del enum es el orden de preferencia.
  - `fun Idioma.elegir(es: String, it: String, fr: String, en: String): String`
  - `class IdiomaActual(val aceptados: Set<Idioma> = setOf(Idioma.ES))` con `@Volatile var valor: Idioma = Idioma.ES`, `val multilingue: Boolean` (aceptados > 1) y `fun t(es: String, it: String, fr: String, en: String) = valor.elegir(...)`.
  - `object ReglaIdioma { fun deTurno(actual: Idioma, detectado: Idioma?, texto: String, aceptados: Set<Idioma>): Idioma }`
  - `object DetectorTexto { fun detectar(texto: String, aceptados: Set<Idioma>): Idioma? }`
  - `data class Atajo(val args: JsonObject, val idiomas: Set<Idioma>)` y en `Herramienta`: `fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? = atajo(texto)?.let { Atajo(it, setOf(Idioma.ES)) }`
  - `fun <T : Any> coincidir(texto: String, idiomas: Set<Idioma>, porIdioma: Map<Idioma, (String) -> T?>): Pair<T, Set<Idioma>>?`: prueba cada idioma de `idiomas` que tenga entrada y devuelve el valor del primero que coincide (en el orden del enum) junto con **todos** los que coincidieron.
  - `Confirmaciones.esSiClaro(texto: String, aceptados: Set<Idioma> = setOf(Idioma.ES)): Boolean` y `Confirmaciones.numeroEnVoz(numero: String, idioma: Idioma = Idioma.ES): String`
  - `ResultadoOido.Texto(val texto: String, val idioma: Idioma? = null)`

- [ ] **Step 1: Escribir las pruebas que fallan**

`IdiomaTest`:
- `elegirDevuelveElDeCadaIdioma`: `Idioma.FR.elegir("a","b","c","d") == "c"`, y lo mismo para los otros tres.
- `idiomaActualPorDefectoEsSoloEspanol`: `IdiomaActual().aceptados == setOf(ES)`, `multilingue == false`, `valor == ES`.
- `reglaCambiaConFraseLarga`: `deTurno(ES, EN, "turn on the lights please", todos) == EN`.
- `reglaNoCambiaConFraseCorta`: `deTurno(FR, ES, "ok", todos) == FR` y `deTurno(FR, EN, "yes thanks", todos) == FR` (2 palabras).
- `reglaNoCambiaSiNoHayDetectado`: `deTurno(IT, null, "una frase bastante larga", todos) == IT`.
- `reglaNoCambiaAIdiomaNoAceptado`: `deTurno(ES, EN, "turn on the lights", setOf(ES)) == ES`.
- `coincidirDevuelveTodosLosIdiomas`: con `ES → { if (it == "pausa") 1 else null }` e `IT → { if (it == "pausa") 2 else null }`, `coincidir("pausa", todos, m) == (1 to setOf(ES, IT))`; con `idiomas = setOf(IT)` da `2 to setOf(IT)`; sin coincidencia da `null`.
- `atajoEnPorDefectoEsEspanol`: una `Herramienta` falsa cuyo `atajo("x")` devuelve `{}` → `atajoEn("x", todos) == Atajo({}, setOf(ES))`.

`DetectorTextoTest`:
- `detectaCadaIdioma`: «what is the weather like in paris today» → EN; «quel temps fait il à paris aujourd'hui» → FR; «che tempo fa oggi a roma» → IT; «qué tiempo hace hoy en la ciudad» → ES.
- `fraseCortaNoDecide`: «hello there» → null.
- `nombresEnInglesNoCambianElIdioma`: «abre visual studio code» → null o ES; «pon the beatles en la sala» → ES.
- `soloEntreAceptados`: «what is the weather like today» con `aceptados = setOf(ES)` → null.

`ConfirmacionTest`:
- `siEnCuatroIdiomas`: con `todos`, son sí: «Yes.», «yes please», «go ahead», «Oui !», «d'accord», «oui, vas-y», «sì», «certo», «confermo», «sí, dale».
- `siDeOtrosIdiomasNoCuentaEnAndroid`: `esSiClaro("yes")` (sin aceptados) es false; `esSiClaro("fallo")` y `esSiClaro("vai")` son false.
- `noEnOtrosIdiomasNoConfirma`: con `todos`, no son sí: «no», «non», «no thanks», «oui mais non», «yes but wait», «sì ma no», «nope».
- `numeroEnVozPorIdioma`: `numeroEnVoz("+57 3")` == «más 5 7 3» (igual que hoy); con EN «plus 5 7 3»; FR «plus 5 7 3»; IT «più 5 7 3».

Listas de «sí» (ya normalizadas: sin tildes, sin signos, espacios simples):
- en: `yes`, `yeah`, `yes please`, `yes do it`, `do it`, `go ahead`, `sure`, `confirm`, `i confirm`
- fr: `oui`, `oui vas y`, `vas y`, `d accord`, `je confirme`, `oui s il te plait`, `ouais`
- it: `si`, `certo`, `vai`, `fallo`, `confermo`, `si grazie`, `si fallo`

Detector: para cada idioma aceptado, cuenta palabras de una lista corta de palabras funcionales (artículos, preposiciones, pronombres, verbos auxiliares; p. ej. EN `the, is, are, what, you, and, of, to, in, it, my, please, how`; FR `le, la, les, est, que, quel, tu, je, et, de, des, il, fait, aujourd'hui`; IT `il, che, è, sono, non, di, oggi, fa, mi, per, gli, della`; ES `el, la, que, es, de, en, por, hoy, mi, los, las, qué, hace`). Decide solo con ≥3 palabras en la frase y si el primero supera al segundo por 2 o más; si no, `null`.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :nucleo:test --tests '*IdiomaTest' --tests '*DetectorTextoTest' --tests '*ConfirmacionTest' -q`
Expected: no compila (faltan `Idioma`, `ReglaIdioma`…).

- [ ] **Step 3: Implementar las interfaces de arriba**

`Herramienta.atajo(texto)` se queda como está (Android y las pruebas actuales lo usan).

- [ ] **Step 4: Correr de nuevo y la suite del núcleo**

Run: `./gradlew :nucleo:test -q`
Expected: todo verde, incluidas las pruebas viejas.

- [ ] **Step 5: Commit** — `feat(nucleo): idioma actual, regla de idioma, detector de texto y «sí» en cuatro idiomas`

---

### Task 2: Asistente y Conversador siguen el idioma

**Files:**
- Modify: `nucleo/.../asistente/Asistente.kt`, `nucleo/.../conversacion/Conversador.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`
- Test: `nucleo/src/test/.../asistente/AsistenteTest.kt` (ampliar), `nucleo/src/test/.../conversacion/ConversadorTest.kt` (ampliar)

**Interfaces:**
- Consumes: Task 1 entera.
- Produces:
  - `Asistente(..., idioma: IdiomaActual = IdiomaActual())`
  - `Conversador(..., idioma: IdiomaActual = IdiomaActual())` y `fun mostrar(texto: String)` (agrega una línea de Fénix al chat **sin** decirla; la usa Task 5).
  - En Main: `val idioma = IdiomaActual(Idioma.entries.toSet())`, compartido con Asistente y Conversador (y en las tareas siguientes con herramientas, oído y voz).

- [ ] **Step 1: Escribir las pruebas que fallan**

`AsistenteTest`:
- `marcaDeIdiomaEnElMensaje`: con `IdiomaActual(todos).apply { valor = FR }`, el último turno de usuario que recibe el motor falso empieza `[` y contiene `] [responde en francés] ` antes del texto.
- `sinMarcaEnAndroid`: con el `IdiomaActual()` por defecto no aparece `[responde en`.
- `historialSinMarca`: después de un turno en FR, el turno de usuario guardado en el historial (lo que se manda en el turno siguiente) es el texto tal cual.
- `promptConReglaDeIdioma`: el prompt de sistema contiene la regla exacta de Global Constraints y ya no contiene `El texto va en español`.
- `atajoEnOtroIdiomaCambiaElIdioma`: con una herramienta falsa cuyo `atajoEn` devuelve `Atajo({}, setOf(EN))` y `valor = ES` → después del turno `valor == EN`.
- `atajoQueCoincideTambienEnElActualNoCambia`: `Atajo({}, setOf(ES, IT))` con `valor = IT` → sigue IT; con `valor = FR` → pasa a ES (el primero en el orden del enum).
- `frasesFijasTraducidas`: con `valor = EN` y sin internet, una herramienta `necesitaInternet` → el fragmento dicho es la versión inglesa de «No tengo internet para eso.» (la elige quien implementa; la prueba usa ese texto exacto). Igual para «No entendí bien, ¿me lo repites?» con una decisión inválida.

`ConversadorTest`:
- `vozCambiaElIdioma`: el oído falso devuelve `Texto("what time is it now", EN)` → antes de llamar a `responder`, `idioma.valor == EN`.
- `vozCortaNoCambia`: `valor = FR`, oído devuelve `Texto("ok", EN)` → sigue FR.
- `textoEscritoDetectaIdioma`: `enviarTexto("what is the weather like today")` → `valor == EN`.
- `confirmacionAceptaYesYNoCambiaIdioma`: `valor = FR`, la herramienta pide confirmación, el oído devuelve `Texto("yes please", EN)` → se ejecuta la acción y `valor` sigue FR.
- `canceladoEnElIdioma`: `valor = IT`, el oído devuelve `Texto("no", IT)` → se dice la versión italiana de «Cancelado.».
- `androidNoAceptaYes`: con `IdiomaActual()` por defecto, `Texto("yes")` → «Cancelado.».
- `mostrarNoHabla`: `mostrar("x")` agrega el mensaje al chat y la voz falsa no recibe nada.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :nucleo:test --tests '*AsistenteTest' --tests '*ConversadorTest' -q`
Expected: FAIL / no compila por los parámetros nuevos.

- [ ] **Step 3: Implementar**

- Asistente: el atajo se busca **antes** de armar `base`, con `h.atajoEn(texto, idioma.aceptados)`. Si `idioma.valor !in atajo.idiomas`, se pasa a `atajo.idiomas.first()` (en el orden del enum). Luego se arma `base` con la marca `[responde en ${idioma.valor.nombre}]` solo si `idioma.multilingue`. Todas las frases fijas pasan por `idioma.t(...)`: «No tengo internet para eso.», «No entendí bien, ¿me lo repites?», «Tuve un problema: …», el «el modelo no está listo» de respaldo, y el turno de herramienta «Pendiente de confirmación: …» (este último lo lee el modelo: se queda en español).
- Conversador: `conversar` aplica `ReglaIdioma.deTurno` cuando `multilingue`. `enviarTexto` usa `DetectorTexto` cuando `multilingue`. `pedirConfirmacion` usa `esSiClaro(r.texto, idioma.aceptados)` y no toca `valor`. Pasan por `idioma.t`: «Cancelado.», «No pude hacerlo: …» y el estado «¿confirmas?» (los otros estados de la ventana se quedan en español).
- Main: crear el `IdiomaActual` compartido y pasarlo a los dos.

- [ ] **Step 4: Correr las suites**

Run: `./gradlew :nucleo:test :pc:test -q`
Expected: todo verde.

- [ ] **Step 5: Commit** — `feat: el asistente y la conversación siguen el idioma de Juan`

---

### Task 3: Herramientas del núcleo en cuatro idiomas

**Files:**
- Modify: `nucleo/.../herramientas/Notas.kt`, `Memoria.kt`, `RecordatoriosNucleo.kt`, `Red.kt`, `Calculadora.kt`, `Coincidencia.kt` (`atajoAbrirApp`)
- Test: `NotasTest.kt`, `RedTest.kt`, `CalculadoraTest.kt` (ampliar); crear `MemoriaIdiomasTest.kt`, `RecordatoriosIdiomasTest.kt`, `CoincidenciaIdiomasTest.kt`, `SinFrasesSueltasNucleoTest.kt`

**Interfaces:**
- Consumes: `IdiomaActual`, `coincidir`, `Atajo`, `Idioma.locale`.
- Produces: cada herramienta del núcleo acepta `idioma: IdiomaActual = IdiomaActual()` como **último** parámetro del constructor y sobrescribe `atajoEn`. `atajo(texto)` sigue devolviendo lo mismo que hoy (español). Las funciones sueltas de atajo ganan una versión por idioma (p. ej. `atajoAnotar(t, idioma = ES)`), para que las use `coincidir`. `atajoAbrirApp(t: String, idioma: Idioma = Idioma.ES): String?`.

- [ ] **Step 1: Escribir las pruebas que fallan**

Para **cada** atajo del núcleo (anotar, leer notas, borrar nota, recuerda que, qué sabes de, ver recordatorios, clima, noticias, abrir app):
- `<atajo>EnCuatroIdiomas`: al menos dos frases por idioma que sí toma, comparando los argumentos (p. ej. anotar: «take a note buy milk» → `texto="buy milk"`, «note que je dois appeler maman» → «je dois appeler maman», «annota comprare il pane» → «comprare il pane»; abrir app: «open firefox», «ouvre firefox», «apri firefox» → «firefox»). `atajoEn` devuelve el idioma correcto en `idiomas`.
- `<atajo>NoRobaFrasesNormales`: dos frases por idioma que no debe tomar (preguntas con «?», frases que mencionan la palabra pero no son la orden, p. ej. «I wrote a note yesterday», «la note était bonne», «what's the weather in my game»).
- `<atajo>AndroidSoloEspanol`: con `IdiomaActual()` por defecto, `atajoEn("take a note buy milk", setOf(ES)) == null`.

Para cada herramienta, frases dichas en EN con texto exacto (y al menos una en IT y otra en FR): resultados `Ok`, errores fijos, `resumen`/`lectura` de confirmaciones.
- Recordatorios: la hora y la fecha dichas usan `idioma.valor.locale` (p. ej. EN «tomorrow at 3:17 PM», FR «demain à 15 h 17», IT «domani alle 15:17»; quien implementa fija el formato exacto en la prueba).
- Calculadora: el separador decimal sigue el idioma (EN `2.5`, ES/IT/FR `2,5`).
- `SinFrasesSueltasNucleoTest`: lee los `.kt` de `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/` y falla si alguno tiene `Ok("`, `Error("` o `AccionPendiente("` seguidos de una cadena literal. Un literal que no se dice (nombres, JSON) se escribe de otra forma o va en una lista de excepciones explícita dentro de la prueba. También falla si un `override fun aviso` devuelve una cadena literal.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :nucleo:test -q`
Expected: las pruebas nuevas FAIL (o no compila), y las viejas siguen verdes.

- [ ] **Step 3: Implementar**

Herramienta por herramienta: frases con `idioma.t(...)` y atajos por idioma combinados con `coincidir`. Las regex en italiano, francés e inglés siguen el estilo de las españolas (frase entera, minúsculas, sin tildes vía `simplificar`, `?` = no es orden).

- [ ] **Step 4: Correr la suite del núcleo**

Run: `./gradlew :nucleo:test -q`
Expected: todo verde.

- [ ] **Step 5: Pasar el idioma compartido a estas herramientas en `pc/.../Main.kt` y correr `./gradlew :pc:test -q`** → verde.

- [ ] **Step 6: Commit** — `feat(nucleo): notas, memoria, recordatorios, clima, noticias y calculadora en cuatro idiomas`

---

### Task 4: Oído — Whisper detecta el idioma

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/voz/OidoWhisper.kt`, `pc/.../Main.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/voz/OidoWhisperTest.kt` (ampliar, con mockwebserver como hoy)

**Interfaces:**
- Consumes: `IdiomaActual`, `Idioma.whisper`, `ResultadoOido.Texto(texto, idioma)`.
- Produces: `OidoWhisper(..., idioma: IdiomaActual = IdiomaActual())` y `fun idiomaDeWhisper(nombre: String?): Idioma?` (compara con `Idioma.whisper`; también acepta el código corto).

- [ ] **Step 1: Escribir las pruebas que fallan**

- `idiomaDeWhisperReconoceNombres`: `"english"` → EN, `"French"` → FR, `"it"` → IT, `"unknown"` → null, `null` → null, `"portuguese"` → null.
- `multilingueMandaAutoYVerbose`: con `IdiomaActual(todos)`, la petición que recibe el servidor falso lleva `language=auto`, `response_format=verbose_json` y `no_language_probabilities=true`. Con la respuesta `{"text":" Hello there friend","language":"english"}` se obtiene `Texto("Hello there friend", EN)`.
- `idiomaFueraDeLosCuatroVuelveATranscribir`: la primera respuesta trae `"language":"portuguese"`, la segunda `{"text":" hola qué tal"}`. La segunda petición lleva `language=es` (el valor actual) y el resultado es `Texto("hola qué tal", ES)`. Fueron exactamente 2 peticiones.
- `idiomaRaroSeQuedaElActual`: con `valor = FR`, `"language":"unknown"` → segunda pasada con `language=fr` → `Texto(…, FR)`.
- `androidYMonolingueSiguenIgual`: con `IdiomaActual()` por defecto la petición lleva `language=es` y `response_format=json`, como hoy, y `Texto.idioma == null`.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :pc:test --tests '*OidoWhisperTest' -q`
Expected: FAIL.

- [ ] **Step 3: Implementar**

La segunda pasada usa las mismas muestras y `language = idioma.valor.codigo`. `limpiarTranscripcion` se aplica al texto final. Main pasa el `IdiomaActual` compartido.

- [ ] **Step 4: Correr**

Run: `./gradlew :pc:test -q`
Expected: verde.

- [ ] **Step 5: Comprobación real (manual; anotar el resultado en el ledger)**

Si en el contenedor no se puede compilar whisper-server, anotar `no probado aquí: lo prueba Juan` y añadir el paso a la lista de pruebas de Juan del LEEME (Task 7).

- [ ] **Step 6: Commit** — `feat(pc): whisper detecta el idioma de cada frase`

---

### Task 5: Voz — una voz de Piper por idioma

**Files:**
- Modify: `pc/.../voz/VozPiper.kt`, `pc/.../voz/EstadoVoz.kt`, `pc/.../sistema/Rutas.kt` (si guarda la ruta de la voz), `pc/instalar-voz.fish`, `pc/.../Main.kt`
- Test: `pc/src/test/.../voz/VozPiperTest.kt`, `EstadoVozTest.kt` (ampliar)

**Interfaces:**
- Consumes: `Idioma`, `IdiomaActual`, `Conversador.mostrar`.
- Produces:
  - `fun interface Locutor { suspend fun hablar(texto: String, velocidad: Float, idioma: Idioma) }`
  - `VozEnCola(locutor, alcance, idioma: () -> Idioma = { Idioma.ES })`: guarda el idioma con cada frase **al encolarla**.
  - `data class ArchivoVoz(val onnx: File, val muestreo: Int)` y `fun leerMuestreo(json: File): Int` (`audio.sample_rate`; 22050 si falta o no se puede leer).
  - `fun pwPlay(muestreo: Int): List<String>` (hoy `PW_PLAY` con `--rate` fijo en 22050).
  - `LocutorPiper(piper: File, voces: Map<Idioma, ArchivoVoz>, reproductor: (Int) -> List<String> = ::pwPlay, registro: File = …, alFaltar: (Idioma) -> Unit = {})`: usa `voces[idioma] ?: voces.getValue(ES)`; si cae a la española, llama `alFaltar(idioma)` **una sola vez por idioma** mientras Fénix está abierto.
  - `ArchivosVoz.VOCES: Map<Idioma, String>` con los nombres base (`es_MX-claude-high`, `it_IT-paola-medium`, `fr_FR-tom-medium`, `en_US-ryan-high`) y `fun vocesInstaladas(carpeta: File): Map<Idioma, ArchivoVoz>`. `EstadoVoz.voz` sigue pidiendo solo la española.

- [ ] **Step 1: Escribir las pruebas que fallan**

- `fraseEncoladaGuardaSuIdioma`: un locutor falso registra `(texto, idioma)`; con `idioma` mutable: `decir("a")` con FR, cambiar a EN, `decir("b")` → registra `("a", FR)`, `("b", EN)`.
- `eligeLaVozDelIdioma`: usando `PiperDePrueba` (o un falso de procesos), con EN se lanza `--model …en_US-ryan-high.onnx`.
- `vozFrancesaSuenaA44100`: con FR, el reproductor recibe `pwPlay(44100)`, que contiene `--rate`, `44100`.
- `faltaVozUsaLaEspanolaYAvisaUnaVez`: sin voz IT, dos frases en IT → las dos con la voz española y `alFaltar(IT)` se llama una sola vez.
- `leerMuestreoDelJson`: un json con `{"audio":{"sample_rate":44100}}` da 44100; un json roto da 22050.
- `vocesInstaladasSoloLasQueEstan`: con los archivos de ES y EN (onnx + json) devuelve esas dos claves. `revisarVoz` sigue diciendo `voz=true` con solo la española.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :pc:test --tests '*VozPiperTest' --tests '*EstadoVozTest' -q`
Expected: FAIL.

- [ ] **Step 3: Implementar**

En Main: `VozEnCola(LocutorPiper(Rutas.piper, vocesInstaladas(carpetaVoz), alFaltar = { i -> conversador.mostrar(<aviso en el idioma i>) }), alcance) { idioma.valor }`. El aviso dice que falta la voz de ese idioma y que se corre `fish ~/f-nix/pc/instalar-voz.fish`.

- [ ] **Step 4: `pc/instalar-voz.fish`**

Bajar las tres voces nuevas (onnx + json) con `bajar <url> <destino> <sha256>`, como la española, usando las URL y hashes de Global Constraints. Revisar la sintaxis con `fish -n pc/instalar-voz.fish` (si hay fish en el contenedor; si no, anotarlo en el ledger). Avisar en el texto del paso que son unos 250 MB más.

- [ ] **Step 5: Correr**

Run: `./gradlew :pc:test -q`
Expected: verde.

- [ ] **Step 6: Commit** — `feat(pc): una voz de Piper por idioma`

---

### Task 6: Herramientas del PC (menos archivos) en cuatro idiomas

**Files:**
- Modify: `pc/.../herramientas/Volumen.kt`, `Pantalla.kt`, `Apps.kt`, `Musica.kt`, `Web.kt`, `ProgramadorPc.kt` / el aviso de recordatorio en `Main.kt` («Recordatorio: …», «Se te pasó…»), `pc/.../Main.kt`
- Test: `VolumenTest.kt`, `PantallaTest.kt`, `AppsTest.kt`, `MusicaTest.kt`, `WebTest.kt`, `ProgramadorPcTest.kt` (ampliar)

**Interfaces:**
- Consumes: Task 1 (`IdiomaActual`, `coincidir`, `Atajo`), `atajoAbrirApp(t, idioma)` de Task 3.
- Produces: cada herramienta acepta `idioma: IdiomaActual = IdiomaActual()` como último parámetro y sobrescribe `atajoEn`.

- [ ] **Step 1: Escribir las pruebas que fallan**

Igual que en Task 3, para cada atajo (volumen, pantalla, abrir app, qué suena, pausa, reanudar, siguiente, anterior, busca):
- `<atajo>EnCuatroIdiomas`, con al menos dos frases por idioma. Por ejemplo: «volume up», «turn it up», «monte le son», «alza il volume»; «pause the music», «mets en pause», «metti in pausa»; «next song», «chanson suivante», «prossima canzone»; «search for pizza near me», «cherche …», «cerca …».
- `<atajo>NoRobaFrasesNormales`, con dos frases por idioma que no debe tomar.
- `pausaEnEspanolEItalianoSeQuedaEnElActual`: «pausa» coincide en ES e IT; con `valor = IT` sigue IT (prueba de `atajoEn`: `idiomas` contiene los dos).

Para cada herramienta: sus frases dichas, en EN con texto exacto y al menos una en IT y otra en FR.
- Recordatorio que suena: con `valor = EN`, `anunciar` recibe la versión inglesa de «Recordatorio: comprar pan» (el texto del recordatorio va tal cual lo dictó Juan).

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :pc:test -q`
Expected: las pruebas nuevas FAIL.

- [ ] **Step 3: Implementar y pasar el idioma compartido en Main**

- [ ] **Step 4: Correr**

Run: `./gradlew :pc:test :nucleo:test -q`
Expected: verde.

- [ ] **Step 5: Commit** — `feat(pc): volumen, pantalla, apps, música, web y recordatorios en cuatro idiomas`

---

### Task 7: Archivos y carpetas en cuatro idiomas, LEEME y prueba de humo

**Files:**
- Modify: `pc/.../herramientas/Carpetas.kt`, `pc/.../archivos/Textos.kt`, `pc/.../archivos/Zonas.kt` (`CarpetaUsuario.nombres`), `pc/.../archivos/Escaner.kt` (textos de `Motivo`, si se dicen), `pc/.../Main.kt`, `pc/LEEME.md`
- Test: `CarpetasTest.kt`, `TextosTest.kt`, `ZonasTest.kt` (ampliar); crear `pc/src/test/.../herramientas/SinFrasesSueltasPcTest.kt`

**Interfaces:**
- Consumes: Task 1, `IdiomaActual`.
- Produces: las herramientas de Carpetas y las funciones de `Textos.kt` reciben el idioma (`idioma: IdiomaActual = IdiomaActual()` en las herramientas; `idioma: Idioma = Idioma.ES` en las funciones de textos). `tamanoLegible(bytes, idioma)` usa el separador decimal del idioma.

- [ ] **Step 1: Escribir las pruebas que fallan**

- `carpetasEnCuatroIdiomas` (ZonasTest): `carpetaPorNombre` encuentra Descargas con «downloads», «téléchargements», «scaricati»; Documentos con «documents», «documenti»; Escritorio con «desktop», «bureau», «scrivania»; Imágenes con «pictures», «photos», «images», «immagini», «foto»; Música con «music», «musique», «musica»; Videos con «videos», «vidéos», «video».
- Atajos con `EnCuatroIdiomas` / `NoRobaFrasesNormales`: limpia («clean up my downloads», «nettoie mes téléchargements», «pulisci i miei scaricati»); organiza («organize my downloads», «range mes téléchargements», «organizza i miei scaricati»); deshaz («undo», «undo that», «annule», «annulla»); elección («the first one», «the second», «le premier», «le deuxième», «il primo», «il secondo», «number two»). Se mantiene la regla de que limpia/organiza solo disparan si la carpeta existe.
- Papelera: `mover_archivo` con destino «trash», «bin», «recycle bin», «corbeille», «poubelle», «cestino» va a la papelera.
- Frases: escaneo (lectura y tarjeta), tarjeta de pasos con «…and 3 more», mover, renombrar, papelera («Move X to the trash?»), crear carpeta y archivo, deshacer, el aviso «Revisando tus archivos.» de `aviso(args)` y errores («I couldn't find "user1.dat"»). Todo en EN con texto exacto, y una lectura de escaneo en IT y otra en FR. `tamanoLegible(1_500_000, EN)` usa punto y `(…, FR)` usa coma.
- `SinFrasesSueltasPcTest`: la misma regla que `SinFrasesSueltasNucleoTest`, sobre `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/`.

- [ ] **Step 2: Correr y ver que fallan**

Run: `./gradlew :pc:test -q`
Expected: las pruebas nuevas FAIL.

- [ ] **Step 3: Implementar y pasar el idioma compartido en Main**

- [ ] **Step 4: LEEME**

En `pc/LEEME.md`, nueva sección «Idiomas»:
- Correr de nuevo `fish ~/f-nix/pc/instalar-voz.fish` para bajar las tres voces.
- Pruebas para Juan:
  - en cada idioma, una pregunta y una orden (p. ej. «what time is it in Tokyo?», «turn the volume up»);
  - «ok» después de una frase en francés: sigue en francés;
  - «borra user1.dat» en inglés («delete user1.dat») y confirmar con «yes»;
  - escribir en inglés en la caja del chat.
- Lo que sigue en español: la ventana y la palabra «fénix».

- [ ] **Step 5: Suite completa y prueba de humo**

Run: `./gradlew :nucleo:test :pc:test -q`, luego el conteo de pruebas y `(Xvfb :99 -screen 0 1366x768x24 >/dev/null 2>&1 &) ; sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q`
Expected: 0 fallos; la prueba de humo sale con 124 y sin excepciones.

- [ ] **Step 6: Commit** — `feat(pc): archivos y carpetas en cuatro idiomas; LEEME de idiomas`

---

## Decisiones del plan (frente al spec)

- `MENSAJE_SIN_VOZ`, «El reconocimiento de voz falló…» y «Perdí el reconocimiento de voz…» llegan como `ResultadoOido.Error` y solo se muestran en la línea de estado de la ventana (`ponerEstado("voz: …")`): no se dicen. Se quedan en español, como el resto de la ventana. El spec los listaba entre lo que se traduce. Si Juan los quiere traducidos, es una línea por frase.
- El turno «Pendiente de confirmación: …» lo lee el modelo, no Juan: se queda en español.
- `atajo(texto)` se conserva (español) y se añade `atajoEn` con un valor por defecto, para que Android y las pruebas viejas no cambien.
