# Fénix PC · Modo pantalla (diseño corto)

**Por qué:** Juan preguntó por la pantalla, cambió a otra cosa y Fénix siguió explicando la primera foto. Quiere que
Fénix vuelva a mirar cada vez que le habla.

**Enfoques considerados**
1. Mirar en todos los mensajes: simple, pero cada respuesta tarda segundos más y la pantalla va al modelo aunque no
   venga al caso.
2. **Modo pantalla (elegido por Juan):** se activa con una pregunta de pantalla; desde ahí cada mensaje toma una foto
   nueva antes de responder.
3. Que el modelo decida en cada mensaje: es lo que falló (tomó «¿y eso?» como pregunta sobre la foto vieja).

**Diseño**
- Se activa cuando `ver_pantalla` responde bien. Mientras está activo, todo mensaje que no sea una orden clara de otra
  herramienta (atajos: «pon música», «sube el volumen»…) va a `ver_pantalla` con foto nueva.
- Se apaga solo a los 2 minutos sin hablarle (cada respuesta con foto reinicia el plazo), al cerrar el globo, con la ✕,
  o si la foto o la visión fallan (para no repetir el mismo error en cada mensaje).
- El globo muestra bajo el título «👁 Mirando tu pantalla» con una ✕.

**Fuera de alcance:** video continuo (la GTX 1070 tarda segundos por mirada y la memoria va en 7,9 de 8 GB).
