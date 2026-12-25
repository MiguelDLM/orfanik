# Orfanik

Controlador Android de código abierto (`com.museovirtualnacional.orfanik`) para gorras, mochilas y paneles LED basados en **JieLi AC635N / iPixel / LOY** y **RHXPlus (`RHX8-Q1C`, `64×64`)**, con tienda remota de animaciones, editor de texto y dibujo en vivo, recortador interactivo de imágenes, secuencias/playlists, constructor de firmware custom y actualización OTA Dual-Bank por BLE.

## Características principales

- **Control BLE local 100 % sin nube propietaria**: compatible con pantallas iPixel (`32×16` / `32×32` / `64×64`), LOY (`YSTP01`, `FA02/FA03` y `AE00/AE01/AE02`) y mochilas **RHXPlus (`RHX8-Q1C`, `64×64`)** con autenticación RC5-32/12, transferencia pull `78 E1` / `81 DC` y soporte Wi-Fi AP (`192.168.47.1:25622`).
- **Persistencia y auto-reconexión BLE**: recuerda el último dispositivo conectado y reconecta automáticamente al iniciar la app o al recuperar cobertura.
- **Secuencia / Playlist visual en Inicio**: cuadrícula de 2 columnas con previews LED reales, eliminación rápida (`−` circular), cuadro punteado **`+`** para añadir animaciones/imágenes/texto, edición de duración y transiciones, y compilación en un único programa multiframe autónomo en mochilas RHXPlus.
- **Galería y Tienda en línea (`store/`)**:
  - **Animaciones**: animaciones integradas, Ojos LED y Stickers con slider de velocidad (`1–10`), efectos, bordes, renderizado rápido por `Bitmap` en `64×64` y guardado en **Memorias rápidas (Slots 1–5)** accesibles también desde el botón físico de la gorra.
  - **En línea**: catálogo remoto de animaciones (Arcade NES, Anime, Gorras Icónicas, Bandas de Rock/Metal, Festividades, Ishihara, etc.) con sincronización instantánea vía GitHub API `ETag` (`304 Not Modified`) y caché incremental por versión.
  - **Imágenes**: recortador interactivo a pantalla completa (arrastre en esquinas, proporciones, rotación 90° y regla de tercios) antes de pixelar, 25 efectos oficiales de entrada para RHXPlus, subida de GIFs y generador de códigos QR.
- **Texto y Dibujo en tiempo real**: múltiples fuentes pixel-art, modos de desplazamiento, favoritos y lienzo táctil píxel a píxel (con sincronización debounced en RHXPlus).
- **Utilidades**: 4 estilos de reloj a pantalla completa (sin parpadeo), **cronómetro y cuenta atrás nativos (`rectType = 5`, `Helvetica 19` con color RGB y pausa/reanudar)**, texto opcional arriba/abajo (`rectCount = 2`), luz ambiental, **marcador deportivo personalizable (nombres, colores, `−`/`+`)**, modo ritmo con micrófono y minijuegos (en paneles compatibles).
- **Constructor de Firmware Custom (`firmware/`)**:
  - Parcheo en dispositivo de firmware **AC635N Dual-Bank OTA** con compensación CRC16 GF(2).
  - Nombre BLE exacto (sin sufijo MAC), brillo inicial configurable, logo de arranque GIF89a, botón físico multi-slot, lectura real de batería `AD_CH_VBAT` (`0x82F0`) y herramientas de diagnóstico (`0x80F0`/`0x81F0`).
- **Auto-actualización in-app**: consulta `GitHub Releases` (`MiguelDLM/orfanik`), verifica tamaño, SHA-256 y certificado de firma antes de lanzar el instalador de Android.

## Estructura del repositorio

- [`android/`](android/): aplicación Android nativa (Kotlin + Jetpack Compose + Material 3).
- [`store/`](store/): catálogo remoto de animaciones GIF (`catalog.json`) y paquetes de firmware (`firmware/index.json`).
- [`firmware/`](firmware/): herramientas Python (`ac635n_ufw.py`, `build_firmware_store.py`) y parches C/ASM (`pi32v2`) para AC635N.
- [`docs/`](docs/): documentación técnica del protocolo BLE, formato `YSTP01`, RCSP/JLOTA, RHXPlus y arquitectura.

## Créditos

- **Autor**: [MiguelDLM](https://github.com/MiguelDLM) · Museo Virtual Nacional
- **Ingeniería inversa & OTA**: análisis de protocolo JieLi AC635N Dual-Bank OTA, iPixel y LOY BLE.
