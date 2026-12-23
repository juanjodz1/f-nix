# Fénix PC: más libertad, con seguros

## Para qué
Juan quiere que Fénix no le pida confirmación para todo. La revisión de seguridad del 2026-12-23 mostró que, tal como está, quitar confirmaciones dejaría que una tele, una visita, una página web o un texto escondido manden correos o muevan archivos. Primero se ponen los seguros; después se quitan las confirmaciones de correos a contactos y de mover archivos sueltos.

## Seguros
1. **Quién dio la orden.** Una acción se hace sin preguntar solo si Juan empezó ese turno: palabra de activación, Super+F, botón del micrófono o texto escrito. Lo que se oye en la escucha de seguimiento (los 7 s tras cada respuesta) siempre pide «sí».
2. **Texto ajeno.** Lo que no dijo Juan (resúmenes del navegador y del escritorio, lo que ve en pantalla, notas, «qué sabes», títulos de canciones, nombres de archivos en listas, web y noticias) se marca como ajeno. Mientras haya algo ajeno en la conversación reciente, nada se hace sin «sí».
3. **Navegador y escritorio.** Siguen pidiendo permiso como hoy. Además, el código obliga a pedir permiso antes de pulsar Enter o escribir un texto que termine en salto de línea (enviar, ejecutar en una terminal), aunque Claude no lo pida.
4. **Servidores internos.** llama-server arranca con una clave aleatoria por ejecución (`--api-key`) y sin `/slots` (`--no-slots`). whisper-server, si su versión lo permite; si no, queda anotado.
5. **Mejora automática.** «Fénix, mejórate: …» repite el pedido y pregunta «¿La hago?»; «deshaz la última mejora» también pregunta. Después de la confirmación sigue instalando sin preguntar, como antes. Ya no sube nada a GitHub: la mejora queda en la PC.
6. **Detalles menores.** Una búsqueda que empieza con «-» no llega a Firefox como opción; la carpeta del atajo de teclado se rechaza si no es de Juan con permisos 700; «deshacer» vuelve a comprobar las zonas.

## Contactos
- Archivo aparte `~/.config/fenix/contactos.json` (permisos 600): nombre, correo y fecha en que se agregó.
- Se agregan por voz («Fénix, guarda el correo de mamá: mamá arroba gmail punto com»): Fénix deletrea la dirección y pide «sí». También desde Ajustes (escrito), donde se ven y se borran.
- La primera vez, si en «Sobre mí» hay correos, Fénix lo dice una vez y, al pedirlo, muestra la lista y pregunta si los pasa todos.
- Los correos ya no se buscan en las notas libres: solo en la lista. Una dirección nueva sigue pidiendo «sí» y, después de enviar, Fénix ofrece guardarla.

## Lo que deja de pedir confirmación (solo con los seguros 1 y 2 cumplidos)
- **Correo a un contacto de la lista:** Fénix dice «Envío el correo a mamá en 10 segundos; di "cancela" para pararlo.» Si en esos 10 s oye cualquier palabra o se pulsa cancelar, no lo envía.
- **Mover, renombrar u organizar archivos sueltos** (no carpetas) dentro de Documentos, Descargas, Imágenes, Música, Videos y Escritorio. Nunca hacia la papelera, la carpeta Pública, carpetas sincronizadas (Dropbox, Nextcloud, Google Drive, OneDrive, MEGA, Syncthing) ni la carpeta de notas. Fénix dice lo que hizo. «Deshacer» deshace las últimas 10 operaciones, una por vez.
- Todo lo demás sigue igual: papelera, borrar, carpetas enteras, crear, pagar, comprar, publicar, contraseñas, aceptar términos, navegador, escritorio, recuperar copias y mejoras.

## No-objetivos
- Sin reconocimiento de la voz de Juan (hablante): el seguro es el origen del turno.
- No se cambian los prompts de los agentes del navegador y del escritorio.
- Sin cifrar las copias en la USB (queda pendiente).

## Enfoques considerados
1. Reconocer la voz de Juan: más cómodo, pero poco fiable sin internet y fácil de engañar con una grabación.
2. **Origen del turno + texto ajeno + lista de contactos + ventana para cancelar (elegido).**
3. Quitar confirmaciones sin seguros: descartado por la revisión.
