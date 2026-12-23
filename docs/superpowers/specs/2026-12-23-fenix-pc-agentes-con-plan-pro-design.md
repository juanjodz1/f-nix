# Fénix PC: escritorio y navegador con el plan Pro de Juan

## Para qué
El control del escritorio y el navegador llaman a la API de Anthropic con una clave que se paga aparte; la cuenta de Juan no tiene saldo («Your credit balance is too low»). Juan tiene Claude Pro y no quiere pagar aparte. Los dos agentes pasan a trabajar con Claude Code y la cuenta Pro de Juan, como ya hace la mejora automática. Además, para gastar menos del plan y acertar más, Claude lee la pantalla como texto cuando se puede y usa capturas solo cuando hace falta.

## Cómo funciona
1. **Fénix ofrece sus herramientas por MCP.** Un servidor MCP pequeño dentro de Fénix (HTTP «streamable», solo en 127.0.0.1, puerto libre, clave aleatoria por tarea en la cabecera `Authorization`). Sin dependencias nuevas: `com.sun.net.httpserver` del JDK y JSON con kotlinx.serialization.
2. **Una tarea = un `claude -p`** con la cuenta de Juan (OAuth de Claude Code; nunca `--bare`, que exige clave de API):
   - carpeta temporal vacía como directorio de trabajo, borrada al terminar;
   - `--tools ""` (sin Bash, archivos, web), `--strict-mcp-config --mcp-config <archivo temporal 600>`, `--setting-sources` sin `user` (no carga hooks, plugins ni ajustes de Juan), `--allowedTools` solo las herramientas `mcp__fenix__*`, `--output-format stream-json`, `--max-turns` como el tope actual (40), `--append-system-prompt` con las reglas actuales del agente;
   - el mismo lanzador que la mejora (mata el proceso al cancelar o callar).
3. **Herramientas.**
   - Escritorio: `leer_pantalla` (árbol de accesibilidad AT-SPI de GNOME por D-Bus, con dbus-java que ya está en el proyecto: ventanas, botones, campos, textos y estados, cada uno con un número), `pulsar_elemento(n)` (acción de accesibilidad, sin coordenadas), `enfocar_elemento(n)`, y las de siempre: `captura`, `clic(x,y)`, `escribir(texto)`, `tecla(combo)`, `desplazar`, más `pedir_permiso(resumen)`.
   - Navegador: `leer_pagina` (instantánea de accesibilidad de Playwright con referencias), `pulsar(ref)`, `rellenar(ref, texto)`, `ir_a(url)` (solo http/https, como hoy) y las de siempre (`captura`, `clic`, `escribir`, `tecla`, `desplazar`), más `pedir_permiso`.
   - Las instrucciones dicen: lee como texto primero; usa la captura si el texto no basta (juegos, videos, dibujos, apps que no se describen).
   - Por dentro usan el código que ya mueve el mouse, el teclado y el navegador.
4. **Seguros, en el código de Fénix (no en el prompt):**
   - `pedir_permiso` deja la llamada MCP esperando hasta que Juan dice «sí» o «no» por la vía de hoy (Paso.Permiso → Confirmar). Con «no», la tarea termina y se mata el proceso.
   - La regla de Enter sigue: tecla Enter/KP_Enter/ISO_Enter/Ctrl+M/Ctrl+J o texto con salto de línea piden «Pulsar Enter: …» si no hubo un «sí» a un Enter en esta tarea. `pulsar_elemento`/`pulsar` sobre un botón no cuenta como Enter (igual que un clic hoy; queda anotado).
   - El resumen final y las preguntas de permiso siguen marcados como ajenos.
5. **Para Juan no cambia nada:** dice lo mismo, Fénix le pregunta lo mismo.
6. **Clave de API opcional.** Ajustes gana «Usar clave de API para el escritorio y el navegador» (apagado por defecto). Encendido, se usa el camino de hoy.
7. **Errores claros (4 idiomas):** Claude Code no instalado; sin sesión iniciada («abre una terminal y escribe claude para iniciar sesión»); límite de uso del plan alcanzado; y el error de saldo de la API cuando se usa la clave.

## No-objetivos
- Vista continua o video: Claude solo ve imágenes fijas.
- Reconocer elementos de juegos o lienzos: ahí se usa la captura.

## Enfoques considerados
1. **MCP por HTTP dentro de Fénix (elegido):** sin procesos intermedios; Fénix ya tiene todo el estado (permisos, Enter, pantalla).
2. Servidor MCP por stdio con un programa puente hacia Fénix: una pieza más que puede fallar.
3. Control de escritorio propio de Claude Code: no existe en Linux.

## Lo que cuesta
Cada captura gasta de los límites del plan Pro; leer como texto gasta mucho menos. Algo más lento que la API. Necesita Claude Code instalado y con sesión iniciada.
