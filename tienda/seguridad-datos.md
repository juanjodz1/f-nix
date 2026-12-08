# Respuestas del formulario «Seguridad de los datos»

Play Console → Contenido de la app → Seguridad de los datos. Responde así:

| Pregunta | Respuesta | Por qué |
|---|---|---|
| ¿Tu app recopila o comparte alguno de los tipos de datos de usuario requeridos? | **No** | Notas, memoria, conversaciones y ajustes se guardan solo en el teléfono. Google no cuenta como «recopilado» lo que nunca sale del dispositivo. |
| ¿Todos los datos de usuario se encriptan en tránsito? | (no aplica si respondiste «No»; si la pregunta aparece: **Sí**) | Las descargas de modelos van por HTTPS. |
| ¿Ofreces una forma de solicitar que se borren los datos? | (no aplica; si aparece: **Sí**, desinstalando o con «Borrar datos») | |

Notas para no equivocarse:
- **Compras:** las procesa Google Play. Google declara sus propios datos; tu app no recibe datos de pago.
- **Reconocimiento de voz:** lo hace el servicio del sistema del teléfono, no tu app. Fénix no recibe el audio.
- **Descargas de modelos:** Hugging Face y alphacephei.com ven la IP, como cualquier descarga; Fénix no les
  manda datos del usuario.
- **Sin analítica, anuncios ni informes de errores:** no hay SDK de terceros que recopile datos.
- Si un día agregas algo que mande datos fuera del teléfono (analítica, informes de errores, sincronización),
  **hay que cambiar este formulario y la política de privacidad antes de publicar esa versión**.
