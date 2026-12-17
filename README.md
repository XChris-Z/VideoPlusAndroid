# VideoPlus Android (`v1.4.3`)

## ¿Qué es VideoPlus?

Aplicación nativa Android en **Kotlin + Jetpack Compose + Material 3** para descargar y reproducir videos, música, imágenes y carruseles desde **TikTok** (priorizando máxima calidad sin marca de agua), **YouTube**, **Instagram** y **X / Twitter**, 100 % en el dispositivo.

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

- **Motor híbrido 100 % local:**
  - Ruta rápida nativa en Kotlin (`OkHttp`, `NewPipeExtractor` y `MediaMuxer`) para arranque veloz en YouTube, TikTok, fotos y carruseles.
  - Respaldo automático universal con `youtubedl-android` (`yt-dlp`, `FFmpeg`, `Aria2c`) para compatibilidad extendida y conversión MP3.
- **Hoja modal estilo Snaptube (`DownloadOptionsBottomSheet`):**
  - Detección automática de formato al pulsar **DESCARGAR**: bloques claros de **MÚSICA / AUDIO** (`M4A`, `MP3`), **VIDEO MP4** (`Máxima calidad`, `1080p`, `720p`, `480p`), imagen única o selector en cuadrícula para carruseles multi-media.
- **Reproductores y visor integrados:**
  - Reproductor de video estilo YouTube (`Media3 ExoPlayer`) con soporte de rotación horizontal y control de velocidad.
  - Reproductor de música (`Media3`) para archivos MP3 / M4A del historial.
  - Visor nativo de imágenes (`JPG`, `PNG`, `WEBP`, `GIF` animado) con *pinch-to-zoom* y paginador horizontal.
- **Sesiones locales privadas (Cookies):**
  - Inicio de sesión integrado mediante `WebView` para X/Twitter, Instagram y YouTube, guardado exclusivamente en almacenamiento privado del dispositivo (`filesDir/cookies/`) en formato Netscape (incluyendo cookies `#HttpOnly_`).
- **Compatible con Scoped Storage (Android 10–15+):**
  - Exportación directa a galería mediante `MediaStore` (`Movies/VideoPlus`, `Music/VideoPlus`, `Pictures/VideoPlus`) e integración con el menú nativo **Compartir → VideoPlus** (`ACTION_SEND`).
- **Descarga en segundo plano:** `ForegroundService` con notificación persistente de progreso, velocidad, ETA y acción directa de cancelación.

---

## Stack técnico

- **Lenguaje y UI:** Kotlin `2.2.10` · Jetpack Compose BOM `2026.02.01` · Material 3 · Navigation Compose `2.10.2` · Coil 3 (`3.4.0`)
- **Reproducción multimedia:** AndroidX Media3 (`1.11.1`: `media3-exoplayer`, `media3-ui`, `media3-session`)
- **Motor y red:** `youtubedl-android` (`0.18.1`: `library`, `ffmpeg`, `aria2c`) · `NewPipeExtractor` (`0.27.1`) · `OkHttp` (`5.5.1`)
- **Persistencia:** DataStore Preferences (`1.3.0`) · Kotlinx Serialization (`1.9.0`)
- **SDK:** `minSdk 24` · `compileSdk 37` · `targetSdk 37`

---

## Estructura del proyecto

```text
app/src/main/java/com/example/videoplus/
├── core/
│   ├── cookies/     # Gestión local de sesiones WebView y cookies Netscape (#HttpOnly_)
│   ├── engine/      # Wrapper yt-dlp, parser de progreso, detector de plataformas y metadata
│   │   └── fast/    # Motor rápido nativo (OkHttp, NewPipeExtractor, MediaMuxer, MultiMediaExtractor)
│   └── theme/       # Sistema de diseño Liquid Glass (colores, tipografía, formas)
├── data/            # Repositorio DataStore, MediaStoreManager y ThumbnailManager
├── service/         # DownloadService (ForegroundService con notificación en vivo)
├── ui/
│   ├── components/  # DownloadOptionsBottomSheet, tarjetas Glass y barra flotante
│   ├── player/      # VideoPlayerScreen, AudioPlayerSheet e ImageViewerScreen
│   ├── screens/     # HomeScreen, HistoryScreen, SettingsScreen y CookieLoginScreen
│   └── utils/       # MediaIntentHelper (Compartir / Reproducir)
└── viewmodel/       # VideoPlusViewModel y estados reactivos (StateFlow)
```

---

## Compilación y pruebas

```bash
# Ejecutar pruebas unitarias locales
./gradlew :app:testDebugUnitTest

# Compilar APK Debug
./gradlew :app:assembleDebug

# Compilar APK Release (sin minificación R8)
./gradlew :app:assembleRelease
```

> **Nota sobre distribución de APK:** Los binarios APK generados (`> 100 MB` debido a librerías nativas de Python/FFmpeg/Aria2c) están excluidos del control de versiones en `.gitignore`. Para distribuir el APK compilado en GitHub, súbelo en **GitHub Releases** en lugar de versionarlo con Git.

---

Desarrollado por **[XChris-Z](https://github.com/XChris-Z)**.
