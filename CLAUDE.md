# Reglas para Claude Code en este repositorio (Fénix)

Fénix puede pedirte una mejora de sí mismo. Trabajas en una copia; si todo está bien, Fénix la instala solo.

## Cómo escribir
- Código, nombres, comentarios y textos en español, como el resto del repositorio.
- Toda frase que Fénix dice o muestra pasa por `idioma.t(es, it, fr, en)`: escribe las cuatro versiones.

## Pruebas
- Pruebas primero (JUnit 4): escribe la prueba, mírala fallar y luego el código.
- La suite tiene que quedar verde: `./gradlew --offline :nucleo:test :pc:test`.
- Las pruebas corren sin red dentro de una caja: no añadas dependencias nuevas (no se pueden descargar).

## Qué no tocar
Si cambias cualquiera de estos, la mejora no se instala:
- las carpetas `pc/src/main/kotlin/com/fenixasistente/pc/mejora/` y `pc/src/test/kotlin/com/fenixasistente/pc/mejora/`;
- este `CLAUDE.md`;
- `Herramienta.kt`, `Confirmacion.kt` y `Conversador.kt` (en `nucleo`), `Instancia.kt`, `AjustesPc.kt` y `pc/fenix.fish`;
- todo lo de Gradle: `gradle/`, `gradlew`, `gradlew.bat`, cualquier `gradle.properties`, cualquier `*.gradle.kts` o `*.gradle`, y `buildSrc/`.

## Seguridad
- Nada de secretos, claves, contraseñas, direcciones ni correos en el código ni en las pruebas.
- No leas nada fuera de la carpeta del proyecto.
- No subas nada (`git push` nunca), no uses `sudo`, no instales paquetes.

## Al terminar
- Commits pequeños, con el mensaje en español.
- Termina con un resumen de una o dos frases de lo que cambiaste, en el idioma en que se pidió la mejora.
