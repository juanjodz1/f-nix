# Prueba desechable: bolita flotante de Fénix en el PC

Solo comprueba si la bolita puede flotar en una esquina, siempre encima, en GNOME con Wayland.
No es la app de Fénix (no escucha ni responde). Se borrará cuando sepamos el resultado.

```fish
cd ~/f-nix/pruebas-pc/bolita-flotante
./gradlew run
```

La primera vez descarga lo que necesita (unos minutos). Para cerrar: clic en la bolita → «Cerrar prueba».

Versión 2: el dibujo va sin OpenGL (evita el cierre en NVIDIA), la bolita se arrastra,
el globo es una ventana aparte y ambas piden estar en todos los escritorios.
