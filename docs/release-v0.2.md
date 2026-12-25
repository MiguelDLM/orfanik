# Orfanik v0.2

Compatibilidad completa verificada en hardware real para mochilas LED **RHXPlus (`RHX8-Q1C`, `64×64`)**, nuevo editor interactivo de recorte de imágenes, cuadrícula visual de **Secuencia / Playlist**, relojes/marcador rediseñados y optimización de rendimiento en galería.

## Novedades

- **Compatibilidad RHXPlus (`RHX8-Q1C`, `64×64`) verificada en vivo**:
  - Handshake BLE `AE 01`, autenticación RC5-32/12 (`59 A0` → `89 A1`), transferencia pull (`78 E1` / `81 DC`) y soporte de Wi-Fi AP (`192.168.47.1:25622`).
  - Serializador exacto (`0x00 0xFF`, `ScanF code=321`, planos físicos `BRG`, `grey = 0`, bloque `ProPhoneMsg` y suma final `u32 BE`).
  - Control de encendido/apagado (`08`/`09`), brillo (`0xF0..0xFF`), sincronización de hora (`0x07`) y dibujo en vivo con debounce.
- **Imágenes y editor interactivo de recorte (`PhotoCropDialog`)**:
  - Editor a pantalla completa con arrastre directo en las 4 esquinas, desplazamiento interior, máscara oscura uniforme, regla de tercios, rotación `90°` y proporciones (`Libre`, `Panel`, `1:1`, `4:3`, `3:4`) respetando barras del sistema.
  - El recorte y rotación se aplican en alta resolución **antes** de pixelar al panel.
  - Selector con los **25 efectos oficiales** de entrada/transición (`Estática` real `0x01`, `Brillo`, `Aleatorio`, `Cortina`, `Cerrar/Abrir`, `Persiana`, `Scroll`, `Láser`, etc.).
- **Secuencia / Playlist visual en Inicio**:
  - Disponible tanto para **mochilas RHXPlus** como para **gorras iPixel / LOY**.
  - Tarjetas con vista previa LED real, botón circular `−` para eliminar, cuadro punteado **`+`** para añadir animaciones, imágenes o texto, y editor de duración (`1–30 s`) y transición (`Directo`, `Fundido`, `Barrido →`, `Barrido ←`, `Destello`).
  - En RHXPlus se compila en **un único programa multiframe** autónomo (cero envío continuo por BLE y transiciones instantáneas).
- **Relojes, Cronómetro, Cuenta atrás y Marcador**:
  - 4 diseños de reloj a pantalla completa (**Digital con fecha**, **Apilado HH / MM**, **Marco neón** y **Analógico**), actualizando en RHXPlus únicamente cuando cambia el minuto (sin parpadeo).
  - **Cronómetro** (`0xFB = 0x00`) y **Cuenta atrás** (`0xFB = 0x01`) separados y nativos (`rectType = 5`, tipografía grande `Helvetica 19` `63×23` sin punto final, colores `BRG` dinámicos, duración en minutos personalizable, pausar/reanudar/detener y soporte de texto opcional arriba/abajo con `rectCount = 2`).
  - **Marcador deportivo** completo con nombres y colores personalizables por equipo, botones `−`/`+` y reinicio `0–0`.
- **Galería fluida y control de velocidad**:
  - Nuevo slider de **Velocidad (`1–10`)** aplicable a mochila y gorra.
  - Renderizado rápido por `Bitmap` + `FilterQuality.None` en miniaturas `64×64` para desplazamiento fluido sin lag.
- **Documentación técnica**:
  - [docs/rhxplus-protocol.md](../docs/rhxplus-protocol.md) actualizado con las Secciones 7, 8 y 9 (guía de expansión a otros modelos RHXPlus).

## Verificación

- 45/45 tests unitarios (`testDebugUnitTest`) en verde.
- APK release firmado con el certificado de producción de Orfanik (`upload-keystore.jks`).
- **Nota de actualización desde `v0.1`**: la primera release `v0.1` fue publicada con firma de depuración (`Android Debug`). Al actualizar a `v0.2` por primera vez, desinstala `v0.1` antes de instalar `orfanik-v0.2.apk`; a partir de `v0.2` la auto-actualización in-app funcionará sin desinstalar.
