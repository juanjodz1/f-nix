# Fénix PC: respaldo de los recuerdos en una USB

## Para qué
Hoy no hay ninguna copia de lo que Fénix recuerda. Si el disco se daña, si Juan borra algo por error o si
una mejora automática estropea algo, se pierde todo. Juan quiere las copias en una USB que él elige.

## Qué se copia
- La carpeta del vault de Obsidian (`carpetaVault(ajustes)`, por defecto `~/Obsidian/Fénix`), entera.
- `datos.json` (recordatorios) en `Rutas.datos`.
- `ajustes.json` en `Rutas.ajustes`.

Nunca: `escritorio-permiso`, modelos, registros, nada del llavero.

## Cómo
- Ajustes tiene un campo nuevo «Carpeta de respaldo (en la USB)». Vacío = sin respaldo en USB.
- Una vez al día (al abrir Fénix y luego cada hora mientras está abierto) se hace `Fénix-AAAA-MM-DD.zip`.
- Destino: la carpeta elegida **si ya existe y se puede escribir**. Fénix nunca la crea: si la USB no está
  montada, crear la ruta escribiría en el disco de la PC.
- Si la USB no está: la copia va a `Rutas.datos/respaldos` (plan B) y Fénix lo dice una vez al día
  («La USB de respaldo no está conectada; guardé la copia en la PC.»). Cuando la USB vuelve, las copias del
  plan B que falten se pasan a la USB.
- Se escribe primero a `…zip.tmp`, se comprueba que el zip abre y luego se renombra: una copia a medias
  nunca reemplaza una buena.
- Se guardan las últimas 7 diarias y 4 semanales (la del domingo o la más reciente de cada semana), en la USB
  y en el plan B por separado.
- Si falla, Fénix lo dice («No pude hacer la copia de tus recuerdos: …»).

## Por voz
- «Fénix, haz una copia de mis recuerdos»: la hace ya.
- «Fénix, recupera mis recuerdos de ayer / del 20 de diciembre»: pide confirmación (reemplaza tus notas),
  primero guarda una copia de cómo están ahora y después restaura. Las notas que sobran van a la papelera,
  no se borran.
- Toda frase pasa por `idioma.t(es, it, fr, en)`.

## No-objetivos
- Sin nube ni cuenta de Google.
- Sin cifrado del zip en esta versión: si Juan pierde la USB, sus notas se pueden leer. Se avisa en el LEEME
  y queda como mejora futura.
- No se copian los modelos ni la voz (se pueden descargar otra vez).

## Enfoques considerados
1. Mismo disco: simple, no protege si el disco se daña.
2. **USB elegida por Juan, con la PC como plan B (elegido por Juan).**
3. Google Drive: protege contra robo, pero las notas quedan en la nube.
