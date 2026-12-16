# Fénix PC · memoria en un vault de Obsidian (diseño corto)

Aprobado por Juan el 2026-12-16.

## Para qué

Juan quiere ver y corregir lo que Fénix anota y sabe de él, como la «Memory Cortex» de un video tipo Jarvis. Hoy las
notas y los datos viven en `~/.local/share/fenix/datos.json`, que no se ve. Con Obsidian los ve, los edita y Fénix usa
lo editado.

## Qué se hace

- **Vault nuevo, solo de Fénix.** Carpeta por defecto `~/Obsidian/Fénix`, cambiable en ⚙ Ajustes (campo de texto).
  Juan la abre una vez en Obsidian con «Abrir carpeta como vault» (`sudo pacman -S obsidian` si no lo tiene).
- **Notas:** un archivo por nota en `Notas/`, nombre `AAAA-MM-DD <primeras palabras>.md` (sin caracteres inválidos;
  si existe, se añade « 2», « 3»…). El texto de la nota es el cuerpo del archivo. La fecha se toma del nombre o, si no
  la tiene, de la fecha de modificación del archivo. Los `.md` que Juan cree a mano en `Notas/` también son notas.
  Borrar una nota la manda a la papelera del sistema (`gio trash`), no la borra del todo.
- **Datos sobre Juan:** en `Sobre mí.md`, una línea `- texto` por dato; lo nuevo va al final. Se relee el archivo en
  cada consulta, así que lo que Juan corrija o borre en Obsidian cuenta en la siguiente conversación. Las líneas que no
  empiezan por `- ` se ignoran (Juan puede poner títulos). Al modelo le siguen llegando los 20 más recientes (los
  últimos del archivo). Borrar un dato quita su línea.
- **Migración:** al primer arranque con el vault vacío, las notas y datos de `datos.json` se escriben en el vault y
  `datos.json` se copia a `datos.json.antes-de-obsidian`. Los recordatorios se quedan en `datos.json`.
- **Privacidad:** nada del vault viaja a la nube; solo lo lee el modelo local.

## Enfoques considerados

1. **Elegido — Fénix lee y escribe los `.md` directamente** (nuevas implementaciones de `NotaDao` y `DatoDao`).
   Obsidian no tiene que estar abierto; una sola fuente de verdad.
2. Plugin de Obsidian (Local REST API) que recibe órdenes: exige Obsidian abierto siempre. Descartado.
3. Seguir con `datos.json` y exportar a Obsidian: dos copias; lo editado en Obsidian se perdería. Descartado.

## No (por ahora)

Etiquetas, enlaces `[[…]]`, vista de grafo, buscar en notas ajenas al vault, recordatorios en Obsidian.

## Anti-objetivos

- Perder una nota o un dato de Juan (migración, nombre repetido, archivo editado a mano).
- Borrar de verdad un archivo: siempre papelera.
- Romper un archivo que Juan editó (otras líneas de `Sobre mí.md` se conservan tal cual).

## Para quien lo construya

Los ids de `Nota`/`Dato` son posiciones en la lista leída (estables entre «leer» y «borrar» del mismo turno); el
mapeo exacto queda a su criterio. Escritura atómica (archivo temporal + renombrar). Las pruebas usan carpetas
temporales y una papelera falsa (ya existe `PapeleraFalsa`).
