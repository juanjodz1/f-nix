# Rutina «llegué a casa» — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una orden fija local («Fénix, llegué, vamos a jugar Counter Strike») que saluda, pone Spotify y abre el juego, sin modelo ni Claude.

**Architecture:** Una herramienta nueva `llegue_a_casa` en `:pc` con atajo en 4 idiomas. Lee la biblioteca de Steam de los archivos `.acf`; si no está ahí, busca entre las apps instaladas (`leerApps`). Spotify se abre con `gio launch` y se le da Play por MPRIS con `gdbus`, como ya hace `HerramientaMusica`. El estado «esperando juego» (30 s tras «¿A qué jugamos?») vive en la herramienta, como `ModoPantalla`.

**Tech Stack:** Kotlin/JVM, kotlinx.serialization JsonObject, kotlinx.coroutines, JUnit 4, `ComandosFalsos`.

**Spec:** `docs/superpowers/specs/2026-12-17-fenix-pc-rutina-llegada-design.md`

## Global Constraints

- Paquete `com.fenixasistente.pc.herramientas`; archivos en `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/`, pruebas en `pc/src/test/kotlin/com/fenixasistente/pc/herramientas/`.
- Toda frase que se dice pasa por `idioma.t(es, it, fr, en)` (lo vigila `SinFrasesSueltasPcTest`).
- Nada de Claude, del modelo local ni del teléfono; ninguna lista de reproducción concreta; nada configurable.
- Lanzar un juego de Steam: `steam steam://rungameid/<appid>`. Abrir apps: `gio launch <archivo .desktop>`.
- Espera de Spotify: hasta 15 s a que aparezca `org.mpris.MediaPlayer2.spotify`. Estado «esperando juego»: 30 s.
- Saludo: «¡Bienvenido, {nombre}! Buenas {días|tardes|noches}.»; sin nombre si `ajustes.nombre` está vacío.
- Respuesta única, p. ej. «¡Bienvenido, Juan! Buenas tardes. Puse Spotify y abrí Counter-Strike 2.»
- Juego no encontrado: «No encontré X entre tus juegos.» Sin juego: termina en «¿A qué jugamos?».
- «no», «nada», «ninguno» (y sus equivalentes IT/FR/EN) durante la espera no abren nada.

## Review Focus

1. Frases que empiezan igual pero no son la rutina: «¿Llegó el paquete?», «llega a casa a las 5», «cuando llegue a casa recuérdame…» → el atajo no salta.
2. Biblioteca de Steam en otro disco (`libraryfolders.vdf` con varias rutas) o Steam de Flatpak → los juegos se encuentran igual.
3. Entradas de Steam que no son juegos («Proton 9.0», «Steam Linux Runtime», «Steamworks Common Redistributables») no ganan a un juego real.
4. Spotify ya abierto y sonando → no se pulsa Play (no se pausa ni se reinicia).
5. La espera de 30 s se consume con una sola respuesta: la frase siguiente ya va por el camino normal.

---

### Task 1: Biblioteca de Steam y búsqueda de juegos

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Steam.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/herramientas/SteamTest.kt`

**Interfaces:**
- Produces:
  - `data class JuegoSteam(val appid: String, val nombre: String)`
  - `fun carpetasSteam(home: String = System.getProperty("user.home")): List<File>` — candidatas que existan: `$home/.local/share/Steam`, `$home/.steam/steam`, `$home/.var/app/com.valvesoftware.Steam/.local/share/Steam`.
  - `fun leerJuegosSteam(raices: List<File>): List<JuegoSteam>` — por cada raíz lee `steamapps/libraryfolders.vdf`, toma cada valor `"path"` (más la propia raíz), y en cada `<ruta>/steamapps/appmanifest_*.acf` lee `"appid"` y `"name"`. Sin duplicados por appid (también si dos raíces son el mismo directorio por enlace). Descarta nombres que empiezan por «Proton», «Steam Linux Runtime», «Steamworks». Archivos ilegibles se saltan sin error.
  - `fun buscarJuego(pedido: String, juegos: List<JuegoSteam>): JuegoSteam?` — normaliza pedido y nombres con `simplificar` y cambiando todo lo que no sea `[a-z0-9]` por espacio; luego `mejorCoincidencia` (de `com.fenixasistente.app.herramientas`).

- [ ] **Step 1: Write the failing tests** (biblioteca falsa en `TemporaryFolder`)

```kotlin
@Test fun leeJuegosDeVariasBibliotecas()   // raíz A con libraryfolders.vdf → "path" "<B>"; A tiene appmanifest_730.acf
                                           // ("name" "Counter-Strike 2"), B tiene appmanifest_1145360.acf ("Hades")
    // assertEquals(setOf(JuegoSteam("730","Counter-Strike 2"), JuegoSteam("1145360","Hades")), leerJuegosSteam(listOf(A)).toSet())
@Test fun descartaHerramientasDeSteam()    // + appmanifest_2805730.acf "Proton 9.0", "Steam Linux Runtime 3.0 (sniper)" → no salen
@Test fun sinDuplicadosNiErrores()         // misma raíz dos veces + un .acf vacío → cada appid una vez, sin excepción
@Test fun carpetasSteamSoloLasQueExisten() // home falso con solo .var/app/com.valvesoftware.Steam/.local/share/Steam → esa sola
@Test fun buscaIgnorandoSignosYTildes()
    // val j = listOf(JuegoSteam("730","Counter-Strike 2"), JuegoSteam("1","Pokémon Legends"), JuegoSteam("2","Hades"))
    // assertEquals("730", buscarJuego("counter strike", j)?.appid)
    // assertEquals("1", buscarJuego("pokemon legends", j)?.appid)
    // assertEquals("2", buscarJuego("HADES", j)?.appid)
    // assertNull(buscarJuego("minecraft", j))
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*SteamTest' -q`
Expected: FAIL, compilación: `Unresolved reference: leerJuegosSteam`.

- [ ] **Step 3: Implement `Steam.kt`** con las firmas de arriba. El `.vdf`/`.acf` se lee con `Regex("\"(\\w+)\"\\s+\"([^\"]*)\"")` línea a línea; basta con las claves `path`, `appid`, `name`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :pc:test --tests '*SteamTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Steam.kt pc/src/test/kotlin/com/fenixasistente/pc/herramientas/SteamTest.kt
git commit -m "pc: leer la biblioteca de Steam y buscar juegos por nombre"
```

---

### Task 2: Atajo de la rutina en 4 idiomas

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Llegada.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/herramientas/LlegadaTest.kt`

**Interfaces:**
- Produces: `fun atajoLlegada(t: String, idioma: Idioma = Idioma.ES): JsonObject?` — `null` si no es la rutina; `{}` si llegó sin juego; `{"juego": "<nombre>"}` con juego (máx. 5 palabras). Texto con `?` → `null`. Normaliza como `atajoMusica` (`simplificar`, signos → espacio, quita «fenix » delante). Patrones (tras normalizar, coincidencia completa):
  - ES: `(?:ya )?(?:llegue(?: a (?:la )?casa)?|estoy en (?:la )?casa)(?: (?:y |e )?(?:vamos a jugar(?: a)?|juguemos(?: a)?|abre|abreme) (.+))?`
  - IT: `(?:sono a casa|sono arrivat[oa](?: a casa)?|eccomi a casa)(?: (?:e )?(?:giochiamo a|apri) (.+))?`
  - FR: `(?:je suis (?:rentre|rentree|a la maison))(?: (?:et )?(?:on joue a|jouons a|ouvre) (.+))?`
  - EN: `(?:i m|im|i am) (?:home|back)(?: (?:and )?(?:let s play|lets play|open) (.+))?`

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun atajosDeLlegada() {
    assertEquals(JsonObject(emptyMap()), atajoLlegada("Fénix, llegué"))
    assertEquals(JsonObject(emptyMap()), atajoLlegada("Ya llegué a casa."))
    assertEquals(JsonObject(emptyMap()), atajoLlegada("estoy en casa"))
    assertEquals("counter strike", atajoLlegada("Llegué, vamos a jugar Counter Strike")?.texto("juego"))
    assertEquals("hades", atajoLlegada("ya llegué y abre Hades")?.texto("juego"))
    assertEquals("hades", atajoLlegada("Sono a casa, giochiamo a Hades", Idioma.IT)?.texto("juego"))
    assertEquals("hades", atajoLlegada("Je suis rentrée, on joue à Hades", Idioma.FR)?.texto("juego"))
    assertEquals("hades", atajoLlegada("I'm home, let's play Hades", Idioma.EN)?.texto("juego"))
}
@Test fun noSaltaConFrasesParecidas() {
    assertNull(atajoLlegada("¿Llegó el paquete?"))
    assertNull(atajoLlegada("llega a casa a las 5"))
    assertNull(atajoLlegada("cuando llegue a casa recuérdame sacar la basura"))
    assertNull(atajoLlegada("¿ya llegué?"))
    assertNull(atajoLlegada("I'm back", Idioma.ES))
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `./gradlew :pc:test --tests '*LlegadaTest' -q`
Expected: FAIL, `Unresolved reference: atajoLlegada`.

- [ ] **Step 3: Implement `atajoLlegada`** en `Llegada.kt` con `private val ATAJO_LLEGADA = porIdioma(::atajoLlegada)` para la tarea 3.

- [ ] **Step 4: Run to verify it passes**

Run: `./gradlew :pc:test --tests '*LlegadaTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Llegada.kt pc/src/test/kotlin/com/fenixasistente/pc/herramientas/LlegadaTest.kt
git commit -m "pc: atajo de «llegué a casa» en cuatro idiomas"
```

---

### Task 3: `HerramientaLlegada`: saludo, Spotify, juego y «¿A qué jugamos?»

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Llegada.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/herramientas/LlegadaTest.kt`

**Interfaces:**
- Consumes: `JuegoSteam`, `buscarJuego` (tarea 1); `atajoLlegada`, `ATAJO_LLEGADA` (tarea 2); `AppEscritorio`, `mejorCoincidencia`, `Comandos`, `IdiomaActual`, `coincidir`.
- Produces:

```kotlin
class HerramientaLlegada(
    private val comandos: Comandos,
    private val apps: () -> List<AppEscritorio>,
    private val juegos: () -> List<JuegoSteam>,
    private val nombre: () -> String,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val hora: () -> Int = { LocalTime.now().hour },
    private val ahora: () -> Long = System::currentTimeMillis,
    private val esperar: suspend (Long) -> Unit = { delay(it) },
) : Herramienta   // nombre = "llegue_a_casa", parametros = mapOf("juego" to …), opcionales = setOf("juego")
```

Comportamiento:
- `atajoEn(texto, idiomas)`: primero `coincidir(texto, idiomas, ATAJO_LLEGADA)`. Si no, y `ahora() < esperandoHasta`: texto sin `?` y de 1–5 palabras → `{"respuesta": "<texto normalizado>"}` en los idiomas dados; si no, `null`.
- `ejecutar`:
  - Con `respuesta`: apaga la espera. Si es «no/nada/ninguno» (IT «no/niente/nessuno», FR «non/rien/aucun», EN «no/nothing/none», con o sin «gracias/grazie/merci/thanks») → «Vale.»; si no, abre el juego como abajo y dice solo esa parte («Abrí Hades.» / «No encontré X entre tus juegos.»). Sin saludo ni Spotify.
  - Sin `respuesta`: saludo + Spotify + juego (o «¿A qué jugamos?» y `esperandoHasta = ahora() + 30_000`), unidos en una frase.
- Saludo: hora 5–11 → días, 12–18 → tardes, resto → noches. Nombre vacío → «¡Bienvenido! Buenas tardes.»
- Spotify: `gdbus … ListNames`. Si no está `org.mpris.MediaPlayer2.spotify`, buscar «Spotify» en `apps()` con `mejorCoincidencia`, `gio launch`, y repetir `ListNames` cada 500 ms (`esperar(500)`) hasta 15 s. Si llega, leer `PlaybackStatus`; si no es `Playing`, llamar `org.mpris.MediaPlayer2.Player.Play`. Sin app o sin que aparezca → la parte dice «No encontré Spotify.» y sigue.
- Juego: `buscarJuego(pedido, juegos())` → `steam steam://rungameid/<appid>`; si no, `mejorCoincidencia` en `apps()` → `gio launch`; si no, «No encontré X entre tus juegos.» (X = el pedido tal cual).
- La respuesta es `Ok` sin `externo`.

- [ ] **Step 1: Write the failing tests** (`ComandosFalsos`; `esperar` cuenta llamadas sin dormir; `hora = { 15 }`)

```kotlin
@Test fun saludaPoneSpotifyYAbreElJuego()   // spotify en ListNames con PlaybackStatus 'Paused'; juegos = [730 Counter-Strike 2]
    // ejecutar({"juego":"counter strike"}) → Ok("¡Bienvenido, Juan! Buenas tardes. Puse Spotify y abrí Counter-Strike 2.")
    // llamadas contiene [..."org.mpris.MediaPlayer2.Player.Play"] y ["steam","steam://rungameid/730"]
@Test fun noTocaSpotifySiYaSuena()          // PlaybackStatus 'Playing' → ninguna llamada a Player.Play
@Test fun abreSpotifySiNoEstaYEspera()      // ListNames sin spotify las 2 primeras veces, con spotify la 3.ª;
                                            // apps = [AppEscritorio("spotify","Spotify","/x/spotify.desktop")]
    // → llamada ["gio","launch","/x/spotify.desktop"], esperar llamado 2 veces, luego Play
@Test fun sinSpotifyLoDiceYSigue()          // apps vacío, sin spotify → "… No encontré Spotify. Abrí Counter-Strike 2."
@Test fun noEsperaMasDe15Segundos()         // spotify nunca aparece → esperar llamado 30 veces como mucho
@Test fun juegoQueNoEstaEnSteamSeBuscaEnApps() // juegos vacío, apps con "Minecraft" → gio launch de su .desktop
@Test fun juegoQueNoExiste()                // → termina en "No encontré tetris entre tus juegos."
@Test fun sinJuegoPreguntaYEsperaRespuesta() // ejecutar({}) → termina en "¿A qué jugamos?"
    // atajoEn("Hades", {ES}) != null antes de 30 s; tras ejecutar esa respuesta → Ok("Abrí Hades."), sin saludo
    // y luego atajoEn("Hades", {ES}) == null (se consumió)
@Test fun laEsperaCaducaALos30s()           // ahora avanza 30_001 ms → atajoEn("Hades") == null
@Test fun respuestaNegativaNoAbreNada()      // «nada» → Ok("Vale."), ningún steam ni gio launch
@Test fun buenosDiasYNochesSinNombre()       // nombre "" y hora 8 → empieza "¡Bienvenido! Buenos días."; hora 22 → "Buenas noches."
@Test fun enIngles()                         // idioma EN → "Welcome, Juan! Good afternoon. I put on Spotify and opened Counter-Strike 2."
```

Nota de copia: en español es «Buenos días» (no «Buenas días»). IT: «Bentornato, Juan! Buongiorno/Buon pomeriggio/Buonasera.»; FR: «Bon retour, Juan ! Bonjour/Bon après-midi/Bonsoir.»; EN: «Welcome, Juan! Good morning/afternoon/evening.»

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*LlegadaTest' -q`
Expected: FAIL, `Unresolved reference: HerramientaLlegada`.

- [ ] **Step 3: Implement `HerramientaLlegada`** con la firma y el comportamiento de arriba. El estado `esperandoHasta` va con `@Volatile`.

- [ ] **Step 4: Run to verify they pass** (y que nada de frases sueltas)

Run: `./gradlew :pc:test --tests '*LlegadaTest' --tests '*SinFrasesSueltasPcTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Llegada.kt pc/src/test/kotlin/com/fenixasistente/pc/herramientas/LlegadaTest.kt
git commit -m "pc: rutina «llegué a casa» (saludo, Spotify y juego)"
```

---

### Task 4: Conectarla en Main, LEEME y suite completa

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`
- Modify: `pc/LEEME.md`

**Interfaces:**
- Consumes: `HerramientaLlegada`, `leerJuegosSteam`, `carpetasSteam` (tareas 1 y 3).

- [ ] **Step 1: Añadir la herramienta la primera de la lista** en `Main.kt` (antes de `HerramientaNavegador`, con un comentario: la respuesta a «¿A qué jugamos?» no debe caer en otra herramienta):

```kotlin
HerramientaLlegada(comandos, { leerApps(carpetasDeApps()) }, { leerJuegosSteam(carpetasSteam()) }, { ajustes.value.nombre }, idioma),
```

- [ ] **Step 2: LEEME** — en la lista de cosas que probar, una entrada nueva: «**Llegué a casa**: «Fénix, llegué, vamos a jugar Counter Strike» → saluda, pone Spotify y abre el juego de Steam. Sin juego pregunta «¿A qué jugamos?» y espera 30 s.»

- [ ] **Step 3: Suite completa**

Run: `./gradlew :nucleo:test :pc:test -q`
Expected: BUILD SUCCESSFUL, 0 fallos (antes: 700/0).

- [ ] **Step 4: Arranque de humo**

Run: `pkill Xvfb; (Xvfb :99 -screen 0 1366x768x24 &>/dev/null &); sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q; echo $?`
Expected: `124` (siguió corriendo hasta el timeout, sin excepción).

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/Main.kt pc/LEEME.md
git commit -m "pc: conectar la rutina «llegué a casa»"
```
