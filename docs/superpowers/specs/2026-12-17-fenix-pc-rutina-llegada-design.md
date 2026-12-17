# Fénix PC — Rutina «llegué a casa» (diseño corto)

## Para qué
Como en el video «Jarvis for gamers»: llegar y que una sola frase deje el PC listo para jugar. Juan dice que llegó;
Fénix lo saluda, pone Spotify y abre el juego que le diga. Sin pasar por Claude ni por el modelo local: instantáneo,
gratis y funcionando aunque la tarjeta gráfica esté llena.

## Qué hace
Herramienta nueva `llegue_a_casa` (en `:pc`), con atajo propio que va antes que música y abrir_app.

- **Frases** (4 idiomas, con o sin «Fénix,» delante):
  - ES: «llegué», «ya llegué», «estoy en casa», «llegué a casa», opcionalmente seguidas de
    «, vamos a jugar X» / «, juguemos X» / «, abre X» / «y abre X».
  - IT «sono a casa», «sono arrivato»; FR «je suis rentré(e)», «je suis à la maison»; EN «I'm home», «I'm back».
  - Con «?» al final no cuenta. «¿Llegó el paquete?», «llega a casa a las 5» no cuentan.
- **Saludo:** «¡Bienvenido, {nombre}! Buenas {días|tardes|noches}.» según la hora (en los 4 idiomas). Sin nombre en
  ajustes, sin nombre.
- **Spotify:** si no está abierto, lo abre (como abrir_app); espera hasta 15 s a que aparezca su reproductor MPRIS y le
  da Play (sigue donde Juan lo dejó). Si ya sonaba, no lo toca. Si no está instalado o no aparece, lo dice en una
  línea y sigue con lo demás.
- **Juego:**
  - Busca el nombre en la biblioteca de Steam (`libraryfolders.vdf` → `appmanifest_*.acf`, campo `name`),
    comparando sin tildes, mayúsculas ni signos, y por palabras («counter strike» → «Counter-Strike 2»). Lo lanza con
    `steam steam://rungameid/<appid>`.
  - Si no está en Steam, lo busca entre las apps instaladas (la misma búsqueda de abrir_app).
  - Si no lo encuentra: «No encontré X entre tus juegos.»
  - Sin juego en la frase: termina el saludo con «¿A qué jugamos?». Fénix ya sigue escuchando unos segundos tras
    responder; durante 30 s, lo siguiente que Juan diga se toma como nombre de juego (si no es otra orden clara como
    «no», «nada», «ninguno», que no abre nada).
- **Respuesta:** una sola frase con todo: «¡Bienvenido, Juan! Buenas tardes. Puse Spotify y abrí Counter-Strike 2.»

## No hace
- Elegir una playlist concreta (Spotify sigue donde estaba). Rutinas configurables. Usar Claude o el ratón.
- Nada en el celular: solo PC.

## Enfoques considerados
- **A. Orden fija local (elegida por Juan):** instantánea, gratis, sin modelo.
- B. Claude con el ratón: lento, cuesta y puede fallar para algo diario.
- C. Rutinas configurables en un archivo: más flexible; se puede añadir encima de A después.

## Decisiones mías (Juan puede cambiarlas)
- Si dice solo «llegué», pregunta «¿A qué jugamos?» y abre lo que conteste; silencio → no abre juego.
- Spotify se reanuda en lo último que sonaba, no en una lista fija.
- Steam primero; después apps instaladas.

## Para el que lo construye
- Pruebas sin Steam ni Spotify reales: carpeta Steam falsa con `.acf` de ejemplo, comandos falsos, bus MPRIS falso
  (como en las pruebas de Musica).
- El estado «esperando juego» vive en la herramienta (como ModoPantalla), con su plazo de 30 s.
