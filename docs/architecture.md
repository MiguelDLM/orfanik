# Arquitectura de la app original LOY (`com.yskj.loypro`)

Resumen técnico basado en el análisis estático de `base.apk` (`v2.1.29`, `versionCode=20129`).

## Stack tecnológico

- **Framework**: `uni-app` con **Vue 3** (`compilerVersion: 5.34`, `vueVersion: 3`, `html5+`).
- **Aplicación embebida**: `__UNI__C513196` dentro de `assets/apps/__UNI__C513196/www/`.
- **Lógica principal**: `app-service.js` (~3.2 MB, JS minificado con trazas de ruta originales).
- **Plugins nativos declarados**: únicamente `Html5app-VideoCrop` (`com.html5app.videocrop.VideoCropPlug`) para recorte de video.

## Módulos clave identificados

| Ruta original en build | Responsabilidad |
|---|---|
| `node_modules/@yanse-package/tlv/dist/bytes_deal.js` | Utilidades binarias LE/BE, hex, copias de buffer y primitivas de dibujo (`draw_line`, `bold_line`, `bezier2`). |
| `node_modules/@yanse-package/tlv/dist/parse_data.js` | Construcción de tramas TX, comandos TLV, empaquetado de BMP/GIF y fragmentación de recursos. |
| `node_modules/@yanse-package/tlv/dist/parse_ack.js` | Detección de cabecera `0xAA 0x55`, validación de checksum y parseo de respuestas TLV. |
| `ysble-modules/tssdk/bleManager/bleConnection.ts` | Escaneo BLE, caché de dispositivos, conexiones múltiples y escritura en `FFF2`. |
| `ysble-modules/tssdk/bleManager/bleSendModule.ts` | Partición por MTU, cola de paquetes lógicos, espera de ACK, timeouts y backoff de retardo. |
| `ysble-modules/tssdk/bleManager/bleDataParse.ts` | Reconstrucción de fragmentos entrantes por `FFF1` y enrutado de errores/uploads. |
| `assets/ts/cmd/index.ts` | Fachada de alto nivel (`CMD_MAP`, `getCommand`, `setCommand`, `sendPlayData`, `sendData`). |
| `assets/ts/ble/analysisParseData.ts` | Actualización de estado Vuex/store a partir de los ACKs recibidos. |
| `assets/ts/ble/bleManagement.ts` | Orquestación de conexión, reconexión y flujo de dispositivo en la UI. |

## Familias de páginas / funcionalidades

- **`COMMON`**: `ledSetting`, `playSetting`, `restore`, `setting`.
- **`LOYPLAY`**: lista de dispositivos/BLE, contraseña, texto+imagen, graffiti, GIF/imágenes, creador de GIF, reloj, temporizador, marcador (`scoring`), QR, control remoto, voz/AI voice, videojuegos/gamepad, enlace múltiple (`linkage`), firmware y borradores.
- **`LOYEYES`**: variante para pantallas tipo "ojos LED" con galería, DIY y nube.

## Local vs. nube

- **100 % local (BLE)**: descubrimiento, conexión, consulta de info/resolución, encendido, brillo, rotación, espejo, contraseña, lista de reproducción, dibujo en tiempo real y subida de imágenes/GIF/texto.
- **Endpoints cloud opcionales**:
  - `store-cdn.popled.cn` (catálogo de GIFs, FAQ, archivos y firmware).
  - `wxbtapp.popled.cn` / `wxbtapp-cdn.popled.cn` (login y subida/gestión de recursos públicos).

## Implicaciones para nuestra versión

1. **No necesitamos reverse-enginear ningún backend** ni depender de cuentas/nube para controlar la pantalla.
2. **Prototipo ideal**: empezar con una librería pequeña en Python (`bleak`) que implemente:
   - Framing (`0xAA 0x55`, `length`, `sno`, `flags`, `opcode`, `checksum`).
   - Parser/reconstructor de notificaciones `FFF1`.
   - Comandos básicos (`get_dev_info_all`, `set_power`, `set_light`, `set_rotate`, `rt_draw`).
3. **Siguiente capa**: implementar la conversión de imágenes/texto/GIF y la subida fragmentada de programas (`rt_show`) una vez validados los comandos básicos en la pantalla real.
