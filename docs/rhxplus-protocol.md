# Protocolo RHXPlus (`com.rhxled.led_cp`) y Análisis de Compatibilidad

> **Fuente**: ingeniería inversa directa del APK `com.rhxled.led_cp` (`lib/arm64-v8a/libLED_CP_arm64-v8a.so`, ARM64 stripped con tabla `.dynsym` intacta, Qt5 + QML + `libdCore.so`).

---

## 1. Arquitectura de la aplicación original

- **Paquete Android**: `com.rhxled.led_cp` (Qt5 sobre Android, NDK r27c).
- **Motor principal**: `libLED_CP_arm64-v8a.so` (73 MB):
  - `LEDManager`: gestión de BLE (`QLowEnergyController` / `QLowEnergyService`), TCP/UDP Wi-Fi, cola de envío y máquina de estados (`processAsynData`, `analyzeData`).
  - `RHXCommand`: construcción de tramas de control y fragmentos de programa.
  - `RHXPublicTools::insertVal`: serialización de enteros **Big-Endian**.
  - `GenerateData`: compilación de pantallas (`RHXScreen`), imágenes (`getBmpData`), compresión RLE (`zipData`) y `CRC-16/MODBUS` (`crc16`).
- **Modelos de tarjeta detectados en `.rodata`**: `RHXPlus`, `RHX8-Q2C`, `RHX8-Q4A1`, `RHX8-Q8B`, `RHX8-Q10`, `RHX8-T8`, `RHX8-W2`, `RHX8-W4m`, `RHX8-32W320C`, `RHX8-32W512C`, `RHX8-32W1024C`, `RHX8-64W512C`, `RHX8-128WUN4096`, `RHX8-256WUN4096`, `RHX8-512WUN2048`.

---

## 2. Descubrimiento y transporte BLE (`LEDManager`)

A diferencia de **iPixel** (`000000fa`) o **LOY** (`0000fff0`), `com.rhxled.led_cp` **no fija un UUID de servicio único** al buscar características GATT:

1. En `LEDManager::findBluetoothService()` (`0x448c210`) itera todos los servicios GATT descubiertos en el controlador.
2. En `LEDManager::findBluetoothCharacteristic(QLowEnergyService*)` (`0x448c574`) inspecciona cada característica válida:
   - **Escritura (`TX`)**: cualquier característica con propiedad `Write` (`0x08`, bit 3) o `WriteSigned`/`Extended` (`0x40`, bit 6).
   - **Notificación (`RX`)**: cualquier característica con propiedad `Notify` (`0x10`, bit 4). Activa el descriptor CCCD `0x2902` escribiendo `01 00` (`fromHex("0100")`).
   - Si el servicio contiene ambos (`w24 == 2`), lo selecciona como canal activo y ejecuta `sendBTCmdMTU()`.
3. **Fragmentación BLE** (`LEDManager::sendByBluetooth`, `0x4448cb8`):
   - **Sin cifrado en BLE**: aunque existe `RHXCrypto::crypto`, `sendByBluetooth` envía las tramas en claro.
   - Divide el `QByteArray` en bloques de tamaño `chunkSize` (valor almacenado en `[this + 0x56c]`, derivado del MTU negociado) y llama a `QLowEnergyService::writeCharacteristic` con `WriteWithResponse` o `WriteWithoutResponse`.

---

## 3. Formato de tramas `RHXCommand`

Todos los comandos BLE siguen una estructura común verificada en `RHXCommand::setCmdHead` (`0x4506950`) y métodos asociados:

```text
[AA 55 AA 55] [00 00] [CMD] [PAYLOAD...] [04]
```

- **Preámbulo**: `AA 55 AA 55` (4 bytes).
- **Reservado / Flags**: `00 00` (2 bytes).
- **Opcode (`CMD`)**: 1 byte (en algunos comandos seguido de un sub-opcode).
- **Enteros multibyte**: **Big-Endian** (`RHXPublicTools::insertVal`, `0x4518d34`).
- **Terminador**: `04` (1 byte).

### Tabla de comandos verificados

| Método (`RHXCommand::*`) | Dirección | Trama hexadecimal exacta | Descripción |
|---|---:|---|---|
| `sendBTCmdMTU()` | `0x448c924` | `AA 55 AA 55 00 00 AE 01 <mtu:u16_BE> <mtu:u16_BE>` | Negocia/informa tamaño de paquete BLE al conectar |
| `powerOnImmediately` | `0x450b12c` | `AA 55 AA 55 00 00 08 04` | Encendido inmediato del panel |
| `powerOffImmediately` | `0x450b0ac` | `AA 55 AA 55 00 00 09 04` | Apagado inmediato del panel |
| `bright(level)` | `0x45072a4` | `AA 55 AA 55 00 00 0A <level:u8> 04` | Ajuste de brillo |
| `correctionTime` | `0x4507334` | `AA 55 AA 55 00 00 07 <sec> <min> <hour> <day> <month> <dow> <year...> 04` | Sincronización de reloj (`dow`: domingo = `0`) |
| `initialization(mode)` | `0x450b5d4` | `AA 55 AA 55 00 00 1B <mode:u8> 04` | Inicialización |
| `readSetting` | `0x4508e74` | `AA 55 AA 55 00 00 82 04` | Lectura de configuración del controlador |
| `readVersion` | `0x450937c` | `AA 55 AA 55 00 00 83 04` | Consulta de versión (enviado al inicio de `startSendingProc`) |
| `adjust(mode)` | `0x4509b18` | `AA 55 AA 55 00 00 87 03 <01\|02> 04` | Ajuste de parámetro |
| `readSupportedFunctions` | `0x450aac0` | `AA 55 AA 55 00 00 AC 05 00 00 00 00 00 00 04 00 04` | Consulta de capacidades extendidas |
| `packageDataFragment` | `0x450b25c` | `AA 55 AA 55 00 00 DC 02 <offset:u32_BE> <total:u32_BE> 00 00 <data...> <sum:u32_BE> 00 00 04` | Envío de fragmento de programa/imagen (`sum` = suma de bytes de `<data>`) |
| `completeConfirm` | `0x450b530` | `AA 55 AA 55 00 00 DC 04 00 00 04` | Confirmación de transferencia completa |
| `ask` | `0x4506ee0` | `AA 55 AA 55 00 00 FF 04` | Keep-alive / consulta de estado |

---

## 4. Formato de datos, compresión y respuestas

### 4.1 Compresión RLE (`GenerateData::zipData`, `0x43f4164`)
- Byte de escape: `0xA5`.
- Si aparece `0xA5` literal → se emite `A5 00`.
- Si un byte `B != 0xA5` se repite `N >= 4` veces (máximo `254` = `0xFE`) → se emite `B, 0xA5, (N - 1)`.
- En caso contrario → se emiten los bytes literales sin cambios.

### 4.2 Checksum CRC-16 (`GenerateData::crc16`, `0x440268c`)
- **CRC-16/MODBUS**: valor inicial `0xFFFF`, polinomio reflejado `0xA001`.

### 4.3 Datos de imagen (`GenerateData::getBmpData`, `0x43d260c`)
- Si `colorCount == 0` y profundidad `<= 8 bpp`: alinea el ancho a múltiplos de `8` píxeles rellenando cada fila con `0x00`.
- Si `colorCount != 0` o profundidad `> 8 bpp`: alinea el ancho a múltiplos de `8` multiplicado por `bytesPerPixel` (`depth / 8`), rellenando con `0x00`.

### 4.4 Respuestas BLE (`LEDManager::processAsynData`, `0x44abee8`)
El receptor acumula notificaciones en un buffer y reconoce:
- Tramas `A5 00 5A ...` de 8 bytes (ACK corto) o terminadas en `A5 00 A5 00 AC ?? 88 ??` (respuesta completa).
- Tramas de 8 bytes `A5 00 A5 ?? FF 00 00 00` (avance / confirmación de fragmento).
- Tramas `?? ?? AA 55 00 00 59 ...` (datos de estado / versión).

---

## 5. Análisis de compatibilidad con Orfanik

### 5.1 Qué comparte con la arquitectura actual de Orfanik
Orfanik (`LoyBleManager` + `LedProtocolKind`) ya soporta múltiples familias sobre BLE (`LOY_YSTP`, `LOY_FA02`, `IPIXEL`) usando:
- Escaneo BLE y conexión GATT con negociación de MTU (`requestMtu(517)`).
- Escritura fragmentada por chunks y suscripción a notificaciones (`0x2902` = `01 00`).
- Abstracción de capacidades por protocolo (`DeviceCapabilities` en `LedViewModel`).

### 5.2 Brechas y trabajo necesario para soportar mochilas RHXPlus

| Área | Estado actual en Orfanik | Qué falta para RHXPlus |
|---|---|---|
| **Detección BLE (`LoyBleManager`)** | Detecta `FFF0` (LOY), `00FA` (iPixel) y `AE00` (JLOTA) | Añadir `LedProtocolKind.RHXPLUS`: detectar por nombre (`RHX*` / `RHXPlus*`) o por servicio GATT con Write + Notify cuando no coincide con `FFF0`/`00FA`, y enviar handshake `AE 01` + `0x83` (`readVersion`) |
| **Comandos básicos (`RhxProtocol.kt`)** | No existe | **Listo para implementar**: `powerOn` (`08`), `powerOff` (`09`), `bright` (`0A`), `correctionTime` (`07`), `readVersion` (`83`), `readSetting` (`82`), `ask` (`FF`) |
| **Transferencia fragmentada** | `YstpEncoder` / `IPixelProtocol` | Implementar `packageDataFragment` (`DC 02` con `offset`/`total` u32 BE y suma de bytes u32 BE) + `completeConfirm` (`DC 04`) y parser de ACK `A5 00 5A ...` / `A5 00 A5 ...` |
| **Contenedor de programa (`GenerateData`)** | Usa RGB24 / GIF89a directo | **Pendiente de completar**: el cuerpo interno de `GenerateData::generate` (`0x43d5164`, ~2 KB de máquina de estados con `RHXScreen`/`RHXProgram`/`RHXInfo`) define la cabecera de programa (resolución, coordenadas de `RHXRect`, velocidad, efecto, fuente y frames comprimidos con RLE `0xA5`). Se recomienda capturar 1 envío real por **Bluetooth HCI snoop** en Android o decompilar `GenerateData::generate` por completo para validar la cabecera exacta de `RHXPlus` |
| **Dimensiones y capacidades** | `32×16`, `32×32`, `64×64` | Confirmar en hardware real la resolución exacta de la mochila RHXPlus (habitualmente `32×32`, `48×48` o `64×64`) y el rango válido de brillo (`0x0A`) |

### 5.3 Conclusión de viabilidad
La integración es **totalmente viable** sin servidor ni nube propietaria: el transporte BLE de RHXPlus va **en claro**, usa framing Big-Endian sencillo (`AA 55 AA 55 00 00 ... 04`) y el protocolo de fragmentación (`DC 02` / `DC 04`) más los comandos de energía, brillo, reloj y lectura ya quedaron completamente documentados. Para completar el envío de imágenes/GIFs/texto con 100 % de fidelidad en hardware real, el siguiente paso recomendado es obtener una captura **HCI snoop** de un envío desde `com.rhxled.led_cp` hacia la mochila física (o completar el desensamblado de `GenerateData::generate`) para fijar los bytes exactos de la cabecera de programa.
