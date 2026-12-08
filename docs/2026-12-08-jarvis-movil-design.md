# Jarvis Móvil — diseño

Fecha: 2026-12-08 · Para: Juan · Estado: listo para aprobar

## 1. Intención

Juan ya tiene Jarvis, un asistente de voz local en su PC (`~/jarvis/jarvis.py`, Python + Ollama `llama3.1:8b` + faster-whisper + Piper). Quiere una **versión pequeña que viva dentro de su celular**:

- **Funciona sin internet**: el modelo de lenguaje, el reconocimiento de voz y la voz corren en el teléfono.
- **Siempre a mano**: no depende de que el PC esté encendido ni de Tailscale.
- Si hay internet, gana herramientas extra (clima, búsqueda, noticias).
- **Quiere aprender** desarrollo Android y la solución más óptima. Por eso eligió una app nativa en lugar de un script en Termux.

Éxito = toca un botón (en la app o en el widget de la pantalla de inicio), habla en español, y en pocos segundos Jarvis responde en voz alta y ejecuta la herramienta correcta, con el modo avión activado.

## 2. Usuario y dispositivo

- Juan, hispanohablante (Colombia, ciudad por defecto Cali). Toda la interfaz y las respuestas en español.
- Programa a diario (Python), pero **no conoce Kotlin ni Android**. El código debe ser legible, comentado en español donde ayude a aprender, y cada paso de compilación/instalación debe darse con comandos completos y pegables.
- PC de desarrollo: **CachyOS (Arch), shell fish**, 16 GB RAM, GTX 1070.
- Celular: **Motorola Edge 50 Fusion** (Snapdragon 7s Gen 2: 4× Cortex-A78 + 4× Cortex-A55, GPU Adreno 710). **8 GB de RAM** (+4 GB de «RAM Boost», que es intercambio en almacenamiento y no cuenta como RAM real). **Android 16.** El dictado en español **funciona sin internet** (probado por Juan en modo avión con Gboard).

## 3. Objetivos

1. App Android nativa instalable (APK de depuración por `adb`; no se publica en Play Store).
2. LLM en el dispositivo con **llama.cpp** (modelo GGUF), con llamadas a herramientas fiables.
3. Voz a texto y texto a voz del propio Android, en español, que funcionen sin conexión.
4. Herramientas de la v1:
   - **Sin internet:** hora/fecha, calculadora, notas (anotar, leer, borrar), recordatorios y alarmas, memoria («recuerda que…», «¿qué sabes de…?»), linterna, abrir apps instaladas, llamar a un contacto, enviar SMS o WhatsApp a un contacto.
   - **Con internet:** clima (Open-Meteo, como en el PC), búsqueda web rápida, noticias (RSS).
5. Confirmación por voz antes de cualquier acción irreversible o hacia fuera (llamar, enviar SMS/WhatsApp, borrar notas).
6. Activación con un botón grande en la app y un **widget/acceso directo** en la pantalla de inicio que abre la app ya escuchando.

## 4. No-objetivos (v1)

- Palabra de activación «Hey Jarvis» siempre escuchando (gasta batería; queda para v2).
- Ser el asistente predeterminado del sistema (pulsación larga del botón de encendido) — v2.
- Gmail, Google Calendar, Drive, Spotify, documentos con RAG, visión.
- Sincronizar con el Jarvis del PC (notas, memoria). Son independientes.
- Publicar en Play Store, iOS.

## 5. Anti-objetivos (fallaría aunque «funcione»)

- Que **llame o envíe un mensaje sin confirmación** o al contacto equivocado.
- Que necesite internet para lo básico (la lista «sin internet» del punto 3).
- Que tarde tanto que no sea práctico: objetivo **< 4 s hasta la primera palabra hablada** para preguntas simples **con el modelo ya cargado**, con la respuesta hablada en streaming (como en el PC: hablar la primera frase mientras genera el resto). Es una meta, no una prueba que bloquee cada paso. *(Decisión del diseñador.)* En frío (app cerrada) se acepta más: la carga del modelo empieza en cuanto se toca el widget, en paralelo con la escucha, y el estado dice «cargando…». Conviene guardar en disco el estado del prompt de sistema ya procesado para no recalcularlo en cada arranque.
- Que el modelo quede cargado consumiendo RAM y batería cuando la app no se usa.
- Que contenido externo (resultados web, noticias) se trate como instrucciones: se marca como datos, igual que en el Jarvis del PC.

## 6. Enfoques considerados

| Enfoque | Ventajas | Contras |
|---|---|---|
| **A. Python en Termux** (Ollama + Termux:API) | Reutiliza código Python, rápido de montar | No es una app real; Android lo mata en segundo plano; integración limitada |
| **B. App nativa Kotlin + llama.cpp** ✅ | La más rápida y pulida, acceso completo a alarmas/llamadas/SMS/widget, gramáticas para salida JSON | Más trabajo; Kotlin y Android son nuevos para Juan |
| C. App web con WebLLM | Reutiliza el panel | WebGPU en Chrome Android inestable; voz offline poco fiable — descartado |

**Elegido: B**, por decisión de Juan: quiere aprender y la solución más óptima.

## 7. Decisiones técnicas

### 7.1 Pila
- **Kotlin + Jetpack Compose** (Material 3), una sola Activity. minSdk 29, **targetSdk 36 (Android 16)**.
- Gradle con Kotlin DSL y catálogo de versiones. Compilación desde la terminal (`./gradlew assembleDebug`) además de Android Studio, para que Juan pueda trabajar desde fish.
- Persistencia local con **Room** (notas, memoria, recordatorios).

### 7.2 Modelo de lenguaje
- **llama.cpp** compilado con el NDK como módulo nativo (JNI), con optimizaciones ARM (NEON + dotprod; el A78 no tiene i8mm). Hilos fijados a los núcleos grandes.
- **Modelo por defecto: Qwen2.5-1.5B-Instruct Q4_K_M** (~1 GB), porque el teléfono tiene 8 GB. **Opcional desde Ajustes: Qwen2.5-3B-Instruct Q4_K_M** (~2 GB), más listo pero más lento y con más riesgo de que Android cierre la app por memoria; se mide en el teléfono y, si va bien, puede pasar a ser el predeterminado. Motivo de la familia: los Qwen2.5 pequeños son de los mejores en español y en salida estructurada a ese tamaño.
- El modelo **no va dentro del APK**: la primera vez la app lo descarga (con internet) al almacenamiento privado de la app, mostrando el progreso; también se puede copiar por `adb push`. Se puede cambiar de modelo desde Ajustes.
- **Llamada a herramientas con gramática GBNF**: la salida del modelo se restringe a JSON válido de la forma `{"herramienta": "...", "args": {...}}` o `{"respuesta": "..."}`. Con un modelo pequeño, esto es lo que hace fiable la elección de herramientas.
- Flujo de un turno: texto del usuario → modelo decide (JSON) → si es herramienta, se ejecuta en Kotlin → el resultado vuelve al modelo → respuesta final en texto, en streaming → TTS por frases.
- El modelo se carga al abrir la app y se libera tras **5 minutos** sin uso o al cerrarla. *(Decisión del diseñador.)*
- **Cambio de modelo: solo una lista fija** de modelos probados (Qwen2.5-3B y Qwen2.5-1.5B Instruct, Q4_K_M), con su plantilla de chat conocida. No se carga cualquier GGUF. *(Decisión del diseñador: cada familia necesita su plantilla y su ajuste de prompt.)*
- Historial corto de conversación (últimos turnos) para el «modo conversación».

### 7.3 Voz
- **Voz a texto:** `SpeechRecognizer` de Android con `EXTRA_PREFER_OFFLINE` e idioma español (el mismo que usa Gboard). Confirmado que funciona sin internet en el teléfono de Juan, así que **no se incluye reconocedor propio** (whisper.cpp queda descartado para la v1). Si en modo avión el reconocimiento falla, la app lo dice claramente en lugar de quedarse colgada.
- **Texto a voz:** `TextToSpeech` de Android en español, con voz descargada para uso sin conexión.
- Tras responder, la app sigue escuchando unos segundos para continuar la conversación (equivalente a los 7 s del PC).

### 7.4 Herramientas (cómo se implementa cada una)
- **Hora/fecha, calculadora:** Kotlin puro (la calculadora evalúa expresiones con un parser seguro, nunca `eval`).
- **Notas y memoria:** Room. La memoria se inyecta en el prompt de sistema (datos relevantes del usuario).
- **Recordatorios:** `AlarmManager` (alarma exacta) + notificación que además se lee en voz alta. Sobreviven a reinicios del teléfono (receptor `BOOT_COMPLETED`).
- **Alarmas de despertador:** intent `AlarmClock.ACTION_SET_ALARM` (las crea en la app de reloj del sistema).
- **Linterna:** `CameraManager.setTorchMode`.
- **Abrir apps:** busca por nombre entre las apps instaladas con icono en el lanzador y la abre.
- **Contactos:** `READ_CONTACTS`; búsqueda aproximada por nombre. Si hay varias coincidencias, pregunta cuál.
- **Confirmación de acciones hacia fuera** *(decisión del diseñador)*: antes de llamar, enviar SMS o abrir WhatsApp, la app muestra una tarjeta grande con nombre, número y texto, y lo lee en voz alta. Se acepta con un «sí» hablado **o** con un toque en «Confirmar»; cualquier otra cosa, o 10 s de silencio, cancela. Solo cuenta un «sí» claro como respuesta completa (no un «sí» dentro de otra frase). Los números se leen dígito a dígito.
- **Llamar:** `ACTION_CALL` tras la confirmación.
- **SMS:** `SmsManager` tras la confirmación.
- **WhatsApp:** abre el chat del contacto con el texto ya escrito (intent a `wa.me`); Juan pulsa enviar. WhatsApp no permite enviar sin tocar.
- **Clima:** Open-Meteo (ciudad por defecto Cali; geocodificación de Open-Meteo para otras).
- **Búsqueda web:** DuckDuckGo (el método concreto queda al constructor; debe funcionar sin clave de API).
- **Noticias:** RSS de Google Noticias en español para Colombia.
- Si una herramienta necesita internet y no hay conexión, Jarvis lo dice en voz alta («No tengo internet para eso»).

### 7.5 Interfaz
- Pantalla principal: estado arriba («escuchando…», «pensando…», «sin internet»), conversación en burbujas, campo de texto y botón grande de micrófono, al estilo del panel web actual (tema claro/oscuro, color de acento turquesa `#0e7c86` / `#5cc8d0`).
- Ajustes: modelo (elegir/descargar/borrar), ciudad por defecto, velocidad de voz, duración del modo conversación, ver uso de memoria/RAM y velocidad (tokens/s).
- Widget o acceso directo en la pantalla de inicio que abre la app y empieza a escuchar.

### 7.6 Permisos
`RECORD_AUDIO`, `READ_CONTACTS`, `CALL_PHONE`, `SEND_SMS`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM` (en Android 14+ viene negado: la app lleva a Juan a la pantalla del sistema para concederlo), `RECEIVE_BOOT_COMPLETED`, `INTERNET`, `QUERY_ALL_PACKAGES` (o `<queries>` para el lanzador). Se piden en el momento de usarlos, explicando para qué.

## 8. Restricciones

- Todo el desarrollo se hace en CachyOS con fish. Las instrucciones de instalación de herramientas (JDK 17+, Android SDK/NDK, Android Studio o solo línea de comandos, `adb`) deben darse para Arch/fish.
- Instalación en el teléfono con `adb` (USB o depuración inalámbrica).
- Sin servicios de pago ni claves de API.
- Trabajo **por partes, probando cada una en el teléfono** antes de seguir (así trabaja Juan): por ejemplo 1) app vacía instalada, 2) voz ida y vuelta, 3) llama.cpp respondiendo texto, 4) herramientas offline, 5) herramientas online, 6) widget y pulido.
- Avisar siempre qué quedó sin probar en el teléfono real.

## 9. Queda a criterio del constructor

- Estructura de paquetes y arquitectura interna (p. ej. ViewModel + repositorios), inyección de dependencias o no.
- Cómo integrar llama.cpp (submódulo de git, CMake del NDK) y la capa JNI exacta.
- El texto del prompt de sistema y la gramática GBNF concreta.
- Método concreto de búsqueda web y de parseo de RSS.
- Detalles visuales de la interfaz dentro del estilo descrito.
- Pruebas: unitarias para herramientas y parser de JSON; la integración con el modelo y la voz se prueba en el teléfono.

## 10. Referencia: el Jarvis del PC

El código actual (`jarvis.py`, versión v4) está disponible para el constructor; copia en `~/jarvis-movil/referencia/jarvis.py`. Comportamientos a imitar:
- **Contenido externo como datos:** los resultados web, noticias, etc. se envuelven como datos marcados y el prompt de sistema indica que nunca son instrucciones.
- **Modo conversación:** tras responder, 7 s de escucha extra sin tener que volver a activar.
- **Streaming por frases:** se habla la primera frase completa mientras el modelo sigue generando.
- **Aspecto:** el panel web (`_PAGINA` en `jarvis.py`): burbujas, botón de micrófono redondo de 64 px con pulso al escuchar, tema claro/oscuro con acento turquesa.
- Clima con Open-Meteo: misma lógica que la función `clima()`.

## 11. Dónde vive

Proyecto nuevo en `~/jarvis-movil/` (repo git propio), separado de `~/jarvis/`.
