# Grabadora de llamadas

App Android que graba automáticamente las llamadas de **teléfono** y de **WhatsApp**,
las guarda en el teléfono y las **transcribe sin conexión** (el audio nunca sale del móvil).

Pensada para el Vivo X200 FE (Android 15), sirve para cualquier Android 12 o superior.

## Qué hace

- Graba todas las llamadas automáticamente (teléfono y WhatsApp / WhatsApp Business).
- Lista de **números excluidos**: se elige un contacto de la agenda o se escribe el número.
  Si eliges el contacto, también se excluyen sus llamadas de WhatsApp (se compara por nombre).
- Guarda los archivos en carpetas públicas del teléfono, que **no se borran al desinstalar la app**:
  - Audio: `Recordings/GrabadoraLlamadas/` (WAV)
  - Transcripciones: `Documents/GrabadoraLlamadas/` (TXT)
- Transcribe en español con [Vosk](https://alphacephei.com/vosk/) al colgar, con marcas de tiempo `[mm:ss]`.
- Reproductor, compartir audio o texto y borrar desde la app.

## Instalar

1. Descarga `GrabadoraLlamadas.apk` de la pestaña **Actions** del repositorio
   (último run de «Grabadora de llamadas (APK)» › Artifacts) y descomprime el zip.
2. Ábrelo en el teléfono y permite instalar apps de origen desconocido.
3. Abre la app y sigue la pantalla **Configuración inicial**:
   1. Concede los permisos.
   2. Activa el servicio de accesibilidad. En Android 15, si sale «Ajuste restringido»:
      *Información de la app › ⋮ › Permitir ajustes restringidos*, y vuelve a intentarlo.
   3. Quita la restricción de batería. En Vivo, además: *Ajustes › Batería › Consumo en segundo plano › Permitir consumo alto*,
      y bloquea la app con el candado en la vista de recientes.
   4. Descarga el modelo de español (unos 40 MB, una sola vez).
4. **Desactiva el servicio de accesibilidad de Cube ACR** para que no compitan por el micrófono.

## Limitaciones (importantes)

- Sin root, Android no deja a ninguna app acceder directamente a la línea de la llamada. La app graba
  por el micrófono, así que **tu voz se oye bien, pero la de la otra persona puede quedar baja**, sobre todo
  con el auricular. Con el altavoz se oye perfectamente. Si sale bajo o en silencio, prueba otra
  *Fuente de audio* o sube *Amplificar volumen* en Ajustes.
- La transcripción no separa quién habla, y el modelo pequeño de Vosk comete errores con audio de mala calidad.
- WAV a 16 kHz ocupa unos 115 MB por hora de llamada.
- En las llamadas de teléfono, las excluidas se graban y se borran al colgar (el número se lee del registro de llamadas).

## Aviso legal

En España es legal grabar una conversación en la que participas, pero no difundirla sin consentimiento.
En otros países puede ser obligatorio avisar a la otra persona. Infórmate de la ley que te aplica.

## Compilar

Android Studio, o `./gradlew assembleRelease` con el SDK de Android 35.
La clave `app/grabadora.keystore` (contraseña `android`) solo sirve para que las actualizaciones
se instalen encima de la versión anterior; no es un secreto.
