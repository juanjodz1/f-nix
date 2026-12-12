# Fénix PC · Cuatro idiomas (español, italiano, francés, inglés) — diseño

## Por qué

Juan quiere poder hablarle a Fénix en italiano, francés e inglés, además de español: «poder hablarle yo en esos
idiomas, o sea que detecte el idioma y lo cambie dependiendo del idioma en el que le hable». No quiere decirle antes
«habla en inglés»: Fénix se da cuenta solo, frase por frase, y responde en ese idioma y con una voz de ese idioma.
Eligió la versión completa («es más trabajo pero mejor»): también los atajos y todas las frases fijas de las
herramientas en los cuatro idiomas.

## Objetivos

1. **Detectar** el idioma de cada frase dicha (es/it/fr/en) y responder en ese idioma.
2. **Voz** de Piper del idioma de la respuesta.
3. **Atajos** (órdenes que no pasan por el modelo: «limpia Descargas», «sube el volumen», «apaga la pantalla»…) en los
   cuatro idiomas.
4. **Frases fijas** (resultados de herramientas que se dicen tal cual, errores, avisos, preguntas de confirmación,
   «Cancelado.», recordatorios) en los cuatro idiomas.
5. **Confirmar** con el «sí» de cualquiera de los cuatro idiomas.

## No objetivos

- La ventana (ajustes, botones, menús), los registros y el LEEME siguen en español.
- La palabra de activación sigue siendo «fénix» con el modelo Vosk en español (Super+F sigue sirviendo siempre).
- El celular (Android) no cambia de comportamiento: sigue todo en español.
- Traducir: Fénix responde en el idioma en que le hablan, no traduce entre idiomas (aunque si Juan le pide al modelo
  «¿cómo se dice X en francés?» lo contestará como conversación normal).
- Otros idiomas fuera de estos cuatro.

## Antiobjetivos (fallaría aunque «funcione»)

- Que Fénix salte de idioma por error con frases cortas o ruido («ok», «sí», un nombre propio) y le conteste a Juan
  en un idioma que no habló.
- Mezclas: respuesta del modelo en francés pero «Listo, moví…» en español, o la voz española leyendo inglés cuando la
  voz inglesa sí está instalada.
- Que un atajo en otro idioma robe frases normales (la misma regla que ya existe en español:
  `atajosNoRobanFrasesNormales`).
- Que aceptar «sí» en otros idiomas haga que una acción irreversible se confirme con algo que no era un sí claro.
- Romper Android o cambiar lo que Android dice.

## Restricciones

- GTX 1070 8 GB, 16 GB RAM. Whisper large-v3-turbo q5_0 ya es multilingüe; no se baja otro modelo de oído.
- `llama-server -c 4096`: el prompt de sistema no puede crecer de forma notable (hoy ≈5,7k caracteres). Las
  descripciones de herramientas que lee el modelo **siguen en español** (Qwen2.5-VL-7B las entiende igual).
- El prompt de sistema se cachea: el idioma de cada turno va en el **mensaje del usuario**, no en el sistema.
- `:nucleo` es compartido con Android: todo cambio ahí tiene que dejar a Android exactamente igual cuando no se le
  pasa idioma (por defecto español).
- Secretos y datos de Juan: nada nuevo (no hay claves en esta etapa).

## Enfoques considerados

- **A. Detectar por la voz, frase por frase; atajos solo en español.** Menos trabajo; en otro idioma las órdenes
  pasan por el modelo (1–2 s más).
- **B. Elegir la voz según el idioma del texto que respondió el modelo.** Más simple, pero si el modelo contesta en
  español a una pregunta en inglés no hay cómo corregirlo.
- **C. Como A, y además atajos en los cuatro idiomas.** ← **Elegido por Juan.**

Y para las frases fijas de las herramientas (≈150 frases):

- **1. Tablas traducidas a mano en los cuatro idiomas.** ← **Elegido por Juan.** Exacto, sin espera; cada frase
  futura se escribe cuatro veces.
- **2. Que el modelo traduzca las frases fijas** cuando el idioma no es español. Menos trabajo, pero 1–2 s más y el
  modelo puede cambiar un número o un nombre de archivo.

## Diseño

### 1. Idioma

- `enum class Idioma { ES, IT, FR, EN }` en `:nucleo` (código ISO de Whisper: `es`, `it`, `fr`, `en`), con el nombre
  del idioma para el prompt («español», «italiano», «francés», «inglés»).
- Un único **idioma actual** compartido (p. ej. `IdiomaActual` con un valor observable), que arranca en ES y vive
  mientras Fénix está abierto (al reiniciar vuelve a ES). Lo actualiza el oído/la entrada; lo leen el Asistente, las
  herramientas, el Conversador y la voz.

### 2. Detección (oído)

- `OidoWhisper` deja de mandar `language=es`: manda `language=auto` y pide la respuesta con el idioma detectado
  (`response_format=verbose_json` en whisper.cpp server; **verificar contra el servidor real** qué campo trae el idioma
  y probarlo con un audio en inglés antes de dar la tarea por hecha).
- `ResultadoOido.Texto` gana el idioma detectado (opcional, `null` en Android, que no lo usa).
- Reglas para decidir el idioma del turno (función pura, con pruebas):
  - Detectado ∈ {es, it, fr, en} y la frase tiene **3 palabras o más** → ese idioma.
  - Frase de menos de 3 palabras → se queda el idioma actual (evita saltos con «ok», «sí», «gracias»).
  - Detectado fuera de los cuatro (p. ej. portugués, gallego, catalán por un español mal oído) → se vuelve a
    transcribir con el idioma actual forzado y se queda el idioma actual. (Una segunda pasada, ≈1 s, solo en ese caso.)
- **Texto escrito** en la caja del chat: no hay Whisper. Un detector simple por palabras frecuentes de cada idioma
  (artículos, preposiciones, pronombres: «the/and/is/you», «le/la/est/vous/je», «il/che/è/sono/non», «el/que/es/de/
  por») elige el idioma si hay una ventaja clara y ≥3 palabras; si no, se queda el actual.
- En la respuesta de confirmación (los 10 s del «sí») el idioma **no** cambia.

### 3. El modelo

- La regla del prompt de sistema «El texto va en español…» pasa a «El texto va en el idioma que indica el mensaje del
  usuario (en español si no indica ninguno), breve y natural…». Es el único cambio del prompt de sistema que ve
  Android, y Android no indica idioma → sigue en español.
- `Asistente.turno(texto, idioma: Idioma? = null)`: si viene idioma, el mensaje del usuario empieza
  `[fecha hora] [responde en inglés] texto` (en español «[responde en español]» solo hace falta en PC; Android no
  manda nada). Igual en la llamada que resume resultados externos (búsquedas web), que reutiliza esos mismos turnos.
- El historial guarda lo que Juan dijo tal cual, sin la marca de idioma.

### 4. Frases fijas en los cuatro idiomas

- Cada frase que hoy se dice tal cual pasa a una tabla con las cuatro versiones, elegida con el idioma actual. Forma
  propuesta: un `when (idioma)` exhaustivo por frase (el compilador obliga a que estén las cuatro), agrupadas por
  herramienta en archivos de textos junto a cada herramienta (p. ej. `TextosCarpetas`, `TextosVolumen`…; en `:nucleo`
  las de notas, recordatorios, memoria, calculadora, red y las del Conversador).
- Alcance (todo lo que se **dice o muestra en el globo** como respuesta):
  - `ResultadoHerramienta.Ok` no externo, `ResultadoHerramienta.Error`, `AccionPendiente.resumen` y `.lectura`,
    `aviso(args)`.
  - Mensajes fijos del Asistente («No tengo internet para eso.», «No entendí bien, ¿me lo repites?», «Tuve un
    problema: …», «el modelo no está listo»).
  - Conversador: «Cancelado.», «No pude hacerlo: …», «¿confirmas?» en el globo.
  - Recordatorios que suenan solos («Recordatorio: …», «Se te pasó…»): con el idioma actual en ese momento.
  - Mensajes de voz que se dicen (`MENSAJE_SIN_VOZ`, «Perdí el reconocimiento de voz…», «El reconocimiento de voz
    falló…»).
  - Textos de `archivos/Textos.kt` (lectura y tarjeta del escaneo, tarjeta de pasos, «…y N más», tamaños) y los
    motivos de basura.
- Quedan en español: descripciones/ejemplos de herramientas para el modelo, nombres de herramientas, registros,
  ventana, el texto de `e.message` de excepciones del sistema.
- Las traducciones son naturales y breves (se leen en voz alta), con tuteo/registro informal como el español actual
  (inglés «you», francés «tu», italiano «tu»).

### 5. Atajos en los cuatro idiomas

- Los 17 atajos actuales (pc: Carpetas, Web, Música, Volumen, Pantalla, Apps; nucleo: Red, Recordatorios, Notas,
  Memoria) aceptan su orden en los cuatro idiomas. Se prueban **todos los idiomas siempre** (no solo el detectado):
  si Juan dice «turn up the volume» y Whisper falló el idioma, el atajo igual funciona.
- Cada atajo nuevo tiene pruebas de frases que **sí** debe tomar y frases normales de ese idioma que **no** debe robar.
- Los nombres de las carpetas de usuario se entienden en los cuatro idiomas: `CarpetaUsuario.nombres` suma
  «downloads/téléchargements/scaricati», «documents/documenti», «desktop/bureau/scrivania», «pictures/photos/images/
  immagini/foto», «music/musique/musica», «videos/vidéos/video» (comparación ya sin tildes ni mayúsculas).
- Las palabras de la papelera en `mover_archivo` suman «trash/bin/recycle bin», «corbeille/poubelle», «cestino».

### 6. Confirmar con «sí»

- `Confirmaciones.esSiClaro` acepta, además de las frases españolas actuales, una lista cerrada por idioma, siempre
  frase completa (la regla actual de «sí sin peros» no cambia):
  - en: «yes», «yeah», «yes please», «yes do it», «do it», «go ahead», «sure», «confirm», «i confirm»
  - fr: «oui», «oui vas y», «vas y», «d accord», «je confirme», «oui s il te plait», «ouais»
  - it: «si», «sì», «certo», «vai», «fallo», «confermo», «si grazie», «si fallo»
- Se acepta el sí de cualquiera de los cuatro, sin mirar el idioma actual. Cualquier otra cosa sigue siendo «Cancelado.»
  (en el idioma actual).

### 7. Voces

- Piper con una voz por idioma, en `~/.local/share/fenix/voz`, bajadas por `pc/instalar-voz.fish` desde
  `huggingface.co/rhasspy/piper-voices` (v1.0.0) con su hash SHA-256, igual que la española:
  - es: `es_MX-claude-high` (la actual)
  - it: `it_IT-paola-medium` (la única italiana de calidad decente; es voz femenina)
  - fr: `fr_FR-tom-medium` (masculina)
  - en: `en_US-ryan-high` (masculina)
- Cada frase se dice con la voz del idioma actual en el momento de hablar (el idioma se guarda con la frase al
  encolarla, para que un cambio de idioma a mitad de una respuesta no mezcle voces).
- Si falta la voz de un idioma, se usa la española (no se rompe nada) y el estado de voz avisa una vez «Falta la voz
  de inglés: corre fish ~/f-nix/pc/instalar-voz.fish». Solo la voz española es obligatoria para que la voz funcione.
- Cada voz trae su `sample_rate` en su `.json`; `pw-play` debe usar el de la voz (hoy está fijo en 22050; las
  `medium`/`high` de estas voces usan 22050, pero se lee del json para no depender de eso).

### 8. Decisiones tomadas al revisar (decisiones de Claude, Juan puede cambiarlas)

- **Android queda en español también en atajos y «sí».** Atajos y `esSiClaro` reciben los idiomas aceptados; por
  defecto solo español. El PC pasa los cuatro; Android no pasa nada y no cambia (sus pruebas siguen iguales). Así
  «fallo» o «vai» nunca confirman nada en el celular.
- **Un atajo que coincide en otro idioma manda.** Si la orden coincide con el atajo de un idioma, la respuesta va en
  ese idioma y ese pasa a ser el idioma actual («volume up» después de hablar en español → responde en inglés), aunque
  la frase tenga menos de 3 palabras. Si coincide en varios idiomas a la vez (p. ej. «pausa» es/it) y uno de ellos es
  el actual, se queda el actual. Para eso `atajo()` informa en qué idioma coincidió (cambio de la interfaz
  `Herramienta` en `:nucleo`, con valor por defecto para que Android no cambie).
- **En los 10 s del «sí», Whisper sigue en automático** y se acepta el sí de cualquiera de los cuatro idiomas (con y
  sin tilde, sin signos). El idioma actual no cambia por esa respuesta.
- **Fechas, horas y números dichos se adaptan al idioma** con los formatos de Java (`es-CO`, `it-IT`, `fr-FR`,
  `en-US`): nombres de días y meses, «de la tarde» → «in the afternoon/p.m.», separador decimal, y la lectura de
  números de teléfono («más 5 7…» → «plus 5 7…», «più 5 7…»). La marca `[fecha hora]` que lee el modelo sigue en
  español.

## Lo que se prueba

- Unitarias: regla de idioma del turno, detector de texto escrito, `esSiClaro` en cuatro idiomas (y que «yes but…»,
  «oui mais non», «no» siguen siendo no), elección de voz y caída a la española, marca de idioma en el mensaje del
  usuario y su ausencia en el historial, prompt de Android idéntico salvo la regla de idioma.
- Cada herramienta: sus flujos principales en EN (al menos uno por herramienta en IT y FR) comprobando que el texto
  dicho está en ese idioma (p. ej. no contiene palabras españolas típicas de esa frase).
- Cada atajo: frases que toma y frases que no roba, en los cuatro idiomas.
- Manual (Juan): decir una orden y una pregunta en cada idioma; ver que contesta en ese idioma y con esa voz; decir
  «ok» después de una frase en francés y ver que sigue en francés.

## Lo que queda para quien construye

- La forma exacta de `IdiomaActual` y cómo llega a cada herramienta (constructor, o un parámetro de contexto en
  `ejecutar`), siempre que Android no tenga que cambiar.
- Las palabras exactas de cada traducción y de cada regex de atajo, con sus pruebas.
- El campo exacto de whisper.cpp con el idioma detectado y cómo pedir la segunda pasada.
- Los hashes de las tres voces nuevas (se sacan del repositorio de piper-voices al escribir el plan).
