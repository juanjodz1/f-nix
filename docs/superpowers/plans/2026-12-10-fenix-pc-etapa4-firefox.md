# Fénix PC · Etapa 4 (Firefox y búsquedas) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** «Busca X» abre Firefox; las preguntas de datos se responden buscando en DuckDuckGo y leyendo la primera página.
**Architecture:** `pc/web/Buscador.kt` (DuckDuckGo HTML + lector de páginas con jsoup, sobre OkHttp), dos herramientas en
`pc/herramientas/Web.kt`. El resultado de `buscar_web` es externo: el Asistente ya lo pasa por el modelo envuelto.
**Spec:** `docs/superpowers/specs/2026-12-10-fenix-pc-etapa4-firefox-design.md` (y etapa 4 de `2026-12-09-fenix-pc-design.md`).

## Global Constraints
- Sale a internet solo la consulta. Timeout 8 s; páginas ≤ 1 MB; solo http/https.
- Resultado de búsqueda ≤ ~2500 letras (cabe en el contexto de 4096 con el historial).
- `./gradlew :pc:test` en verde.

## Review Focus
1. DuckDuckGo responde con su página de «anomalía»/captcha → `Bloqueado`, mensaje claro (test `paginaDeAnomaliaEsBloqueo`).
2. Enlaces de DuckDuckGo vienen como `//duckduckgo.com/l/?uddg=<url codificada>` → se decodifica la URL real (test `decodificaEnlaceDeRedireccion`).
3. Anuncios (`y.js`, `ad_domain`) no cuentan como resultados (test `ignoraAnuncios`).
4. Página enorme o que no es HTML → se salta sin colgar (test `saltaLoQueNoEsHtml`).
5. «busca» sin nada después no abre Firefox vacío (test `buscaSinNadaNoEsAtajo`).

### Task 1: Buscador (DuckDuckGo + lector de páginas)
**Files:** Modify `gradle/libs.versions.toml`, `pc/build.gradle.kts` (jsoup); Create `pc/src/main/kotlin/com/fenixasistente/pc/web/Buscador.kt`; Test `pc/src/test/kotlin/com/fenixasistente/pc/web/BuscadorTest.kt` (MockWebServer).
- Produces: `data class ResultadoWeb(val titulo: String, val url: String, val resumen: String) { val dominio: String }`;
  `fun parsearDuckDuckGo(html: String): List<ResultadoWeb>`; `fun textoUtil(html: String, pregunta: String, max: Int = 1500): String`;
  `sealed interface Busqueda { data class Ok(resultados, pagina: Pair<ResultadoWeb, String>?); object Bloqueado; data class Fallo(mensaje) }`;
  `class Buscador(cliente: OkHttpClient, base: String = "https://html.duckduckgo.com") { suspend fun buscar(consulta: String): Busqueda }`.
- [ ] Tests: `parseaResultados`, `decodificaEnlaceDeRedireccion`, `ignoraAnuncios`, `paginaDeAnomaliaEsBloqueo`,
  `textoUtilPrefiereParrafosConLaPregunta`, `textoUtilQuitaMenusYScripts`, `saltaLoQueNoEsHtml`, `leeLaPrimeraPaginaQueSirve`.

### Task 2: Herramientas `buscar_web` y `abrir_busqueda` + cableado
**Files:** Create `pc/.../herramientas/Web.kt`; Test `WebTest.kt`; Modify `Main.kt`, `pc/LEEME.md` («Etapa 4 · Búsquedas»).
- `fun atajoAbrirBusqueda(texto: String): JsonObject?` → `{"consulta": …}` para «busca X», «búscame X», «busca X en internet/en google».
- `HerramientaAbrirBusqueda(comandos)`: `firefox --search <consulta>`; error si Firefox no abre.
- `HerramientaBuscarWeb(buscar: suspend (String) -> Busqueda)`: `necesitaInternet = true`; Ok → texto con líneas
  `«título» (dominio): resumen` + `Texto de dominio: …`, `externo = true`; Bloqueado/Fallo/sin resultados → Error con
  «¿Te lo abro en Firefox? Dime "busca …"».
- [ ] Tests: `atajoBusca`, `buscaSinNadaNoEsAtajo`, `abreFirefoxConLaConsulta`, `resultadoEsExternoYNombraLaPagina`,
  `bloqueadoOfreceFirefox`, `resultadoNoPasaDelLimite`.
