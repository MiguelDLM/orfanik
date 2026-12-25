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

## 5. Conexión Wi-Fi (TCP/UDP) y Sistema de Contraseñas

Las mochilas/controladores RHXPlus pueden operar tanto por **BLE** como por **Wi-Fi (AP directo o STA)**, usando las mismas tramas `AA 55 AA 55 ... 04`.

### 5.1 Transporte Wi-Fi (`TCP` / `UDP`)
- **Puerto TCP del controlador**: **`25622`** (`0x6416`, verificado en `LEDManager::connectToController`, `0x445b2f8`, timeout de conexión `3000 ms`).
- **Descubrimiento UDP (`RHXCommand::udpSearch`, `0x450b1ac`)**:
  - `LEDManager::sendUdpSearchCommand()` (`0x4489cdc`) abre un `QUdpSocket` local y envía por broadcast en las interfaces activas:
    `AA 55 AA 55 02 24 <localPort:u16_BE> 02 00 04`
- **Gestión Wi-Fi (`RHXCommand`)**:
  - `changeWiFiName(ssid)` (`0x4509c74`): `AA 55 AA 55 00 00 89 80 <len> <cifrado([CA, ssid_len, ssid_utf8..., pad8])> 04`.
  - `changeWiFiPwd(pwd)` (`0x45095d4`): si tiene menos de 8 caracteres rellena hasta 8; envía el cambio cifrado con `RHXCrypto`.
  - `setWiFiAccessPwd(pwd)` (`0x450b664`): `AA 55 AA 55 00 00 89 C0 <len> <cifrado([CA, pwd_len, pwd_utf8..., pad8])> 04`.
  - `closeWiFi(state, flag)` (`0x4506f60`): `AA 55 AA 55 00 00 <0F|1A> <state:u8> 04`.

### 5.2 Dos contraseñas independientes
El propio binario declara explícitamente:
> *"The network card password and WiFi are independent and must be initialized separately."*

1. **Contraseña del Hotspot Wi-Fi (AP)**:
   - Longitud permitida: **6 a 16 caracteres** (`"Password length cannot be less than 6"`, `"Password length cannot be greater than 16"`).
   - Contraseñas de fábrica habituales presentes en la app: **`88888888`** / **`12345678`**.
2. **Contraseña de la tarjeta / configuración avanzada (`checkPwd` / Safe Mode)**:
   - Longitud máxima: **8 caracteres** (`"The maximum password length is 8"`).
   - Se solicita al entrar en configuración de hardware, cambios de red o secciones protegidas de la tarjeta.
   - **Flujo challenge-response verificado**:
     1. El cliente envía `RHXCommand::intoSafeMode` (`0x4508aa8`): `AA 55 AA 55 00 00 0E 01 04`.
     2. El controlador responde con un bloque cifrado.
     3. En `RHXCommand::checkPwd` (`0x4508b34`), la app elimina los 9 bytes de cabecera y 1 de cola, **descifra** el challenge con `RHXCrypto::crypto(..., mode=1)`, conserva los 4 bytes del reto, añade `[pwd_len:u8] + pwd_utf8`, rellena con `0x00` a múltiplo de 8 bytes y lo **cifra** con `RHXCrypto::crypto(..., mode=0)` para enviarlo de vuelta.

### 5.3 Cifrado `RHXCrypto` (`0x450c328` – `0x450c4cc`)
- Cifrador por bloques de **64 bits (8 bytes)** (`uint32_t v0, v1`), **RC5-32/12** (`w = 32`, `rounds = 12`, constante en `0x4043610`: `[0x20, 0x0c, 0x10, 0x02]`) con rotaciones dependientes de los datos:
  - Whitening inicial en `encipher`: `v0 += 0x8C546EC0`, `v1 += 0xEFC58278` (inverso en `decipher`: `+0x73AB9140`, `+0x103A7D88`).
  - Tabla de 26 subclaves `S[0..25]` (`uint32_t` LE en `.rodata` `0x4045f50`):
    ```text
    0x8C546EC0, 0xEFC58278, 0xF75565D0, 0x344F5F35, 0xE89B90AE, 0xC0B223A2,
    0x974C46FB, 0x485F5F8C, 0xF3190670, 0xF25EEE6C, 0x1F3266C1, 0xFDE17066,
    0x607ED91D, 0xFA70780A, 0xC2D2D368, 0x50AC4C1E, 0x0837C948, 0x4A48351C,
    0xF96E2CB7, 0xB558E569, 0x476EC9B0, 0x0029931A, 0x4A7A3661, 0x4FA86F35,
    0x056DE029, 0x4FF13261
    ```
- Solo se aplica a comandos sensibles (contraseñas, cambio de SSID/Wi-Fi, handshake de modo seguro); **no** cifra los comandos normales BLE ni el envío de frames (`sendByBluetooth`).

### 5.4 Vídeo / Animación (`GenerateData::makeVideoData`, `0x43f91f4`)
- Itera la lista de `QImage` de la animación.
- Si `rot > 0`, aplica rotación `QTransform::rotate(-90.0 * rot)` antes de serializar cada frame con `getBmpData` (con `width` alineado a múltiplos de 8, compatible con paneles **`64×64`**).

---

## 6. Análisis de compatibilidad con Orfanik

### 6.1 Qué comparte con la arquitectura actual de Orfanik
Orfanik (`LoyBleManager` + `LedProtocolKind`) ya soporta múltiples familias sobre BLE (`LOY_YSTP`, `LOY_FA02`, `IPIXEL`) usando:
- Escaneo BLE y conexión GATT con negociación de MTU (`requestMtu(517)`).
- Escritura fragmentada por chunks y suscripción a notificaciones (`0x2902` = `01 00`).
- Abstracción de capacidades por protocolo (`DeviceCapabilities` en `LedViewModel`).

### 6.2 Brechas y trabajo necesario para soportar mochilas RHXPlus

| Área | Estado actual en Orfanik | Qué falta para RHXPlus |
|---|---|---|
| **Detección BLE (`LoyBleManager`)** | Detecta `FFF0` (LOY), `00FA` (iPixel) y `AE00` (JLOTA) | Añadir `LedProtocolKind.RHXPLUS`: detectar por nombre (`RHX*` / `RHXPlus*`) o por servicio GATT con Write + Notify cuando no coincide con `FFF0`/`00FA`, y enviar handshake `AE 01` + `0x83` (`readVersion`) |
| **Comandos básicos (`RhxProtocol.kt`)** | No existe | **Listo para implementar**: `powerOn` (`08`), `powerOff` (`09`), `bright` (`0A`), `correctionTime` (`07`), `readVersion` (`83`), `readSetting` (`82`), `ask` (`FF`) |
| **Transferencia fragmentada** | `YstpEncoder` / `IPixelProtocol` | Implementar `packageDataFragment` (`DC 02` con `offset`/`total` u32 BE y suma de bytes u32 BE) + `completeConfirm` (`DC 04`) y parser de ACK `A5 00 5A ...` / `A5 00 A5 ...` |
| **Contenedor de programa (`GenerateData`)** | Usa RGB24 / GIF89a directo | **Pendiente de completar**: el cuerpo interno de `GenerateData::generate` (`0x43d5164`, ~2 KB de máquina de estados con `RHXScreen`/`RHXProgram`/`RHXInfo`) define la cabecera de programa (resolución, coordenadas de `RHXRect`, velocidad, efecto, fuente y frames comprimidos con RLE `0xA5`). Se recomienda capturar 1 envío real por **Bluetooth HCI snoop** en Android o decompilar `GenerateData::generate` por completo para validar la cabecera exacta de `RHXPlus` |
| **Dimensiones y capacidades** | `32×16`, `32×32`, `64×64` | Confirmar en hardware real la resolución exacta de la mochila RHXPlus (habitualmente `32×32`, `48×48` o `64×64`) y el rango válido de brillo (`0x0A`) |

### 6.3 Conclusión de viabilidad
La integración es **totalmente viable** sin servidor ni nube propietaria: el transporte BLE de RHXPlus va **en claro**, usa framing Big-Endian sencillo (`AA 55 AA 55 00 00 ... 04`) y el protocolo de fragmentación (`DC 02` / `DC 04`) más los comandos de energía, brillo, reloj y lectura ya quedaron completamente documentados. Para completar el envío de imágenes/GIFs/texto con 100 % de fidelidad en hardware real, el siguiente paso recomendado es obtener una captura **HCI snoop** de un envío desde `com.rhxled.led_cp` hacia la mochila física (o completar el desensamblado de `GenerateData::generate`) para fijar los bytes exactos de la cabecera de programa.

---

## 7. Hallazgos verificados en hardware real (`RHX8-Q1C`, `64×64`)

- **Identidad (`readVersion` `0x83`)**: devuelve 3 bytes `D8 18 05` (`0xD8` = `216` = `RHX8-Q1C`, familia `cardF` / `LN882H_F`).
- **Configuración (`readSetting` `0x82`) sobre Wi-Fi AP (`192.168.47.1:25622`)**:
  - La mochila asigna direcciones en la subred `192.168.47.x` (AP en **`192.168.47.1:25622`**). `RhxWifiClient` sondea ahora tanto `192.168.47.1` como `192.168.4.1`.
  - Respuesta de 84 bytes (`len=81`), `64×64`, código de escaneo **`161` (`0xA1`)** (`1/16`, `perW=64`, `perH=32`).
  - `readSupportedFunctions` (`AC 05 ...`): responde `00 00 00 00 A5 00 A5 00 AC 05 88 00`.
- **Negociación BLE (`AE 01`)**: el controlador responde `A5 00 A5 00 AE 01 88 07 01 F4 01 F4 01 01 00 04`, fijando un tamaño máximo de escritura BLE de **`500` bytes** (`0x01F4`) y `WriteWithResponse` para comandos y datos.
- **Autenticación BLE**: reto `AA 55 AA 55 00 00 59 A0 08 <8B> 04`; respuesta `89 A1` cifrada con `RhxCrypto` (`RC5-32/12`); éxito `59 A1`.
- **Control en vivo verificado**:
  - Encendido/apagado inmediato: `08` / `09` (`0D …` corresponde a la programación horaria).
  - Brillo: rango `0xF0..0xFF` (`0xEF + nivel`, `nivel ∈ 1..16`).
  - ACK corto: byte único `0x88`.
- **Flujo pull de transferencia BLE verificado en vivo**:
  1. Inicio `78 E1`: `AA 55 AA 55 00 00 78 E1 00 00 00 00 <totalSize:u32_BE>` (16 bytes, sin `0x04`). El controlador usa ese tamaño para pedir los datos.
  2. Solicitud del controlador: **`AA 55 AA 55 81 DC 02 <offset:u32_BE> <len:u32_BE> ... 04`** (prefijo `AA 55 AA 55`, no `A5 00 A5 00`).
  3. Progreso: `AA 55 AA 55 81 DC 03 <offset:u32_BE> <total:u32_BE> <current:u32_BE> 04`.
  4. Cierre: `AA 55 AA 55 81 DC 04 ... <status> ... 04` (`0x88` = OK), tras lo cual la app responde `DC 04 00 00 04`.
- **Estado del contenedor de programa (`RhxProgramBuilder.kt`)**: el transporte BLE transfiere el 100 % de los bytes y recibe `0x88`, pero la visualización en la `RHX8-Q1C` aún requiere alinear la configuración de pantalla / árbol interno con un envío real válido para `ScanF code=161` (`1/16`, `64×32`).

