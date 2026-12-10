# Fénix PC · Etapa 4 (Firefox y búsquedas) — diseño corto

**Por qué:** Juan quiere preguntarle a Fénix noticias, dudas y cosas de videojuegos (cómo pasar una parte, cuándo sale
un juego, requisitos, qué dicen de él). Las noticias ya las cubre la herramienta `noticias` (Google Noticias); lo nuevo
es buscar en la web y abrir búsquedas en Firefox.

**Enfoques considerados**
1. **DuckDuckGo sin cuenta (elegido por Juan):** `https://html.duckduckgo.com/html/?q=…`, nada que configurar. Riesgo:
   no es una vía oficial; puede bloquear o cambiar. Si falla, Fénix lo dice y ofrece abrirlo en Firefox.
2. Brave Search con clave (en el llavero): oficial y estable, pero pide cuenta. Queda para después si 1 falla.
3. Los dos a la vez: más trabajo ahora sin necesidad comprobada.

**Diseño**
- `abrir_busqueda` («busca X», «búscame X», «busca X en internet/en Google»): `firefox --search "X"` (el buscador que
  Juan tiene en Firefox). Atajo determinista para esas frases.
- `buscar_web` (lo elige el modelo para preguntas de datos): DuckDuckGo HTML → hasta 5 resultados (título, dominio,
  resumen) + el texto útil de la primera página que se deje leer (párrafos con palabras de la pregunta, ~1500 letras).
  Todo como resultado externo (`externo = true`, envuelto con `Externo`): el modelo responde breve y nombra la página.
- Límites: 8 s por pedido, páginas de hasta 1 MB, solo http/https. Sin resultados o bloqueado → «No pude buscar eso
  ahora. ¿Te lo abro en Firefox?» (y «busca X» lo abre).
- Lo que sale a internet es solo la consulta (regla del spec: «las únicas salidas a internet son las que la orden pide»).

**A cargo del constructor:** extracción del texto de la página (jsoup), orden de la herramienta en la lista, frases del
atajo.
