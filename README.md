<div align="center">

# VideoPlus

**Descargador multimedia nativo y 100% local para Android**  
Videos, música, fotos y carruseles de YouTube, TikTok, Instagram y X (Twitter) sin servidores externos ni anuncios.

[![Última versión](https://img.shields.io/github/v/release/XChris-Z/VideoPlusAndroid?style=for-the-badge&label=%C3%9Altima%20versi%C3%B3n&color=8B2CF5)](https://github.com/XChris-Z/VideoPlusAndroid/releases/latest)
[![Actualizado](https://img.shields.io/github/release-date/XChris-Z/VideoPlusAndroid?style=for-the-badge&label=Actualizado&color=1F2937)](https://github.com/XChris-Z/VideoPlusAndroid/releases)
[![Android](https://img.shields.io/badge/Android-100%25%20Local-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/XChris-Z/VideoPlusAndroid/releases/latest)

</div>

---

## ¿Qué es VideoPlus?

**VideoPlus** es una aplicación nativa para Android diseñada para descargar y gestionar contenido multimedia directamente en tu dispositivo con fluidez y privacidad. Todo el procesamiento, la extracción de enlaces, la conversión y el guardado en galería ocurren **exclusivamente en tu teléfono**, sin depender de servidores intermedios ni servicios de terceros.

---

## Capturas de pantalla

<div align="center">
  <table>
    <tr>
      <td align="center">
        <img src="docs/screenshots/inicio.png" width="210" alt="Inicio y detección rápida" /><br />
        <sub><b>Inicio y detección rápida</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/selector.png" width="210" alt="Menú de calidad y carrusel" /><br />
        <sub><b>Menú de calidad y carrusel</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/historial.png" width="210" alt="Historial con miniaturas" /><br />
        <sub><b>Historial con miniaturas</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/ajustes.png" width="210" alt="Sesiones locales y actualizaciones" /><br />
        <sub><b>Sesiones locales y actualizaciones</b></sub>
      </td>
    </tr>
  </table>
</div>

---

## Características principales

* **Motor híbrido de alta velocidad:** combina extracción y descarga nativa en Kotlin (`OkHttp`, `NewPipeExtractor` y `MediaMuxer`) para inicios rápidos en YouTube y TikTok (priorizando videos sin marca de agua), utilizando `yt-dlp` y `FFmpeg` embebidos como respaldo universal automático cuando un enlace requiere conversión o soporte avanzado.
* **Menú interactivo al descargar:** al pegar un enlace y pulsar descargar, se despliega un selector adaptado al contenido detectado:
  * **Videos y música:** elección directa de calidad de video (`Máxima`, `1080p`, `720p`, `480p`) o extracción de audio (`M4A`, `MP3`).
  * **Fotos y carruseles (Instagram, X y TikTok):** vista previa en cuadrícula para seleccionar individualmente qué fotos o videos de la publicación deseas guardar.
* **Reproductor y visor integrados:** reproduce tus descargas dentro de la app sin salir a aplicaciones externas, con soporte para múltiples formatos de video (`MP4`, `MKV`, `WEBM`), audio (`MP3`, `M4A`, `OPUS`, `WAV`) e imágenes (`JPG`, `PNG`, `WEBP`, `GIF` animados) con zoom táctil, rotación horizontal y navegación entre archivos.
* **Historial inteligente y gestión real de almacenamiento:** organiza tus archivos con miniaturas guardadas localmente, título real, filtros por tipo (*Videos*, *Audio*, *Imágenes*), etiquetas explícitas de formato y búsqueda rápida. Al eliminar un elemento del historial, también se borra el archivo físico del almacenamiento del teléfono respetando los permisos de *Scoped Storage* (`MediaStore`).
* **Integración con el menú Compartir:** envía enlaces directamente desde YouTube, TikTok, Instagram o X usando *Compartir → VideoPlus*.
* **Actualizaciones integradas:** comprueba nuevas versiones publicadas en GitHub Releases, notifica cuando hay una actualización disponible y permite descargar e instalar el APK firmado desde **Ajustes** conservando tu historial y sesiones.

---

## Privacidad y uso de Cookies (100% Local)

Algunas plataformas como **Instagram** o **X (Twitter)** restringen el acceso a publicaciones con varias fotos, cuentas privadas que ya sigues o contenido con límite de edad si no detectan una sesión iniciada. Para resolverlo sin comprometer tu cuenta, VideoPlus incluye un inicio de sesión local opcional en **Ajustes → Cuentas y Cookies**.

Es importante tener total claridad sobre cómo funciona:

* **No borra, modifica ni publica nada en tu cuenta:** la sesión se utiliza estrictamente en modo lectura para solicitar los enlaces de descarga de las publicaciones que tú eliges. Nunca interactúa con tus seguidores, mensajes, publicaciones ni configuraciones.
* **Tus datos nunca salen de tu teléfono:** el inicio de sesión se realiza directamente en la página oficial de cada plataforma mediante un `WebView` local y las cookies se guardan únicamente en el almacenamiento privado de tu dispositivo. VideoPlus no tiene servidores propios, telemetría ni acceso remoto a tus credenciales.
* **Control total en cualquier momento:** puedes usar la app sin iniciar sesión para contenido público y desconectar o eliminar tus cookies locales cuando quieras desde **Ajustes**, sin afectar tu cuenta real ni los archivos que ya descargaste.

---

## Stack Técnico

| Capa | Tecnologías |
| :--- | :--- |
| **Lenguaje e Interfaz** | Kotlin, Jetpack Compose, Material 3 (diseño *Liquid Glass*) |
| **Motor Nativo Rápido** | `OkHttp`, `NewPipeExtractor`, Android `MediaMuxer`, extractor nativo de carruseles/imágenes |
| **Motor Universal (Respaldo)** | `youtubedl-android` (`yt-dlp`), `FFmpeg` local |
| **Reproducción y Visor** | AndroidX `Media3` (`ExoPlayer`), `Coil` + `coil-gif` |
| **Almacenamiento y Sistema** | `MediaStore` (*Scoped Storage*), `Room` / `DataStore`, `WorkManager`, `FileProvider`, `Foreground Service` |
| **CI/CD y Distribución** | GitHub Actions (compilación y firma automática de APK) + GitHub Releases API |

---

## Versiones y Descarga

Las versiones se compilan, firman y publican automáticamente mediante **GitHub Releases**. Los indicadores de abajo reflejan en tiempo real la última versión disponible sin necesidad de editar este documento:

[![Última Release](https://img.shields.io/github/v/release/XChris-Z/VideoPlusAndroid?style=for-the-badge&label=Versi%C3%B3n%20actual&color=8B2CF5)](https://github.com/XChris-Z/VideoPlusAndroid/releases/latest)
[![Fecha de lanzamiento](https://img.shields.io/github/release-date/XChris-Z/VideoPlusAndroid?style=for-the-badge&label=%C3%9Altima%20actualizaci%C3%B3n&color=2563EB)](https://github.com/XChris-Z/VideoPlusAndroid/releases/latest)
[![Estado del Build](https://img.shields.io/github/actions/workflow/status/XChris-Z/VideoPlusAndroid/release.yml?style=for-the-badge&label=Build%20APK)](https://github.com/XChris-Z/VideoPlusAndroid/actions)
[![Total de descargas](https://img.shields.io/github/downloads/XChris-Z/VideoPlusAndroid/total?style=for-the-badge&label=Descargas&color=10B981)](https://github.com/XChris-Z/VideoPlusAndroid/releases)

* **Descargar el último APK firmado:** [Ir a la última versión disponible (Latest Release)](https://github.com/XChris-Z/VideoPlusAndroid/releases/latest)
* **Historial de versiones y notas de cambios:** [Ver todas las versiones publicadas](https://github.com/XChris-Z/VideoPlusAndroid/releases)
* **Actualización desde la app:** si ya tienes VideoPlus instalado, recibirás una notificación cuando salga una nueva versión o podrás actualizar directamente desde **Ajustes → Buscar actualizaciones**.

---

<div align="center">
Desarrollado por <strong>XChris-Z</strong>
</div>
