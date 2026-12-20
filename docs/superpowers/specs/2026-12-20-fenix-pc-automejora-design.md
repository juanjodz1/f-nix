# Fénix PC — se mejora solo (con Claude Code y el plan Pro de Juan)

## Para qué

Juan vio un video donde un «Jarvis» recibe por voz un pedido («añade luces de Navidad a tu interfaz»,
«haz un registro de hábitos arriba a la derecha»), lo programa él mismo con Claude Code, lo prueba
(«pasaron 12 de 12 pruebas») y lo instala. Juan quiere lo mismo para Fénix: pedirle mejoras hablando,
sin abrir una sesión de programación, **sin pagar aparte** (usa su plan **Claude Pro** con la herramienta
de terminal `claude`, nunca su clave de API) y **con libertad**: que Fénix no le pida permiso para
instalar sus propias mejoras, siempre que sea seguro y se pueda deshacer.

Éxito: Juan dice «Fénix, mejórate: pon luces de Navidad alrededor de la bolita», sigue con lo suyo, a los
minutos Fénix se reinicia solo y dice «Instalé la mejora: añadí luces de colores alrededor de la bolita.
Pasaron 731 pruebas. Si no te gusta, di "deshaz la última mejora"».

## Objetivos

- Pedir una mejora por voz o por escrito en 4 idiomas (ES/IT/FR/EN), como las demás órdenes.
- Claude Code trabaja **en una copia aparte** del proyecto (un `git worktree` en una rama nueva), nunca
  sobre la carpeta con la que corre Fénix.
- Mientras trabaja, el globo muestra en qué paso va («Leyendo Bolita.kt», «Escribiendo pruebas»,
  «Corriendo pruebas»). Fénix sigue funcionando normal para todo lo demás.
- Al acabar, **Fénix mismo** compila y corre toda la suite (`./gradlew :nucleo:test :pc:test`) en la copia,
  **dentro de una caja** (ver Restricciones). No se fía de lo que diga Claude Code.
- **Instala solo, sin preguntar**, si: hay commits nuevos, todas las pruebas pasan en la caja, el cambio no
  toca archivos protegidos y no contiene secretos. Une la rama, la sube a GitHub, se reinicia y avisa
  qué instaló con el resumen de Claude Code y cómo deshacerlo.
- Si algo de eso falla, **no instala**, dice por qué en una frase («Las pruebas fallaron: 3 de 731»,
  «La mejora tocaba la confirmación por voz; eso se cambia en una sesión normal») y borra la copia.
- «Fénix, deshaz la última mejora» → vuelve al estado anterior, lo sube a GitHub y se reinicia.
  Deshacer es seguro y reversible, así que tampoco pide confirmación.
- «Fénix, para la mejora» durante el trabajo → corta Claude Code y borra la copia.

## No-objetivos

- Vista previa visual antes de instalar (basta el resumen hablado, las pruebas y poder deshacer).
- Varias mejoras a la vez. Una sola; si piden otra mientras tanto: «Ya estoy trabajando en otra mejora».
- Usar la clave de API, el modelo local o cualquier cosa que cueste dinero aparte.
- Mejoras en la app del teléfono.
- Cambiar qué acciones de otras herramientas piden confirmación (mensajes, archivos…): Juan lo aprobó
  también, pero es **otro proyecto** que va después de este.

## Anti-objetivos (sería un fracaso aunque funcione)

- Que se cobre algo por API: Claude Code **siempre** se lanza sin `ANTHROPIC_API_KEY` ni
  `ANTHROPIC_AUTH_TOKEN` en el entorno, aunque existan en el de Fénix.
- Que se instale algo con pruebas fallando, o algo que no se pueda deshacer con «deshaz la última mejora».
- Que una mejora cambie las propias reglas de seguridad (ver «Archivos protegidos»): esa mejora no se
  instala nunca por voz.
- Que la copia, Claude Code o las pruebas toquen secretos: nada de leer el llavero de GNOME,
  `~/fenix-subida.jks`, `.env`, la carpeta de datos de Fénix, ni escribir fuera de la copia.
- Que se suba a GitHub un secreto, la dirección de Juan o su correo.
- Que se pierda trabajo de Juan: si la carpeta de Fénix tiene cambios sin guardar, o no está en la rama
  de la que salió la copia, no se instala y se explica.
- Que Fénix se reinicie en medio de una conversación o una tarea del escritorio/navegador.

## Restricciones

- PC de Juan: CachyOS, fish, GNOME Wayland, GTX 1070. Fénix corre con `fish pc/fenix.fish`
  (Gradle `:pc:run`) desde `~/f-nix`, con candado de instancia única (`fenix.lock`); el autoarranque de GNOME
  ejecuta `fish <repo>/pc/fenix.fish`.
- Claude Code se instala una vez a mano (Juan) y se inicia sesión con la cuenta Pro. Si `claude` no está
  o no tiene sesión, Fénix lo dice en una frase con qué hacer, y nada más.
- El Pro tiene un cupo que se renueva cada 5 horas, compartido con el chat. Sin cupo → Fénix lo dice
  («Se acabó el cupo de tu plan; inténtalo en unas horas»), y borra la copia.
- Tiempo máximo de trabajo: 30 minutos; después se corta como un «para la mejora».
- **Caja para compilar y probar:** `bwrap` (bubblewrap, paquete oficial de CachyOS; si falta, Fénix dice
  cómo instalarlo y no prueba ni instala nada). Dentro de la caja: sin red (`--unshare-net`), sin el bus
  de D-Bus de la sesión (así no hay llavero), el home de Juan no visible salvo la copia (lectura y
  escritura) y las cachés de Gradle/Java necesarias (Gradle tiene que funcionar sin red, con lo ya
  descargado), sin `~/fenix-subida.jks` ni la carpeta de datos, y con un entorno limpio (sin claves).
  Si una mejora necesita una dependencia nueva de internet, falla en la caja y no se instala; Fénix lo dice.
- Toda frase hablada pasa por `idioma.t(...)`.

## Enfoques considerados

- **A. Fénix lo hace todo en segundo plano (elegido por Juan).** Lanza `claude -p` sin ventana en un
  worktree, sigue su progreso, prueba en la caja e instala solo. Es lo del video.
- **B. Abrir una terminal con Claude Code preparado.** Más simple y controlado paso a paso, pero obliga a
  estar mirando la PC. Descartado por Juan.
- C. Una sesión de Claude Code en la nube disparada desde Fénix: necesita configuración en GitHub y
  servicios aparte; descartado sin proponerlo.

Sobre la confirmación: primero se diseñó con «¿Lo instalo?»; Juan pidió libertad completa y eligió
**instalar sin preguntar** con caja, archivos protegidos y deshacer como red de seguridad.

## Cómo (decidido)

- **Orden:** atajo en 4 idiomas, p. ej. ES «mejórate: X», «mejórate para X», «añade a tu interfaz X»,
  «agrégate X»; EN «upgrade yourself: X», «add to your interface X»; equivalentes IT/FR. Fuera de eso el
  modelo puede elegir la herramienta `mejorarse` con el parámetro `pedido`. «Deshaz la última mejora» /
  «undo the last upgrade» y «para la mejora» son órdenes propias.
- **Copia:** `git worktree add <datos>/mejoras/<id> -b mejora/<id> HEAD` desde la carpeta de Fénix.
  Se copia `local.properties` si existe.
- **Claude Code:** `claude -p "<instrucciones>" --output-format stream-json --verbose`, con el directorio de
  trabajo en la copia y permisos limitados a leer/editar archivos de la copia y a `./gradlew` y `git`
  (sin `push`) en ella. Las instrucciones: el pedido literal de Juan, leer `CLAUDE.md`, pruebas primero,
  commit en su rama, y terminar con un resumen de una o dos frases en el idioma de Juan.
- **`CLAUDE.md` nuevo** en la raíz del repo con las reglas del proyecto para Claude Code: español en código
  y textos, `idioma.t` para toda frase, pruebas primero, nada de secretos ni datos personales, no tocar
  los archivos protegidos, no subir nada, no `sudo` ni paquetes del sistema.
- **Progreso:** de los eventos `stream-json` sale un paso corto (herramienta y archivo) para el globo; en
  voz solo «Empiezo; te aviso cuando termine» al inicio.
- **Archivos protegidos** (si el cambio toca alguno, no se instala): los de la automejora, `CLAUDE.md`, el
  camino de la confirmación (`Herramienta.kt` con `AccionPendiente`, `Conversador.kt`, `Confirmacion.kt`),
  el arranque (`Instancia.kt`, `pc/fenix.fish`, `AjustesPc.kt`) y la construcción (`build.gradle.kts`,
  `settings.gradle.kts`, `gradle/`, `gradlew`). Esas partes se cambian en una sesión normal con Claude.
- **Revisión de secretos** antes de instalar: el diff no puede contener claves con forma de clave
  (`sk-ant-`, `ghp_`, bloques `PRIVATE KEY`, etc.), archivos `.jks`/`.keystore`/`.env`, ni la carpeta de datos.
- **Instalar:** cuando Fénix está libre (sin conversación ni tarea en curso; si no, espera a que lo esté),
  en la carpeta de Fénix con el árbol limpio y la misma rama de antes: `git merge --ff-only mejora/<id>`;
  se guarda el commit anterior en `<datos>/mejoras/ultima`; `git push` a la rama actual con el acceso
  normal de Juan (si el push falla, la mejora queda instalada igual y Fénix lo menciona). Se borra la copia
  y la rama, Fénix suelta el candado, lanza `fish <repo>/pc/fenix.fish` desacoplado y se cierra. El Fénix
  nuevo, al arrancar, dice el aviso de la mejora instalada.
- **Deshacer:** solo si la carpeta está limpia y su `HEAD` es exactamente el que dejó la última mejora;
  `git revert` de los commits de la mejora (no `reset`, para no reescribir lo ya subido), push y reinicio.
  Si no se cumple, lo dice y no toca nada.

## Lo que queda al constructor

- Las regex exactas de las órdenes en cada idioma y cómo conviven con los atajos existentes
  (van antes que «abre…» para que «añade a tu interfaz» no caiga en otra herramienta).
- El formato exacto de los permisos de `claude` (`--allowedTools`, `--permission-mode`) que cumpla la
  regla de solo-la-copia, verificado contra la versión instalada.
- Los argumentos exactos de `bwrap` y qué cachés montar para que Gradle compile sin red.
- Cómo se detectan «sin sesión» y «sin cupo» en la salida de `claude`.
- Qué textos del `stream-json` se muestran como paso y cómo se acortan.
- Cómo sabe Fénix que está «libre» para reiniciarse.
