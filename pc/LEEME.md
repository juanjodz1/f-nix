# Fénix para PC — etapas 1 a 4

Fénix vive como una bolita de fuego en una esquina, siempre encima y en todos los escritorios. Un clic abre la
conversación. En esta etapa se le **escribe** (la voz llega en la etapa 2). Todo lo que piensa ocurre en tu PC.

Sabe: subir/bajar/silenciar el volumen, abrir apps, pausar/seguir/anterior y «¿qué suena?», calcular, «recuerda
que…», notas, recordatorios (notificación de GNOME), clima y noticias.

## Instalar (una sola vez)

En una terminal (fish):

```fish
cd ~/f-nix
git pull
fish pc/instalar-llama.fish
```

El script pide tu contraseña para instalar unos paquetes (cmake, Vulkan, shaderc) y compila llama-server, el
programa que mueve el modelo con tu GTX 1070 usando **Vulkan**. Tarda unos minutos.

## Abrir Fénix

```fish
fish ~/f-nix/pc/fenix.fish
```

La primera vez: clic en la bolita → **Descargar modelo** (4,7 GB, una sola vez). Cuando termina, el modelo se carga
solo (unos segundos). En ⚙ puedes poner tu nombre, tu ciudad y «Abrir Fénix al iniciar sesión».

## Qué probar (y qué debería pasar)

1. **Bolita:** aparece abajo a la derecha, redonda, sin cuadro negro. Se arrastra. Te sigue al cambiar de escritorio.
2. **Globo:** clic en la bolita lo abre encima; ✕, Esc o otro clic lo cierran.
3. **Volumen:** «sube el volumen» → «Volumen al N %». «pon el volumen en 30», «silencia», «activa el sonido».
4. **Apps:** «abre Firefox», «abre la calculadora» → se abre.
5. **Música** (con Spotify o un video de YouTube sonando): «pausa la música», «siguiente canción», «¿qué canción es
   esta?» → título y artista. Sin nada abierto: «No hay nada sonando.»
   **Llegué a casa:** «Fénix, llegué, vamos a jugar Counter Strike» → saluda («¡Bienvenido, Juan! Buenas tardes.»),
   pone Spotify (lo abre si hace falta) y abre el juego de Steam. Solo «llegué» → pregunta «¿A qué jugamos?» y
   durante 30 s tu respuesta corta es el juego («nada» no abre nada).
6. **Calcular:** «cuánto es 15 por 23» → 345.
7. **Recordatorio:** «recuérdame en 2 minutos mirar la estufa» → a los 2 minutos sale una notificación de GNOME y
   Fénix lo dice en voz alta y sale el aviso de GNOME (el globo ya no se abre solo).
8. **Memoria:** «recuerda que mi color favorito es el azul» y luego «¿qué sabes de mí?».
9. **Clima:** «¿qué clima hace en Cali?».
10. **Una sola copia:** abre Fénix otra vez en otra terminal → dice «Fénix ya está abierto.» y no abre otra bolita.
11. **Ajustes:** ⚙ → «Abrir Fénix al iniciar sesión: Sí», cierra sesión y vuelve a entrar → la bolita aparece sola.

Si algo falla, copia lo que dice la terminal (y si es el modelo, el final de
`~/.local/share/fenix/llama-server.log`) y pásamelo.

## Etapa 2 · Voz

### Instalar la voz (una sola vez)

```fish
cd ~/f-nix
git pull
fish pc/instalar-voz.fish
```

Compila `whisper-server` (oír) y baja el modelo de whisper (~550 MB), la voz de Piper (hablar) y el modelo de Vosk
(«Fénix, despierta»). Tarda unos minutos. Si se corta, córrelo otra vez: salta lo que ya está bien. Al final dice
«Listo.»: cierra Fénix (⚙ → Cerrar Fénix) y ábrelo otra vez con `fish pc/fenix.fish`.

En ⚙ Ajustes, la línea «Voz:» debe decir «lista». Si dice «Me falta la voz…», vuelve a correr el instalador y
pásame el error.

### Qué probar (y qué debería pasar)

1. **Micrófono 🎤:** abre el globo, toca 🎤 (se pone naranja) y di «sube el volumen» → lo escribe, lo hace y te lo
   dice en voz alta. Luego tienes 7 segundos para decirle otra cosa sin tocar nada.
2. **«Fénix, despierta»** con el globo cerrado y sin música → suena un pitido y escucha (el globo sigue cerrado: solo
   se abre con un clic en la bolita).
   Repite con música sonando a volumen normal.
3. **Atajos:** ⚙ → «Crear atajos Super+F y Super+J» → «Listo: Super+F para hablarme y Super+J para la pantalla
   grande.». Cierra el globo y aprieta Super+F → escucha sin abrir el globo. Si aprietas Super+F mientras escucha, deja de escuchar.
4. **Callarlo:** hazle una pregunta larga («cuéntame un chiste largo») y, mientras habla, aprieta Super+F → se calla
   en el acto y te escucha. (Tocar 🎤 mientras habla solo lo calla.) «Fénix, despierta» no sirve para cortarlo:
   mientras conversa, Fénix no escucha la frase, para no oírse a sí mismo.
5. **Que no se active solo:** deja 10 minutos un video, la TV o música con gente hablando y cuenta cuántas veces se
   activó sin que lo llamaras. Pásame el número.
6. **Memoria de la tarjeta:** con una pregunta ya respondida por voz (modelo y whisper cargados), en otra terminal:
   `nvidia-smi` → la memoria usada debe quedar por debajo de 8 GB (8192 MiB).
7. **Ajustes:** «Responder en voz alta: No» → responde solo por escrito. «Escuchar «Fénix, despierta»: No» → ya no
   se despierta con la frase (🎤 y Super+F siguen funcionando).

### Si no te oye bien

- Si «Fénix, despierta» no lo despierta: ⚙ → Sensibilidad **Alta**. Si se despierta solo: **Baja**.
- Si 🎤 dice «No pude usar el micrófono…»: revisa en Configuración → Sonido que el micrófono correcto esté elegido,
  y prueba en una terminal `pw-record --rate 16000 --channels 1 prueba.wav` (habla, Ctrl+C) y `pw-play prueba.wav`.
- Si se demora en entender: la primera vez carga whisper en la tarjeta (unos segundos); después es más rápido. Tras
  30 minutos sin usarlo lo suelta para liberar memoria.
- Para errores, pásame el final de `~/.local/share/fenix/whisper-server.log` o `~/.local/share/fenix/piper.log`.

## Etapa 3 · Tu pantalla

### Instalar (una sola vez)

```fish
cd ~/f-nix
git pull
fish pc/fenix.fish
```

En el globo sale «Para ver tu pantalla me falta una pieza (853 MB)»: toca **Bajar**. Al terminar, Fénix reinicia el
modelo solo la próxima vez que le preguntes por la pantalla (esa vez tarda un poco más).

### Qué probar (y qué debería pasar)

1. Abre algo con texto (una página, un error en la terminal) y pregúntale, escrito o en voz: «¿Qué dice esto?».
   La bolita y el globo desaparecen un instante, vuelven, y Fénix responde mirando la pantalla.
2. La primera vez GNOME pide permiso para la foto: dale **Permitir**. Las siguientes no pregunta.
3. Si le das **No** (o cierras el aviso): «GNOME no me dejó ver la pantalla…».
4. Otras frases: «¿qué hay en mi pantalla?», «explícame este error», «lee la pantalla», «¿qué es esto?».
5. La foto no se guarda: GNOME la deja un momento en Imágenes y Fénix la borra apenas la lee.
6. **Modo pantalla:** después de una respuesta sobre la pantalla, arriba del globo sale «👁 Mirando tu pantalla».
   Mientras esté, cada cosa que le digas («¿y ahora?», «¿y esto otro?») toma una foto nueva. Las órdenes claras
   («pon música», «sube el volumen») se hacen sin foto. Se apaga con la ✕ de esa cinta, al cerrar el globo, o solo a
   los 2 minutos sin hablarle.

Prueba suelta, sin abrir Fénix: `./gradlew :pc:probarCaptura` (deja la foto en `/tmp/fenix-captura.png`).

## Etapa 4 · Búsquedas

```fish
cd ~/f-nix
git pull
fish pc/fenix.fish
```

1. «Busca trucos de Minecraft» (o «búscame…», «busca … en Google»): se abre Firefox con la búsqueda.
2. Una pregunta de datos: «¿cuándo sale Hollow Knight Silksong?», «¿cómo le gano a Malenia en Elden Ring?».
   Fénix busca en DuckDuckGo, lee la primera página y responde corto, diciendo de qué página lo sacó.
3. Si DuckDuckGo no deja buscar: «DuckDuckGo no me dejó buscar ahora. ¿Te lo abro en Firefox?…».
4. Las noticias siguen igual: «dame las noticias de videojuegos».

Solo sale a internet lo que buscas y las páginas de los resultados.

## Prueba del modelo (opcional)

Comprueba qué herramienta elige el modelo en 10 frases y cuánto tarda:

```fish
cd ~/f-nix
env FENIX_SERVIDOR=$HOME/.local/share/fenix/llama/llama-server FENIX_MODELO_PC=$HOME/.local/share/fenix/modelos/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf ./gradlew :pc:test --tests '*Integracion*' -i | grep -E '→|Tiempo|FAILED'
```

## Dónde guarda las cosas

- Modelo, llama-server y tus notas/recordatorios: `~/.local/share/fenix/`
- Voz (whisper, Piper, Vosk): `~/.local/share/fenix/voz/`
- Ajustes: `~/.config/fenix/ajustes.json`
- Contactos: `~/.config/fenix/contactos.json` (solo tu usuario puede leerlo)

## Etapa 5 · Tus archivos

Fénix revisa, limpia y ordena tus carpetas. Te dice primero qué va a hacer (en voz corta y con la lista en el globo)
y solo lo hace con tu «sí», menos en este caso: **mover, renombrar u organizar archivos sueltos** entre Documentos,
Descargas, Imágenes, Música, Videos y Escritorio lo hace al momento y te dice lo que hizo (solo si la orden la diste tú
y no hay texto ajeno en la conversación). Sigue preguntando si hay que crear una carpeta (también al organizar), si es
una carpeta o un enlace, o si toca la papelera, la carpeta Pública, la de plantillas, la de notas o una sincronizada
(Dropbox, Nextcloud, ownCloud, Google Drive, OneDrive, MEGA, Syncthing).
Ojo: no detecta un programa de sincronización que no deje ninguna marca en la carpeta (p. ej. un cliente de OneDrive que
sincronice Documentos directamente).

Lo que borra va a la **papelera** de GNOME. «deshaz» deshace las últimas 10 operaciones, una cada vez (aunque hayas
cerrado Fénix). Deshacer un movimiento de sueltos también va al momento; si devuelve algo fuera de esas carpetas, saca algo
de la papelera o quita lo creado, primero pregunta.

Nunca toca: nada fuera de tu carpeta personal, carpetas ocultas (las que empiezan con punto) ni carpetas de
proyectos (las que tienen `.git`, como `~/f-nix`), ni las carpetas que contienen una de esas.

Para probarlo, mejor con una carpeta de prueba primero:

```fish
mkdir -p ~/Descargas/prueba-fenix; cd ~/Descargas/prueba-fenix
echo hola > foto.jpg; cp foto.jpg "foto (1).jpg"; touch vacio.txt; echo x > peli.mkv.part; echo doc > informe.pdf
```

1. Di **«revisa mis archivos»** → «Revisando tus archivos.» y luego cuántos repetidos y cuánta basura encontró; en el
   globo, la lista. Di «no» para cancelar, o «sí» para mandarlos a la papelera.
2. **«deshaz»** → vuelven a su sitio (míralo en Archivos).
3. **«organiza la carpeta prueba-fenix»** → propone ordenar en Imágenes, Documentos… Di «sí» y luego «deshaz».
4. **«mueve informe a Documentos»**, **«cámbiale el nombre a informe por reporte»** → con un archivo suelto lo hace sin
   preguntar; **«deshaz»** dos veces deshace las dos.
5. **«borra peli.mkv.part»** (o «manda X a la papelera») → pregunta y la manda a la papelera.
6. **«crea una carpeta Facturas en Documentos»**, **«crea un archivo lista con leche, pan y huevos»**.
7. Si dos archivos se llaman parecido, pregunta «¿Cuál?»: responde «el primero» / «el 2».

## Idiomas · español, italiano, francés e inglés

Fénix entiende y responde en el idioma en que le hables. Si le hablas en inglés, contesta en inglés y con voz
inglesa; si luego le hablas en español, vuelve al español. Una palabra suelta («ok», «sí», «yes») no le cambia el
idioma: sigue en el que iba.

### Instalar las voces (una vez más)

Las voces de italiano, francés e inglés son unos 250 MB más. Corre otra vez el instalador de la voz (lo que ya tienes
no se vuelve a bajar):

```fish
fish ~/f-nix/pc/instalar-voz.fish
```

Si falta la voz de un idioma, Fénix contesta con la voz española y te lo dice en el chat una sola vez.

### Qué probar (y qué debería pasar)

1. En cada idioma, una pregunta y una orden:
   - inglés: **«what time is it in Tokyo?»**, **«turn the volume up»**;
   - francés: **«quel temps fait-il à Paris ?»**, **«mets la musique en pause»**;
   - italiano: **«che ore sono a Roma?»**, **«alza il volume»**.
   Responde en ese idioma, con la voz de ese idioma.
2. Di una frase en francés y luego **«ok»** → sigue en francés.
3. **«delete user1.dat»** → pregunta en inglés «Move user1.dat to the trash?»; contesta **«yes»** → la manda a la
   papelera. (Con «no» o cualquier otra cosa, cancela.)
4. Escribe en inglés en la caja del chat (**«what's on my screen?»**) → responde en inglés.

Lo que sigue en español: la ventana (botones, ajustes, la línea de estado) y la palabra para despertarlo, «Fénix».
Los recordatorios suenan en el idioma del momento («Reminder: comprar pan»), pero el texto va tal cual lo dictaste.

## Etapa 7 · Correo (primera parte: escribir y enviar)

Como en los videos de «Jarvis»: le pides un correo y Fénix lo redacta, te lo muestra y solo lo envía si dices «sí».

1. Una sola vez, en tu cuenta de Google: activa la verificación en dos pasos y crea una **contraseña de aplicación**
   en https://myaccount.google.com/apppasswords (16 letras; no es tu contraseña normal).
2. En una terminal: `fish ~/f-nix/pc/configurar-gmail.fish`. Te pide tu dirección y esa contraseña y las guarda en el
   llavero de GNOME (no en archivos). **Nunca la pegues en un chat.**
3. Guarda tus contactos (ver «Contactos», abajo): «Fénix, guarda el correo de mi jefe: jefe arroba empresa punto com».

Qué probar (mándate el primero a ti mismo):
- «Escríbeme un correo a mí diciendo hola» → va a la cuenta que configuraste; el globo muestra Para, Asunto y el
  texto; Fénix lee a quién va y pregunta «¿Lo envío?». Di «sí» → «Enviado.» y te llega el correo.
- Responde «no» → no se envía nada.
- «Escríbele a mi jefe que hoy no puedo ir porque estoy enfermo» (con «mi jefe» en tus contactos) → dice «Envío el
  correo a tu jefe en 10 segundos; di "cancela" para pararlo.» Cualquier palabra o el botón Cancelar lo paran.
- Una dirección que no está en tus contactos → la tarjeta dice «⚠ Dirección nueva: revísala» y pide «sí».
- Alguien que no está en tus contactos → «No sé el correo de …» y cómo guardarlo.

Todavía no: leer, resumir, buscar ni borrar correos (siguiente parte de la etapa 7).

## Contactos

Fénix solo escribe a quien está en tu lista o a una dirección que digas en la misma orden. Ya **no** saca direcciones de
lo que recuerda de ti (`Sobre mí.md`).

- **Por voz:** «Fénix, guarda el correo de mamá: mamá arroba gmail punto com» → deletrea la dirección y pide «sí».
- **A mano:** ⚙ → «Contactos»: se ven, se borran y se añaden.
- **Los que ya tenías en tus notas:** «Fénix, pasa los correos a contactos» → lee la lista y pide «sí». No pisa los que
  ya están. La primera vez que abre, si encuentra alguno, te lo dice.
- **Sin «sí»:** solo a un contacto nombrado entero («Ana» no basta para «la mamá de Ana»), con la orden dada directamente (no en los 7 s de seguimiento) y sin textos de fuera
  en la conversación; aun así espera 10 s por si quieres cancelar.
- Después de leer algo de fuera (web, pantalla, notas, «qué sabes»…), Fénix pide «sí» para todo hasta que pasen 10 minutos sin hablarle.
- A una dirección nueva dicha con nombre («escríbele a Ana a ana@ejemplo.com …»), tras enviarlo ofrece guardarla.

## Pantalla grande (Super+J)

El globo solo se abre con un clic en la bolita. Para ver a Fénix en grande, como en los videos de «Jarvis»:

1. Si ya habías creado el atajo antes, vuelve a tocar ⚙ → «Crear atajos Super+F y Super+J» (crea el nuevo).
2. Aprieta **Super+J** → la pantalla se oscurece con el orbe de fuego al centro, la hora arriba a la derecha y
   «F É N I X · EN LÍNEA» arriba a la izquierda. La bolita de la esquina se esconde mientras tanto.
3. Clic en el orbe y habla → el orbe cambia (escuchando, pensando, hablando); abajo sale lo que dijiste y lo que
   respondió.
4. Pídele algo que necesite tu «sí» (un correo, mover archivos) → la tarjeta sale bajo el orbe con «Sí, hazlo» y «No».
5. **Esc** o **Super+J** otra vez → se cierra y vuelve la bolita.

Si Super+J ya lo usa otra cosa en tu GNOME, cámbialo en Configuración → Teclado → Atajos personalizados.

## Navegador con Claude

Como en el video de «Jarvis» que maneja el navegador: le pides una tarea y Fénix abre su propio Chromium, Claude (en la
nube) lo maneja paso a paso y al final Fénix te dice el resultado.

**Con tu plan Pro (por defecto).** El navegador y el escritorio usan Claude Code con tu cuenta Pro, igual que la mejora
automática: no se paga aparte, pero gasta el cupo de tu plan (el mismo que usas en claude.ai).

1. Si no tienes Chromium: `sudo pacman -S chromium`.
2. Una sola vez, instala Claude Code y entra con tu cuenta Pro (los comandos están en «Que Fénix se mejore solo», más
   abajo): `claude`, entras y sales con `/exit`. Sin eso Fénix dice «Claude Code no tiene tu sesión iniciada…».

Por cada tarea Fénix lanza `claude -p` en una carpeta temporal vacía (que borra al terminar), sin terminal, archivos ni
web, sin tus ajustes, hooks ni plugins de Claude Code, y solo con las herramientas de Fénix (clic, escribir, tecla,
captura…, servidas en 127.0.0.1 con una clave nueva por tarea). Las preguntas «¿Puedo hacer esto…?» y la regla del
Enter las hace Fénix, no Claude. Si llegas al límite del plan: «Llegaste al límite de uso de tu plan de Claude; prueba
más tarde.»

**Con clave de API (opcional, se paga aparte).** En ⚙ marca «Usar clave de API para el escritorio y el navegador».
Una sola vez: crea una clave en https://console.anthropic.com («API Keys», empieza por `sk-ant-`) y pon un límite de
gasto mensual en «Limits». Luego, en una terminal: `fish ~/f-nix/pc/configurar-claude.fish`. La guarda en el llavero
de GNOME (no en archivos). **Nunca la pegues en un chat.** Con la casilla marcada, en ⚙ → «Claude (navegador)» eliges
el modelo: Opus 5.5 (el mejor, por defecto), Sonnet 5.5 (la mitad de precio) o Haiku 5.5 (muy barato, menos hábil), y
Fénix dice al final lo que costó. Si la cuenta no tiene saldo: «La cuenta de la API de Claude no tiene saldo.»

Qué probar:
- «Usa el navegador para ver el precio del dólar hoy» → dice «Voy al navegador.», se abre una ventana de Chromium que se
  mueve sola, y al final Fénix dice el resultado (con clave de API, también el costo, p. ej. «(≈ US$ 0.12)»).
- «Entra a wikipedia y busca Cali», «navega a youtube.com», «juega 2048».
- Algo que pida pagar, enviar un formulario o iniciar sesión → Fénix pregunta «¿Puedo hacer esto: …?». Con «no» la tarea
  para ahí y no se hace nada más.
- Cierra la ventana de Chromium a mitad de tarea → «Cerraste el navegador; paré la tarea.» La siguiente tarea abre uno
  nuevo.
- Una tarea muy larga para a los 40 pasos y dice hasta dónde llegó.

Qué viaja a la nube: la tarea que dijiste y lo que se ve en ese Chromium (texto de las páginas y capturas). El Chromium
de Fénix usa un perfil vacío que se borra al cerrar: no tiene tus cuentas ni contraseñas, ni ve tu Firefox.

Costo: con el plan Pro, nada aparte (gasta cupo del plan; las capturas gastan más). Con clave de API, cada tarea cuesta
según cuántos pasos dé; lo dice al final. Las sencillas suelen ser centavos con Opus; con Haiku, mucho menos. El límite
de gasto de console.anthropic.com es tu seguro.

## Memoria en Obsidian

Lo que Fénix anota y lo que sabe de ti vive ahora en una carpeta de Obsidian que puedes ver y corregir.

1. Si no tienes Obsidian: `sudo pacman -S obsidian`.
2. Abre Fénix una vez: crea `~/Obsidian/Fénix` y pasa ahí tus notas y datos de antes (deja una copia del archivo viejo
   en `~/.local/share/fenix/datos.json.antes-de-obsidian`).
3. En Obsidian: «Abrir carpeta como vault» → `~/Obsidian/Fénix`.

Qué hay en el vault:
- `Notas/`: una nota por archivo, p. ej. `2026-12-16 comprar leche.md`. Las que escribas tú ahí también cuentan.
- `Sobre mí.md`: lo que Fénix recuerda de ti, una línea `- …` por dato. Puedes corregir o borrar líneas y poner títulos;
  Fénix solo lee las que empiezan por `- `.

Qué probar:
- «Anota que tengo que comprar leche» → aparece un archivo nuevo en `Notas/`.
- «Recuerda que mi perro se llama Rocky» → aparece una línea al final de `Sobre mí.md`.
- Cambia en Obsidian «Rocky» por «Toby» y pregúntale «¿cómo se llama mi perro?» → dice Toby.
- «Léeme mis notas» y luego «borra la nota 1» → el archivo va a la papelera (se puede recuperar).

Para usar otra carpeta: ⚙ → «Carpeta de Obsidian». Nada del vault viaja a la nube. Los recordatorios no están en
Obsidian (siguen como antes).

## Copia de tus recuerdos

Una vez al día (al abrir Fénix y luego cada hora mientras está abierto) guarda un zip con tus recuerdos,
`Fénix-AAAA-MM-DD.zip`. Lleva la carpeta del vault entera, tus recordatorios (`datos.json`), tus ajustes
(`ajustes.json`) y tus contactos (`contactos.json`). No lleva modelos, voces, registros ni ninguna clave.

**Las copias no van cifradas:** quien tenga la USB puede leer tus notas y tus contactos.

### Elegir la carpeta en la USB

1. Conecta la USB y crea en ella una carpeta, p. ej. «Fénix». Tiene que existir: Fénix nunca la crea.
2. ⚙ → «Carpeta de respaldo» y escribe su ruta, p. ej. `/run/media/<usuario>/<USB>/Fénix`.

Si la USB no está conectada (o dejas el campo vacío), la copia queda en `~/.local/share/fenix/respaldos/` y Fénix
te lo dice una vez al día. Cuando la USB vuelve, Fénix le pasa las copias que le faltan. En cada carpeta se guardan
las 7 más nuevas y, de las anteriores, una por semana durante 4 semanas.

### Qué probar (y qué debería pasar)

- «Fénix, haz una copia de mis recuerdos» (o «respalda mis recuerdos») → «Listo, copié tus recuerdos en la USB.»
- «Fénix, recupera mis recuerdos de ayer» (o «de anteayer», «del 20 de diciembre», o sin fecha = la última) →
  pregunta antes de tocar nada. Con «sí» guarda una copia de cómo están ahora, restaura, y Fénix se reinicia. Las
  notas que sobran van a la papelera, no se borran.
- «Fénix, deshaz la recuperación» → pregunta y vuelve a como estaba antes de la última recuperación.

Las copias de «cómo estaba antes de recuperar» se llaman `Fénix-antes-de-recuperar-*.zip`; se guardan las 3 más
nuevas en cada carpeta.

Recuperar una copia vieja devuelve también los recordatorios, ajustes y contactos de ese día (los recordatorios que ya habías
hecho pueden anunciarse como perdidos), salvo la carpeta de notas y la de respaldo, que se quedan como están.

Si pides una copia y ya había una de hoy, la anterior se guarda como `Fénix-antes-de-copiar-*.zip` (las 3 más nuevas
en cada carpeta). Si la carpeta de notas es toda tu carpeta personal, Fénix no copia ni recupera: elige en ⚙ una
carpeta solo para las notas.

## Escritorio con Claude

Como el navegador con Claude, pero en tu escritorio de verdad: Claude ve tu pantalla y mueve el ratón y el teclado de
GNOME hasta terminar la tarea. Como el navegador, usa Claude Code con tu plan Pro (o la clave de API si marcaste la
casilla en ⚙).

1. Para escribir tildes, ñ y emoji: `sudo pacman -S wl-clipboard` (Fénix los pega por el portapapeles y luego te deja
   el tuyo como estaba).
2. Prueba el permiso sin gastar nada: `cd ~/f-nix; and ./gradlew :pc:probarControl`. GNOME pregunta si dejas
   controlar el ratón y el teclado: marca **«Recordar»** y acepta. El ratón va al centro y luego arriba a la izquierda.
   Desde ahí GNOME no vuelve a preguntar (el permiso queda en `~/.local/share/fenix/escritorio-permiso`).

3. Leer la pantalla como texto (solo con el plan Pro): Claude lee primero el árbol de accesibilidad de GNOME
   (ventanas, botones, campos, cada uno con un número) y usa capturas solo si no basta; gasta mucho menos del plan.
   Las apps GTK (Archivos, Ajustes, Calculadora, Texto) ya se leen. Firefox y Chromium solo se describen con la
   accesibilidad encendida: `gsettings set org.gnome.desktop.interface toolkit-accessibility true` (y reabrirlos);
   Chromium además con `--force-renderer-accessibility`. Si no se puede leer, Claude sigue con capturas.

Qué probar:
- «Usa el escritorio para abrir la calculadora y sumar 2 más 2» → dice «Voy al escritorio.», la bolita se esconde y
  arriba aparece la barra «🔥 Fénix está usando el PC · paso N · di «Fénix, para»». Al final la barra se va, vuelve la
  bolita y Fénix dice el resultado (con clave de API, también el costo).
- «Hazlo en el PC: crea una carpeta llamada Pruebas en Documentos», «use the computer to open the settings».
- Di **«Fénix, para»** (o haz clic en la barra) a mitad de tarea → suelta todo y dice «Paré.».
- Algo delicado (borrar, la terminal, la configuración del sistema, enviar o pagar) → Fénix pregunta «¿Puedo hacer
  esto: …?». Con «no» para ahí.
- Si GNOME te muestra que alguien controla el PC y lo cortas desde ahí → «Cortaste el control desde GNOME; paré.»
- Si niegas el permiso de GNOME → «Necesito tu permiso de GNOME para usar el ratón y el teclado.» (sin gastar nada).
- Antes del primer Enter de la tarea (en el escritorio y en el navegador) Fénix pregunta «¿Puedo hacer esto: Pulsar
  Enter: …?» con lo último que escribió; con tu «sí», los siguientes Enter de esa tarea ya no preguntan.

Seguridad: la regla del Enter no cubre un clic (ni `pulsar_elemento`) en un botón «Enviar» ni el texto pegado en una terminal; para eso Claude
sigue pidiendo permiso con sus propias reglas.

Qué viaja a la nube: la tarea que dijiste y fotos de tu pantalla en cada paso. Las fotos viven solo en memoria, nunca
en el disco. Mientras Fénix trabaja, no toques el ratón ni el teclado.

Costo: más que el navegador, porque los pasos mandan fotos de la pantalla. Con el plan Pro gasta más cupo; con clave
de API una tarea sencilla con Opus suele costar de 10 a 50 centavos de dólar, lo dice al final, y el límite de gasto de
console.anthropic.com es tu seguro.

## Tu panel y tus agentes

Fénix abre tu panel de Claude, te lee el día y les pregunta a tus agentes. Solo lee y contesta: no publica, no programa
ni cambia nada.

Cada mañana, la tarea que actualiza el panel deja el resumen en un borrador de tu Gmail con el asunto `FENIX-PANEL`. No
se envía a nadie. **No lo borres ni lo envíes.** Fénix lee solo ese borrador.

Necesitas dos cosas que quizá ya tienes: Gmail configurado (ver «Etapa 7 · Correo») y, para los agentes, Claude Code con
tu cuenta Pro (ver «Que Fénix se mejore solo»).

Qué probar:
- «Fénix, abre mi panel» → se abre en Firefox.
- «Fénix, ¿qué tengo hoy?» → lee lo que sale hoy y lo que tienes que decidir. Si el resumen es de otro día, lo avisa.
- «Fénix, pregúntale a Contenido qué video hago primero en enero» → dice «Le pregunto a Contenido.» y luego lee la
  respuesta. También «pregúntale a Datos …» y «pregúntale al Asistente …».
- En los 10 minutos siguientes: «pregúntale a Contenido que lo haga más corto» → recuerda lo último que hablaron.

Abrir el panel y leer el día no gasta cupo. Cada pregunta a un agente gasta un poco del cupo de tu plan Pro, y a Claude
le llegan tu pregunta y los datos del panel. Sin internet, Fénix usa el último resumen que leyó; lo guarda en
`~/.local/share/fenix/panel.txt`. Lo que hablas aquí con los agentes no aparece en las conversaciones del panel.

## Que Fénix se mejore solo

Le pides a Fénix un cambio de sí mismo, te repite lo que entendió y pregunta antes de empezar. Con tu «sí», Claude Code
lo programa en una copia aparte. Fénix lo prueba y, si todo está bien, lo instala solo, se reinicia y te dice qué cambió.

Instalación (una sola vez):

```fish
sudo pacman -S --needed bubblewrap
curl -fsSL https://claude.ai/install.sh | bash   # instalador oficial de Claude Code
claude                                           # entra con tu cuenta Pro (no con clave de API) y sal con /exit
```

Usa tu cuenta Pro, nunca una clave de API: Fénix le quita a Claude Code cualquier clave que encuentre, así que una
mejora no cobra aparte. Sí gasta el cupo de tu plan Pro (el mismo que usas en claude.ai).

Qué probar:
- «Fénix, mejórate: ponte un reloj en el globo» → pregunta «Entendí que quieres que me mejore así: … ¿La hago?».
  Con «sí» dice «Empiezo; te aviso cuando termine.»; con cualquier otra cosa no hace nada. En el globo, junto a
  «escuchando…», sale «Mejora: …» con lo que va haciendo. Al terminar se cierra, vuelve a abrirse solo y dice
  «Instalé la mejora: …».
- «Para la mejora» → la corta y no instala nada (sin preguntar). «Deshaz la última mejora» → pregunta «¿Deshago la
  última mejora?» y, con «sí», quita la última y se reinicia.
- Pide otra mejora mientras una está en curso → contesta enseguida «Ya estoy trabajando en otra mejora.», sin preguntar.

Qué no se instala nunca (te dice por qué):
- una mejora con pruebas que fallan;
- una que toca las partes protegidas (la automejora misma, la seguridad de Fénix, `CLAUDE.md`, los archivos de
  Gradle; la lista está en `CLAUDE.md` en la raíz);
- una que trae algo que parece un secreto (claves, contraseñas).

Fénix no sube nada a GitHub: cada mejora (y cada vez que la deshaces) queda solo en tu PC. Cuando la hayas revisado,
súbela a mano:

```fish
cd ~/f-nix; and git push
```

Límites:
- Claude trabaja dentro de una caja (bubblewrap): ve solo la copia, y desde ahí no puede cambiar sus propios ajustes
  ni sus hooks.
- Las pruebas corren en otra caja sin red: una mejora no puede añadir librerías nuevas.
- Una mejora tarda varios minutos (como mucho 30; luego se corta). Fénix espera a que no estés hablando con él para
  reiniciarse.
