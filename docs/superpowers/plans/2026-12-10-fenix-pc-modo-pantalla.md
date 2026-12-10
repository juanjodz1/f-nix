# Fénix PC · Modo pantalla Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Tras una pregunta de pantalla, cada mensaje toma una foto nueva durante 2 minutos (o hasta cerrar el globo / ✕).
**Architecture:** `ModoPantalla` (estado + plazo) en `pc/pantalla`; `HerramientaPantalla.atajo` devuelve la frase entera
si el modo está activo (va última en la lista, así los atajos de otras herramientas ganan); el globo muestra la cinta.
**Spec:** `docs/superpowers/specs/2026-12-10-fenix-pc-modo-pantalla-design.md`

## Global Constraints
- Plazo: 120 000 ms desde la última respuesta con foto. Texto de la cinta: «👁 Mirando tu pantalla».
- `./gradlew :pc:test` en verde.

## Review Focus
1. Errores (Negada, SinVision, Fallo) apagan el modo: no se repite el error en cada mensaje (test `errorApagaElModo`).
2. Mensaje vacío con el modo activo no dispara foto (test `modoActivoIgnoraVacio`).
3. Cerrar el globo apaga el modo (Main; comprobación manual).

### Task 1: ModoPantalla
**Files:** Create `pc/src/main/kotlin/com/fenixasistente/pc/pantalla/ModoPantalla.kt`; Test `ModoPantallaTest.kt`.
- Produces: `class ModoPantalla(alcance: CoroutineScope, duracionMs: Long = 120_000) { val activo: StateFlow<Boolean>; fun activar(); fun apagar() }`
- [ ] Tests (tiempo virtual): `activarLoEnciende`, `seApagaALosDosMinutos`, `activarDeNuevoReiniciaElPlazo`, `apagarLoApaga`.

### Task 2: Herramienta en modo pantalla + cinta del globo
**Files:** Modify `pc/.../herramientas/Pantalla.kt`, `pc/.../ventanas/Globo.kt`, `Main.kt`, `pc/LEEME.md`; Test `PantallaTest.kt`.
- `HerramientaPantalla(..., modo: ModoPantalla? = null)`; atajo: `atajoPantalla(t) ?: t si modo activo y no vacío`.
- `ejecutar`: Ok → `modo.activar()`; Error → `modo.apagar()`.
- `Globo(..., mirando: Boolean = false, dejarDeMirar: () -> Unit = {})`; Main apaga el modo al cerrar el globo.
- [ ] Tests: `modoActivoMandaCualquierFrase`, `modoApagadoNoToma`, `modoActivoIgnoraVacio`, `respuestaBuenaActivaElModo`, `errorApagaElModo`.
