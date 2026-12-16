# Fénix PC · Navegador manejado por Claude (diseño corto)

Fecha: 2026-12-16 · Pedido por Juan («Si se hace en la nube no hay problema… sigue así»).

## Intención

Que Fénix haga tareas web completas por voz, como el video del Jarvis:
«busca el mejor restaurante tailandés cerca y ábreme el menú», «juega 2048»,
varias tareas en una frase. El modelo local (GTX 1070) no alcanza; Juan acepta
la nube para esto.

## Metas

- Una herramienta nueva `usar_navegador(tarea)` que abre una ventana propia de
  Chromium, la maneja hasta terminar y dice el resultado en voz alta.
- Juan ve la ventana mientras Fénix trabaja (no es invisible).
- Confirmación por voz antes de cualquier acción delicada.
- Tope de pasos por tarea para que el costo nunca se dispare.

## No-metas

- Manejar el escritorio entero ni otras apps (Wayland lo bloquea; frágil).
- Usar el Firefox de Juan ni sus cuentas/contraseñas guardadas.
- Pagar o comprar por él.

## Anti-metas (sería un fracaso aunque funcione)

- Que Fénix diga «listo» sin haber hecho la tarea (ya pasó con el correo).
- Que envíe a la nube algo fuera de esa ventana (escritorio, archivos, voz).
- Que la clave de la API quede en el repo, en un archivo o en el chat.

## Cambio a las reglas del spec general

Se relaja «nada a la nube» **solo** para esta herramienta: viajan a Anthropic
la frase de la tarea y las capturas/texto de la ventana de Fénix. Nada más.

## Enfoques considerados

1. **Elegido — herramienta de navegador de Claude + Playwright.** La API de
   Claude trae `browser_toolset_20260801` (navigate, read_page, left_click,
   type, screenshot…); Fénix ejecuta cada acción en su Chromium con Playwright
   for Java. Funciona igual en Wayland porque no inyecta ratón al sistema.
   Puede leer el texto de la página además de mirar capturas: más preciso y
   más barato.
2. Herramienta de computador (`computer_toolset_20260801`) sobre el escritorio
   entero: Wayland no deja mover el ratón ajeno sin trucos; descartado.
3. Modelo local: muy débil para decidir clics; descartado.

## Diseño

- **Modelo:** Claude Opus 5.5 (`claude-opus-5-5`) por defecto; en Ajustes se
  puede elegir Sonnet 5.5 o Haiku 5.5 (más baratos). Pensamiento adaptativo,
  esfuerzo `high`. Respaldo del servidor ante rechazos (`fallbacks: "default"`).
- **SDK:** `com.anthropic:anthropic-java` (Kotlin usa el SDK de Java), bucle de
  herramientas escrito a mano (necesitamos la confirmación humana en medio).
- **Navegador:** Playwright for Java, Chromium con ventana visible, perfil
  temporal vacío que se borra al terminar, tamaño 1280×720. Si Chromium no
  está descargado, Fénix lo dice y explica el comando para bajarlo.
- **Confirmación:** herramienta propia `pedir_permiso(resumen)`; el prompt
  manda usarla antes de comprar, enviar formularios, iniciar sesión, publicar
  o descargar. Fénix la convierte en la tarjeta «¿Lo hago?» que ya existe
  (`ResultadoHerramienta.Confirmar`). Si Juan dice no, la tarea para ahí (más seguro que dejar que el modelo busque otro camino).
- **Tope:** 40 vueltas por tarea; al llegar, Fénix para y dice hasta dónde
  llegó. Se muestra el costo aproximado de la tarea en el globo.
- **Clave:** en el llavero de GNOME (`servicio claude-api`), guardada con un
  script nuevo `pc/configurar-claude.fish` (lectura oculta). Sin clave, Fénix
  responde cómo configurarla. Nunca se escribe en disco.
- **Cuándo se usa:** frases directas en los 4 idiomas («usa el navegador para…»,
  «entra a … y …», «navega a …», «juega …») van por atajo, sin pasar por el
  modelo local. El modelo local también puede elegir la herramienta.
- **Respuesta:** el texto final de Claude se dice en voz y queda en el globo /
  pantalla grande. «Listo» solo sale si el bucle terminó con respuesta final.
- **Errores:** sin internet, clave rechazada (401), límite (429), navegador
  cerrado por Juan a mitad de tarea: cada uno con su frase clara.

## Lo que queda a criterio del constructor

Nombres de clases y archivos; detalles de cada acción del toolset según la
documentación oficial; frases exactas de los atajos.

## Lo que no se puede probar en el contenedor

Llamadas reales a la API (no hay clave aquí), costo real por tarea, y el
rendimiento de Chromium junto a Fénix en el PC de Juan. Se prueba con un
servidor de la API de mentira y páginas HTML locales.
