# Fénix: Jarvis convertido en app pública y gratis en Google Play — Diseño

Fecha: 2026-12-08 · Autor del pedido: Juan · Estado: listo para aprobar

## Intención (en palabras de Juan)

«Hacerla una app gratis para el público, quizás que de alguna forma me dé monetización, pero nada de anuncios
exagerados.» Y lo que más importa: «que quien la vea y la quiera pueda instalarla fácilmente».

Se elige Google Play porque es la única vía sin fricción para el público general: sin avisos de «origen
desconocido» y con actualizaciones automáticas.

## Objetivos

1. **Publicar en Google Play** la app actual (conversación sin internet, notas, memoria, linterna, abrir apps,
   activación por voz y bolita) con su nueva identidad: **Fénix**.
2. **Que un desconocido la deje funcionando sin ayuda**, con una bienvenida guiada.
3. **Monetización A (elegida por Juan):** todo gratis y completo, más un botón opcional «Apoya el proyecto»
   con pago único. Como agradecimiento desbloquea colores de la bolita.
4. **Pasar la revisión de Google a la primera:** política de privacidad, permisos declarados, video del uso del
   micrófono y licencias en orden.
5. **Arrancar cuanto antes la prueba cerrada obligatoria** (12 probadores durante 14 días). Las funciones
   pendientes del plan base (recordatorios, contactos/llamadas/WhatsApp, clima/búsqueda, widget) llegan después
   como actualizaciones (camino 1, elegido por Juan).

## No objetivos

- Otros idiomas (solo español por ahora).
- iPhone.
- Las tareas 8–11 del plan base: van después, como actualizaciones.
- Suscripciones, o funciones bloqueadas tras un pago.

## Anti-objetivos (si pasa esto, falló aunque funcione)

- Anuncios de cualquier tipo, o pantallas que presionen a pagar.
- Que pagar dé ventaja funcional. El apoyo solo da colores.
- Mandar audio, notas o cualquier dato a un servidor nuestro. No hay analítica ni reportes de errores remotos.
  La promesa de privacidad («todo pasa en tu celular») es el mayor atractivo.
- Cualquier rastro de Marvel: nombre, frases, descripción de la tienda o capturas que digan «Jarvis», «Iron Man»
  o «Friday».
- Que la activación se dispare sola con frecuencia. Un asistente que interrumpe se desinstala.

## Decisiones tomadas en la conversación

| Tema | Decisión |
|---|---|
| Nombre | **Fénix** (tienda, ícono y app; el asistente se presenta como Fénix) |
| Frase de activación | **«Fénix, despierta»**. Prueba con voz sintética: la acepta, y rechaza «Oye Fénix», «despierta que es tarde», «el fénix renace» y «Félix ya despertó». «Félix, despierta» dicho rápido la activó 1 de 2 veces: riesgo aceptado. «félix» **no** puede ser palabra trampa, porque el modelo pequeño ya no reconoce «fénix». |
| Color de la bolita | **Naranja fuego** por defecto. El azul actual pasa a ser color de agradecimiento. |
| Monetización | A: botón «Apoya el proyecto», pago único, desbloquea colores |
| Distribución | Google Play como vía principal; APK en GitHub Releases como vía secundaria |
| Orden | Primero lo necesario para publicar, después el resto como actualizaciones |
| Identificador | `com.fenixasistente.app` (no se puede cambiar una vez publicado) |

## Restricciones encontradas al revisar

- **Licencia de modelos.** Qwen2.5-1.5B-Instruct es Apache 2.0: se puede distribuir y usar con monetización.
  Qwen2.5-3B tiene la «Qwen Research License», que no permite uso comercial. En la versión pública **se quita el
  3B** del catálogo. Las demás licencias son compatibles y se acreditan en una pantalla «Licencias»:
  llama.cpp (MIT), Vosk y su modelo pequeño en español (Apache 2.0).
- **Memoria de 16 KB.** Ya se cumple: las seis librerías nativas del APK actual tienen LOAD con alineación
  0x4000.
- **Micrófono en segundo plano.** Google exige:
  - aviso destacado y consentimiento antes de escuchar en segundo plano,
  - declarar en la consola el servicio en primer plano de tipo micrófono, con un video,
  - formulario de «Seguridad de los datos». La respuesta será «no se recopilan datos», porque nada sale del
    teléfono salvo las descargas de los modelos.
- **Cuenta de Google Play (la hace Juan).** 25 USD de pago único, verificación de identidad y prueba cerrada de
  12 personas durante 14 días antes de producción. Para cobrar dentro de la app hace falta un perfil de pagos
  (comerciante). Google muestra públicamente la dirección del desarrollador cuando la app tiene compras (Juan lo acepta).
- **Firma.** Se usa «Firma de apps de Google Play». La clave de subida la crea Juan en su PC y **nunca pasa por
  el chat ni por el repositorio**.
- **El identificador cambia.** El teléfono la trata como una app distinta de «Jarvis»: las notas, la memoria y
  los ajustes de Jarvis no pasan (Juan empieza de cero). El modelo de 1,1 GB se puede importar con
  la opción «importar» que ya existe, sin volver a descargarlo.

## Qué se construye

### 1. Identidad Fénix
- Cambiar `applicationId` y `namespace` a `com.fenixasistente.app`, y renombrar los paquetes de Kotlin.
- Cambiar todo texto visible al usuario de «Jarvis» a «Fénix». También el prompt del sistema: «Eres Fénix…».
- Nuevo ícono adaptable: un ave fénix o una llama estilizada dentro del anillo, en naranja.
- Notificaciones con los textos nuevos: «Fénix escucha “Fénix, despierta”», etc.
- Versión `1.0.0`, código de versión 1.

### 2. Personalización (sin «Juan»)
- El prompt, los ejemplos de pocas frases y las descripciones de herramientas usan el nombre del usuario
  guardado en Ajustes.
- Hoy el código dice «Juan» en el prompt, en los ejemplos y en `Mensaje.deJuan`. Se cambia por el nombre del
  usuario o por un término neutro (`delUsuario`).
- Las preferencias regionales (Colombia, es-CO primero) se mantienen como predeterminadas porque sirven para
  toda Latinoamérica. La zona horaria sale del teléfono, no de un texto fijo «vive en Cali».

### 3. Frase «Fénix, despierta»
- Nueva gramática del detector: la frase `"fénix despierta"` más palabras trampa que **no** incluyan «félix».
  Primera propuesta (para el constructor): «fénix», «despierta», «despierto», «felipe», «fenicio», «oye»,
  «hoy», «[unk]».
- El aceptador exige ambas palabras seguidas, con el mismo umbral por sensibilidad.
- Actualizar `pruebas-pc/vosk/probar_gramatica.py` con las frases de la prueba de esta conversación.

### 4. Bolita de fuego y colores
- La paleta de `OrbeCanvas` pasa a ser un parámetro: `PaletaBolita` con los colores de núcleo, halo, anillos y
  chispas.
- Paletas:
  - **Fuego** (por defecto: naranjas y amarillos de la imagen de referencia original),
  - **Zafiro** (el azul actual),
  - otras dos de agradecimiento a elección del constructor (por ejemplo, esmeralda y amatista).
- En Ajustes se elige el color. Las bloqueadas muestran un candado y llevan a «Apoya el proyecto».

### 5. Bienvenida para usuarios nuevos
Se muestra la primera vez que se abre la app, hasta completarla, y se puede saltar.
1. **Hola, soy Fénix.** Tu asistente funciona dentro de tu celular, sin mandar nada a internet. ¿Cómo te llamas?
2. **Mi cerebro.** Descargar el modelo (1,1 GB, recomendado por WiFi), con barra de progreso. Opción «Importar
   desde archivo».
3. **Despiértame con la voz (opcional).** Primero el aviso destacado que exige Google: «Fénix escuchará el
   micrófono en segundo plano solo para reconocer “Fénix, despierta”. El audio no sale del teléfono.» Después:
   descargar el detector (40 MB) y pedir los permisos de micrófono y notificaciones.
4. **La bolita (opcional).** Permiso para mostrarse sobre otras apps, con una vista previa de la bolita.
5. **Batería.** Explicación y botón para quitar la restricción de batería (muy importante en Motorola, Xiaomi y
   Samsung).

Lo que ya existe en Ajustes se reutiliza. La bienvenida solo lo ordena y explica.

### 6. «Apoya el proyecto» (Google Play Billing)
- Tres productos de pago único, no consumibles, con estos identificadores: `apoyo_cafe` (~2 USD),
  `apoyo_almuerzo` (~5 USD) y `apoyo_grande` (~10 USD). Juan fija los precios finales en la consola.
- Tener cualquiera de los tres = «apoyador»: se desbloquean todos los colores. Se comprueba al abrir la app
  (consultar compras). Sin conexión, se recuerda el último estado conocido.
- Pantalla con un tono humilde: quién hace la app, que es gratis y lo seguirá siendo, y gracias.
- Sin Google Play (APK de GitHub) o si Billing falla: el botón se oculta y la app sigue completa.
- **Sin probar hasta subirla a la consola.** Billing solo funciona con la app subida a una pista de prueba.

### 7. Lo que exige la tienda
- **Política de privacidad** en español: qué datos se guardan (solo en el teléfono), qué se descarga y de dónde
  (Hugging Face, alphacephei.com), permisos y para qué sirven, compras procesadas por Google. Se publica en
  GitHub Pages desde `juanjodz1/fenix-web`.
- **Pantalla «Acerca de»:** versión, enlace a la política de privacidad, licencias de terceros y contacto.
- **Ficha de la tienda (la entrego yo):**
  - título,
  - descripción corta (80 caracteres) y larga, sin nombrar a Marvel,
  - gráfico destacado de 1024×500,
  - ícono de 512×512,
  - guion para el video de la declaración del micrófono.

  Las capturas las toma Juan en su teléfono, siguiendo una lista que le doy.
- **Compilación de publicación:**
  - `bundleRelease` (AAB) sin firmar desde aquí, que Juan firma en su PC con `jarsigner` y su clave de subida,
    con comandos fish completos;
  - o, si lo prefiere, configuración para compilar y firmar en su PC.

  R8/minify **apagado** en la 1.0, para no romper JNA (Vosk) ni JNI (llama.cpp).
- **Guía paso a paso para Juan** (README nuevo «Publicar»):
  1. Crear la cuenta.
  2. Crear el perfil de pagos.
  3. Crear la app.
  4. Llenar los formularios (contenido, seguridad de datos, servicio en primer plano).
  5. Subir a prueba cerrada.
  6. Invitar a los 12 probadores (lista de correos o grupo de Google).
  7. A los 14 días, pedir acceso a producción.

## Cómo se prueba

- Pruebas unitarias para:
  - personalización del prompt con el nombre,
  - gramática y aceptador de la nueva frase,
  - selección de paleta y bloqueo por estado de apoyador,
  - lógica de la bienvenida (qué paso sigue y cuándo se marca como completada),
  - estado de apoyador (compras → desbloqueo; sin Billing → oculto).
- Prueba con voz sintética de «Fénix, despierta» en el PC.
- En el teléfono de Juan (paso a paso, como siempre):
  - instalación limpia con la bienvenida,
  - frase de activación con voz real,
  - bolita naranja.
- La compra se prueba en la pista de prueba cerrada, con cuentas de prueba de licencia.

## Antes de empezar

El plan «Oye Jarvis» tiene pendiente su revisión final de todo el código. Se hace antes del cambio de nombre,
para revisar ese código con los nombres que tenía al escribirse.

## Lo que queda a criterio del constructor

- Diseño exacto del ícono y de las paletas de agradecimiento.
- Las palabras trampa finales, según la prueba con voz sintética.
- Textos de la bienvenida y de «Apoya» dentro del tono descrito.
- Cómo se organiza el código de Billing (envoltorio con interfaz para poder probarlo con un falso).

## Respuestas de Juan (antes preguntas abiertas)

1. **«Apoya» va en la 1.0.** Juan acepta que su dirección física aparezca en la ficha de Google Play. La escribe él
   mismo en el perfil de pagos de la consola; no se guarda en el repositorio ni en la app.
2. **Sin migración.** Juan empieza de cero en Fénix; no se pasan notas, memoria ni ajustes de Jarvis.
3. **GitHub.** Código en `juanjodz1/f-nix` (privado; rama `main`). Página pública en `juanjodz1/fenix-web` con
   GitHub Pages: política de privacidad, página de la app y APK descargable (vía secundaria).
