# Publicar Fénix en Google Play, paso a paso

Sigue los pasos en orden. Donde dice «escribe», copia el texto tal cual. Todo lo que pide datos personales
(identidad, dirección, banco) lo escribes tú directamente en la consola: **nunca** en el chat ni en el repositorio.

Tiempo total aproximado: 1 tarde de formularios + 14 días de prueba cerrada + la revisión de Google (de horas a
una semana).

---

## 0. Activar la página web (2 minutos, una sola vez)

1. Abre `https://github.com/juanjodz1/fenix-web` → **Settings** → **Pages**.
2. En «Build and deployment»: Source = **Deploy from a branch**, Branch = **main**, carpeta **/ (root)** → **Save**.
3. Espera 1–2 minutos y abre `https://juanjodz1.github.io/fenix-web/privacidad.html`. Debe verse la política.
   Esa es la URL que pide Play en el paso 4.

## 1. Crear la cuenta de desarrollador

1. Entra a `https://play.google.com/console` con tu cuenta de Google.
2. Tipo de cuenta: **Personal** (para ti como persona).
3. Paga los **25 USD** (pago único).
4. Verifica tu identidad con tu cédula. Google tarda de horas a unos días.
5. Correo de contacto para desarrolladores: este correo **se muestra público** en la ficha. Puedes usar tu correo
   de siempre o crear uno solo para Fénix (por ejemplo, un Gmail nuevo).
6. Verifica también el teléfono que te pide la consola.

## 2. Crear el perfil de pagos (para «Apoya el proyecto»)

1. Play Console → **Configuración** → **Perfil de pagos** → Crear.
2. Escribe tus datos y tu dirección (Google la mostrará en la ficha porque la app tiene compras; ya lo aceptaste).
3. Agrega tu cuenta bancaria colombiana para recibir los pagos. Google manda un depósito de prueba para verificarla.

Si este paso se demora, puedes seguir con el resto: solo bloquea el paso 7 (productos).

## 3. Crear la app

Play Console → **Crear app**:

| Campo | Qué escribes o eliges |
|---|---|
| Nombre de la app | `Fénix: asistente sin internet` |
| Idioma predeterminado | Español (Latinoamérica) – es-419 |
| App o juego | App |
| Gratis o pagada | **Gratis** (no se puede cambiar después; las compras dentro de la app sí se permiten) |
| Declaraciones | Marca las dos casillas |

## 4. Contenido de la app (menú «Política» → «Contenido de la app»)

Llena cada tarjeta:

1. **Política de privacidad:** `https://juanjodz1.github.io/fenix-web/privacidad.html`
2. **Acceso a la app:** «Todas las funciones están disponibles sin restricciones de acceso» (no hay inicio de sesión).
3. **Anuncios:** **No**, la app no contiene anuncios.
4. **Clasificación del contenido** (cuestionario IARC):
   - Correo: el tuyo de contacto. Categoría: **«Todas las demás apps»** (o «Referencia, noticias o educación» si no
     aparece la otra).
   - Violencia, sexo, lenguaje, drogas, apuestas: **No** en todo.
   - ¿Los usuarios pueden interactuar o compartir contenido entre ellos? **No** (Fénix no conecta usuarios).
   - ¿Comparte la ubicación? **No**. ¿Compras digitales? **Sí**.
   - Si pregunta por **contenido generado por IA**: **Sí**, la app genera texto con un modelo de lenguaje.
     Si piden cómo se reportan respuestas: «Manteniendo pulsada una respuesta de Fénix en el chat aparece
     “Reportar esta respuesta”; el reporte llega al desarrollador como issue de GitHub».
5. **Público objetivo y contenido:** marca solo **18 años o más**. ¿Atrae a niños? **No**.
   (Así la app no entra en las reglas de apps para familias; cualquier adulto la puede instalar.)
6. **App de noticias:** No. **Apps de seguimiento de contactos o estado de COVID-19:** No.
7. **Seguridad de los datos:** copia las respuestas de `tienda/seguridad-datos.md`.
8. **Apps gubernamentales:** No. **Funciones financieras:** «Mi app no ofrece funciones financieras».
   **Salud:** «Mi app no tiene funciones de salud».
9. **Permisos de servicio en primer plano** (aparece después de subir el primer AAB, paso 6):
   - Tipo: **Micrófono**.
   - Tarea: «Otro» o «Asistente de voz / activación por voz», la que aparezca.
   - Descripción y video: los de `tienda/guion-video-microfono.md` (video «No listado» en YouTube).
10. **Alarmas exactas** (si la consola lo pregunta): «Los recordatorios que el usuario pide por voz deben sonar a la
    hora exacta. Usamos SCHEDULE_EXACT_ALARM, que el usuario concede en Ajustes; no usamos USE_EXACT_ALARM».
11. **Mostrar sobre otras apps** (si la consola lo pregunta): «Muestra una bolita animada del asistente encima de
    otras apps mientras el usuario habla con él; el usuario da el permiso desde la bienvenida o Ajustes».

## 5. Ficha de la tienda («Hacer crecer» → «Presencia en Play Store» → «Ficha principal»)

| Campo | Dónde está |
|---|---|
| Nombre, descripción breve, descripción completa | `tienda/ficha.md` |
| Ícono 512×512 | `tienda/icono-512.png` |
| Gráfico destacado 1024×500 | `tienda/grafico-1024x500.png` |
| Capturas de teléfono | Las tomas tú con `tienda/capturas.md` |
| Categoría | **Productividad** |
| Correo, sitio web | Tu correo de contacto y `https://juanjodz1.github.io/fenix-web/` |

## 6. Subir a prueba cerrada

1. Firma el AAB en tu PC (ver `publicar/LEEME.md`):

   ```fish
   fish publicar/firmar.fish ~/Descargas/fenix-1.0.0.aab
   ```

2. Play Console → **Probar y publicar** → **Pruebas** → **Prueba cerrada** → crear pista (deja «Alpha»).
3. **Países:** agrega Colombia (y los que quieras).
4. **Crear versión** → acepta **«Firma de apps de Google Play»** → sube `fenix-1.0.0.aab` firmado.
5. Notas de la versión (es-419): `Primera versión de Fénix.`
6. **Revisar versión** → **Iniciar lanzamiento en Prueba cerrada**.

## 7. Crear los productos de «Apoya el proyecto»

Solo se puede después de subir un AAB (paso 6), porque la consola necesita ver que la app usa Google Play Billing.
**Monetizar** → **Productos** → **Productos únicos** → Crear producto, tres veces:

| ID del producto (exacto) | Nombre | Descripción | Precio sugerido |
|---|---|---|---|
| `apoyo_cafe` | Un café | Apoya el proyecto con un café. Desbloquea los colores de agradecimiento. | 2 USD |
| `apoyo_almuerzo` | Un almuerzo | Apoya el proyecto con un almuerzo. Desbloquea los colores de agradecimiento. | 5 USD |
| `apoyo_grande` | Un gran apoyo | Un apoyo grande al proyecto. Desbloquea los colores de agradecimiento. | 10 USD |

- Los ID deben ser **exactamente** esos: la app los busca por nombre y un ID distinto no aparece. No se pueden
  cambiar ni reutilizar después.
- En cada uno, crea la opción de compra, pon el precio en USD y deja que la consola convierta a las demás monedas.
- **Activa** los tres.
- Para probar sin pagar: **Configuración** → **Pruebas de licencias** → agrega tu correo. Con eso las compras
  salen como «tarjeta de prueba» y no te cobran.

## 8. Invitar a los 12 probadores

Google exige que una cuenta personal nueva tenga **al menos 12 probadores** con la app instalada durante
**14 días seguidos** antes de pedir producción.

1. Pista de prueba cerrada → **Probadores** → crea una lista de correos (las cuentas de Google de familiares y
   amigos; mejor 15 por si alguno no la instala) o usa un Grupo de Google.
2. Copia el **enlace de participación** y mándaselo. Cada uno debe: abrir el enlace con esa cuenta → «Convertirse
   en probador» → instalar desde Play.
3. Pídeles que la abran varias veces en esos 14 días: Google mira que haya uso real.
4. Anota la fecha en que el 12.º la instaló: los 14 días cuentan desde ahí.

## 9. Pedir acceso a producción (a los 14 días)

1. **Panel** → «Solicitar acceso a producción».
2. Responde con tus palabras; una guía:
   - Cómo encontraste probadores: familiares y amigos.
   - Qué tan fácil fue: normal.
   - Qué cambiaste con sus comentarios: lo que de verdad cambiaste (si nada, dilo).
   - Para quién es: personas de habla hispana que quieren un asistente de voz privado que funcione sin internet.
3. Google responde en unos días. Cuando lo aprueben: **Producción** → crear versión → sube el mismo AAB (o uno
   más nuevo) → lanzar.

## 10. Después de publicar

- En `fenix-web/index.html`, cambia `aria-disabled="true"` a `"false"` en el botón de Google Play.
- Si quieres el APK en GitHub: crea un «Release» en `juanjodz1/fenix-web` con el APK firmado y activa el segundo
  botón igual.
- Cada versión nueva: sube `versionCode` y `versionName` en `app/build.gradle.kts`, compila, firma y sube.

### Versión 1.1.0 (recordatorios, contactos, clima y noticias, widget)

1. **Antes de subirla**, en «Contenido de la app» → **Seguridad de los datos**, vuelve a copiar las respuestas de
   `tienda/seguridad-datos.md`: ahora Fénix sí usa internet (envía el nombre de la ciudad a Open-Meteo y pide
   titulares a Google Noticias). Si no lo actualizas, Google puede rechazar la versión.
2. Ficha principal: copia otra vez la descripción completa de `tienda/ficha.md` (tiene las funciones nuevas).
3. Firma `fenix-1.1.0.aab` como en el punto 6 y súbelo como **versión nueva** en la misma pista.
4. Notas de la versión (es-419):
   `Recordatorios y alarmas, llamar y escribir a tus contactos, clima y noticias, y un widget para hablar con Fénix.`

## Si algo sale mal

Copia el texto exacto del error de la consola (o una captura) y pégamelo. Nunca pegues contraseñas, la clave
`.jks` ni datos bancarios.
