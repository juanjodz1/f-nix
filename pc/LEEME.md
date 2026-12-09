# Fénix para PC — etapa 1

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
6. **Calcular:** «cuánto es 15 por 23» → 345.
7. **Recordatorio:** «recuérdame en 2 minutos mirar la estufa» → a los 2 minutos sale una notificación de GNOME y
   el globo se abre con el aviso.
8. **Memoria:** «recuerda que mi color favorito es el azul» y luego «¿qué sabes de mí?».
9. **Clima:** «¿qué clima hace en Cali?».
10. **Una sola copia:** abre Fénix otra vez en otra terminal → dice «Fénix ya está abierto.» y no abre otra bolita.
11. **Ajustes:** ⚙ → «Abrir Fénix al iniciar sesión: Sí», cierra sesión y vuelve a entrar → la bolita aparece sola.

Si algo falla, copia lo que dice la terminal (y si es el modelo, el final de
`~/.local/share/fenix/llama-server.log`) y pásamelo.

## Prueba del modelo (opcional)

Comprueba qué herramienta elige el modelo en 10 frases y cuánto tarda:

```fish
cd ~/f-nix
env FENIX_SERVIDOR=$HOME/.local/share/fenix/llama/llama-server FENIX_MODELO_PC=$HOME/.local/share/fenix/modelos/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf ./gradlew :pc:test --tests '*Integracion*' -i | grep -E '→|Tiempo|FAILED'
```

## Dónde guarda las cosas

- Modelo, llama-server y tus notas/recordatorios: `~/.local/share/fenix/`
- Ajustes: `~/.config/fenix/ajustes.json`
