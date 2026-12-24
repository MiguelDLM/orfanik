# Orfanik

Controlador Android de código abierto (`com.museovirtualnacional.orfanik`) para gorras, mochilas y paneles LED basados en **JieLi AC635N / iPixel / LOY**, con tienda remota de animaciones, editor de texto y dibujo en vivo, constructor de firmware custom y actualización OTA Dual-Bank por BLE.

## Características principales

- **Control BLE local 100 % sin nube propietaria**: compatible con pantallas iPixel (`32×16` / `32×32` / `64×64`) y LOY (`YSTP01`, `FA02/FA03` y `AE00/AE01/AE02`).
- **Persistencia y auto-reconexión BLE**: recuerda el último dispositivo conectado y reconecta automáticamente al iniciar la app o al recuperar cobertura.
- **Galería y Tienda en línea (`store/`)**:
  - **Animaciones**: animaciones integradas, Ojos LED y Stickers con efectos, bordes, encadenamiento con transiciones y guardado en **Memorias rápidas (Slots 1–5)** accesibles también desde el botón físico de la gorra.
  - **En línea**: catálogo remoto de 96 animaciones (Arcade NES, Anime, Gorras Icónicas, Bandas de Rock/Metal, Festividades, Ishihara, etc.) con sincronización instantánea vía GitHub API `ETag` (`304 Not Modified`) y caché incremental por versión.
  - **Imágenes**: subida de imágenes/GIFs propios y generador de códigos QR.
- **Texto y Dibujo en tiempo real**: múltiples fuentes pixel-art, modos de desplazamiento, favoritos y lienzo táctil píxel a píxel.
- **Utilidades**: relojes, cronómetro, temporizador, luz ambiental, marcador deportivo, modo ritmo con micrófono y minijuegos (en paneles LOY compatibles).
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
