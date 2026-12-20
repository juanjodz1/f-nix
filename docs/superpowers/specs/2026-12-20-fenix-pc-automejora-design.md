# Fénix PC — se mejora solo (con Claude Code y el plan Pro de Juan)

## Para qué

Juan vio un video donde un «Jarvis» recibe por voz un pedido («añade luces de Navidad a tu interfaz»,
«haz un registro de hábitos arriba a la derecha»), lo programa él mismo con Claude Code, lo prueba
(«pasaron 12 de 12 pruebas») y pregunta «¿lo instalo?». Juan quiere lo mismo para Fénix: pedirle mejoras
hablando, sin tener que abrir una sesión de programación, y **sin pagar aparte**: debe usar su plan
**Claude Pro** (la herramienta de terminal `claude` con su sesión iniciada), nunca su clave de API.

Éxito: Juan dice «Fénix, mejórate: pon luces de Navidad alrededor de la bolita», sigue con lo suyo, a los
minutos Fénix le dice «Listo: pasaron 731 pruebas. Añadí luces de colores alrededor de la bolita.
¿Lo instalo?», Juan dice «sí», Fénix se reinicia y las luces están.

## Objetivos

- Pedir una mejora por voz o por escrito en 4 idiomas (ES/IT/FR/EN), como las demás órdenes.
- Claude Code trabaja **en una copia aparte** del proyecto (un `git worktree` en una rama nueva), nunca
  sobre la carpeta con la que corre Fénix.
- Mientras trabaja, el globo muestra en qué paso va (p. ej. «Leyendo Bolita.kt», «Escribiendo pruebas»,
  «Corriendo pruebas»). Fénix sigue funcionando normal para todo lo demás.
- Al acabar, **Fénix mismo** compila y corre toda la suite (`./gradlew :nucleo:test :pc:test`) en la copia.
  No se fía de lo que diga Claude Code.
- Si todo pasa: dice el resumen de una o dos frases que escribió Claude Code, el número de pruebas, y
  pregunta «¿Lo instalo?» con la confirmación por voz que ya existe (`AccionPendiente`).
- «Sí» → une la rama a la carpeta de Fénix, se reinicia solo y queda anotado cómo deshacerlo.
  «No», silencio o cancelar → borra la copia y la rama.
- «Fénix, deshaz la última mejora» (con confirmación) → vuelve al estado anterior y se reinicia.
- «Fénix, para» durante el trabajo → corta Claude Code y borra la copia.

## No-objetivos

- Vista previa visual antes de instalar (el video la muestra; aquí basta el resumen hablado + las pruebas).
- Subir nada a GitHub. Todo queda en commits locales; Juan sube cuando quiera.
- Varias mejoras a la vez. Una sola; si piden otra mientras tanto: «Ya estoy trabajando en otra mejora».
- Usar la clave de API, el modelo local o cualquier cosa que cueste dinero aparte.
- Mejoras en la app del teléfono.

## Anti-objetivos (sería un fracaso aunque funcione)

- Que se cobre algo por API: Claude Code **siempre** se lanza sin `ANTHROPIC_API_KEY` ni
  `ANTHROPIC_AUTH_TOKEN` en el entorno, aunque existan en el de Fénix.
- Que se instale algo sin el «sí» de Juan, o con pruebas fallando.
- Que la mejora pueda cambiar las propias reglas de seguridad: si el cambio toca los archivos de la
  automejora (su herramienta, su ejecutor, su instalador) o `CLAUDE.md`, Fénix **no ofrece instalarlo** y
  explica por qué.
- Que la copia o Claude Code toquen secretos: nada de leer el llavero, `~/fenix-subida.jks`, `.env`,
  la carpeta de datos de Fénix, ni escribir fuera de la copia.
- Que se pierda trabajo de Juan: si la carpeta de Fénix tiene cambios sin guardar, o no está en la rama
  de la que salió la copia, no se instala y se explica.
- Escribir la dirección de Juan o su correo en ningún archivo (regla de siempre del proyecto).

## Restricciones

- PC de Juan: CachyOS, fish, GNOME Wayland, GTX 1070. Fénix corre con `fish pc/fenix.fish`
  (Gradle `:pc:run`) desde `~/f-nix`, con un candado de instancia única (`fenix.lock`).
- Claude Code se instala una vez a mano (Juan) y se inicia sesión con la cuenta Pro. Si `claude` no está
  o no tiene sesión, Fénix lo dice en una frase con qué hacer, y no hace nada más.
- El Pro tiene un cupo que se renueva cada 5 horas, compartido con el chat. Si Claude Code se queda sin
  cupo, Fénix dice que se acabó el cupo y que lo intente más tarde, y borra la copia.
- Tiempo máximo de trabajo: 30 minutos; después se corta como un «para».
- Toda frase hablada pasa por `idioma.t(...)`.

## Enfoques considerados

- **A. Fénix lo hace todo en segundo plano (elegido por Juan).** Lanza `claude -p` sin ventana en un
  worktree, sigue su progreso, corre las pruebas y pregunta antes de instalar. Es lo del video; Juan
  puede hacer otra cosa mientras.
- **B. Abrir una terminal con Claude Code preparado.** Más simple y más controlado paso a paso, pero
  obliga a estar mirando la PC. Descartado por Juan.
- C. Una sesión de Claude Code en la nube disparada desde Fénix: necesita configuración en GitHub y
  servicios aparte; descartado sin proponerlo.

## Cómo (decidido)

- **Orden:** atajo en 4 idiomas, p. ej. ES «mejórate: X», «mejórate para X», «añade a tu interfaz X»,
  «agrégate X»; EN «upgrade yourself: X», «add to your interface X»; equivalentes IT/FR. Fuera de eso
  el modelo puede elegir la herramienta `mejorarse` con el parámetro `pedido`.
  «Deshaz la última mejora» / «undo the last upgrade» es otra orden.
- **Copia:** `git worktree add <datos>/mejoras/<id> -b mejora/<id> HEAD` desde la carpeta de Fénix.
  Se copia `local.properties` si existe (Gradle lo necesita).
- **Claude Code:** `claude -p "<instrucciones>" --output-format stream-json --verbose` con permisos
  limitados a editar archivos de la copia y a correr `./gradlew` y `git` de solo lectura/commit en ella;
  sin red salvo lo que el propio `claude` necesita. Las instrucciones incluyen el pedido literal de Juan,
  que lea `CLAUDE.md`, que trabaje con pruebas primero, que haga commit en su rama, y que termine con un
  resumen de una o dos frases en el idioma de Juan.
- **`CLAUDE.md` nuevo** en la raíz del repo con las reglas del proyecto para Claude Code: idioma español
  en código y textos, `idioma.t` para toda frase, pruebas primero, nada de secretos ni datos personales,
  no tocar la automejora, no subir nada, no `sudo` ni paquetes del sistema.
- **Progreso:** de los eventos `stream-json` se saca un paso corto y legible (herramienta usada y archivo)
  para el globo; no se lee en voz alta, salvo «Empiezo; te aviso cuando termine» al inicio.
- **Al terminar:** Fénix comprueba que hay commits nuevos en la rama, que no tocan archivos prohibidos,
  y corre la suite completa en la copia. Con todo verde, pregunta con `AccionPendiente`.
- **Instalar:** en la carpeta de Fénix, con el árbol limpio y la misma rama de antes, `git merge --ff-only
  mejora/<id>`; se guarda el commit anterior en `<datos>/mejoras/ultima` para deshacer. Luego se borra la
  copia y Fénix se reinicia: suelta el candado, lanza un Fénix nuevo desacoplado y se cierra.
- **Deshacer:** solo si la carpeta está limpia y su `HEAD` es exactamente el que dejó la última mejora;
  con confirmación, `git reset --hard <anterior>` y reinicio. Si no se cumple, lo dice y no toca nada.

## Decisiones mías (Claude) tras la revisión del constructor

- **Archivos protegidos** (si el cambio toca alguno, no se ofrece instalar): los de la automejora, `CLAUDE.md`,
  todo el camino de la confirmación (`Herramienta.kt` con `AccionPendiente`, `Conversador.kt`,
  `Confirmacion.kt`), el arranque (`Instancia.kt`, `pc/fenix.fish`, `AjustesPc.kt` del autoarranque) y la
  construcción (`build.gradle.kts`, `settings.gradle.kts`, `gradle/`, `gradlew`). Cambiar esas partes se
  hace en una sesión normal con Claude, no por voz.
- **Mejora lista sin respuesta:** no se tira. Al terminar, Fénix lo anuncia («Tengo lista la mejora: …,
  pasaron N pruebas. ¿La instalo?») si no está en medio de una conversación; si nadie contesta, la mejora
  queda lista 24 horas. Órdenes «instala la mejora» y «descarta la mejora» (con su confirmación).
  Pasadas 24 h sin respuesta se borra.
- **«Fénix, para»** durante el trabajo es una orden normal (palabra de activación y luego «para la
  mejora»); no se deja otro reconocedor escuchando 30 minutos. El «para» de siempre (callarse) no cambia.
- **Reinicio:** el Fénix nuevo se lanza con el mismo comando del autoarranque (`fish <repo>/pc/fenix.fish`),
  desacoplado, después de soltar el candado.
- **Rama:** se instala en la rama que tenga `~/f-nix` en ese momento, siempre que sea la misma de la que
  salió la copia.

## Lo que queda al constructor

- Las regex exactas de la orden en cada idioma y cómo convive con los atajos que ya existen
  (va antes que «abre…» para que «añade a tu interfaz» no caiga en otra herramienta).
- El formato exacto de los permisos de `claude` (`--allowedTools`, `--permission-mode`) que cumpla la
  regla de solo-la-copia, verificado contra la versión instalada.
- Cómo reiniciar sin que el candado de instancia única bloquee al nuevo Fénix.
- Qué textos del `stream-json` se muestran como paso y cómo se acortan.
- Cómo se detectan «sin sesión» y «sin cupo» en la salida de `claude`.
