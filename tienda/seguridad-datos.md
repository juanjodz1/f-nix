# Respuestas del formulario «Seguridad de los datos»

Play Console → Contenido de la app → Seguridad de los datos. Responde así:

| Pregunta | Respuesta | Por qué |
|---|---|---|
| ¿Tu app recopila o comparte alguno de los tipos de datos de usuario requeridos? | **Sí** (solo por el clima, ver abajo) | Notas, memoria, conversaciones, recordatorios, contactos y ajustes se quedan en el teléfono: eso no cuenta. Pero al pedir el clima, Fénix envía el **nombre de una ciudad** a Open-Meteo. |
| ¿Todos los datos de usuario se encriptan en tránsito? | (no aplica si respondiste «No»; si la pregunta aparece: **Sí**) | Las descargas de modelos van por HTTPS. |
| ¿Ofreces una forma de solicitar que se borren los datos? | (no aplica; si aparece: **Sí**, desinstalando o con «Borrar datos») | |

Después de responder «Sí», declara **solo** esto:

| Tipo de dato | Qué marcas |
|---|---|
| Ubicación → **Ubicación aproximada** | Recopilado: **Sí**. Compartido: **No** (Open-Meteo actúa como proveedor del servicio). Se procesa de forma efímera: **Sí**. Obligatorio u opcional: **Opcional** (solo si pides el clima). Finalidad: **Funcionalidad de la app**. |

Todo lo demás (contactos, mensajes, audio, información personal, actividad en la app…): **no** se recopila. Los
contactos se leen dentro del teléfono y no salen; las noticias se descargan sin enviar datos del usuario.

Notas para no equivocarse:
- **Compras:** las procesa Google Play. Google declara sus propios datos; tu app no recibe datos de pago.
- **Reconocimiento de voz:** lo hace el servicio del sistema del teléfono, no tu app. Fénix no recibe el audio.
- **Contactos:** se leen solo dentro del teléfono para llamar o escribir. No cuentan como recopilados.
- **SMS y WhatsApp:** Fénix no los envía; abre la app con el texto y el usuario toca enviar.
- **Descargas de modelos:** Hugging Face y alphacephei.com ven la IP, como cualquier descarga; Fénix no les
  manda datos del usuario.
- **Sin analítica, anuncios ni informes de errores:** no hay SDK de terceros que recopile datos.
- Si un día agregas algo que mande datos fuera del teléfono (analítica, informes de errores, sincronización),
  **hay que cambiar este formulario y la política de privacidad antes de publicar esa versión**.
