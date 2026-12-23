# Análisis de Firmware y OTA — Gorra LED (`LED_BLE_XXXXXXXX`)

Este documento recopila el análisis técnico del firmware de la gorra LED usando los logs BLE capturados previamente, el desensamblado de **iPixel Color (`com.wifiled.ipixels` v3.8.1)** y la referencia de arquitectura **JieLi** documentada en `Fogg-1`.

---

## 1. Evidencia de hardware y servicios GATT (captura real)

En la captura BLE de la gorra **`LED_BLE_XXXXXXXX`** (`XX:XX:XX:XX:XX:XX`, MTU negociado `517`) se descubrieron exactamente **3 servicios GATT**:

| Servicio UUID | Característica UUID | Propiedades | Función |
|---|---|---|---|
| `00001800-...` | `00002a00-...` | `READ` | Generic Access (nombre del dispositivo) |
| `000000fa-...` | `0000fa02-...` | `WRITE \| WRITE_NO_RESPONSE` | Canal de control de matriz LED (protocolo iPixel) |
| `000000fa-...` | `0000fa03-...` | `NOTIFY` | Respuestas/ACKs del controlador LED |
| **`0000ae00-...`** | **`0000ae01-...`** | **`WRITE_NO_RESPONSE`** | **Canal JieLi RCSP / OTA (escritura)** |
| **`0000ae00-...`** | **`0000ae02-...`** | **`NOTIFY`** | **Canal JieLi RCSP / OTA (notificaciones)** |

### Confirmación de SoC JieLi
- La presencia nativa del servicio **`0000ae00`** (`AE01` WNR, `AE02` Notify) junto al canal de aplicación `000000fa` coincide **exactamente** con el transporte estándar **JieLi RCSP / `JLOTA`** (`FE DC BA | flags | op | len | payload | EF`).
- Adicionalmente, `com.wifiled.ipixels` v3.8.1 integra directamente el SDK oficial de JieLi (`com.jieli.jl_bt_ota`: `RcspOTA`, `RcspAuth`, `RcspParser`, `DataHandler`) y la librería puente `com.tiro.jlotalibrary.exposed.JLOTA` (`"startOTA 检查JLOTA"`).

---

## 2. Respuestas reales de la gorra (`0x8001` y `0x8005`)

Trama real recibida desde la gorra tras activar notificaciones y enviar `0x8001`:

```text
RX 0x8001 (11B): 0B 00 01 80 82 13 3A 00 00 01 00
```

Desglose:
- `0B 00`: longitud total = 11 bytes (`0x000B`).
- `01 80`: respuesta al comando `0x8001`.
- `82`: byte de tipo de matriz (`0x82` = `130`) → **`32×16` píxeles**.

Trama real recibida al consultar la versión (`0x8005` = `04 00 05 80`):

```text
RX 0x8005 (8B): 08 00 05 80 11 06 01 0A
```

Desglose exacto:
- `08 00`: longitud total = 8 bytes (`0x0008`).
- `05 80`: respuesta al comando `0x8005`.
- `11 06`: `0x11 = 17`, `0x06 = 6` → **`MCU = v17.06` (`1706`)**.
- `01 0A`: `0x01 = 1`, `0x0A = 10` → **`BLE = v1.10`**.

---

## 3. Flujo de actualización OTA en `com.wifiled.ipixels`

En `OTARequest.checkOTA(context, type, cid, pid, macAddress, bleSOTAData)`:

1. **Mapeo de `mcuVersion` → código de placa/firmware (`TR...`)**:
   - `200..299` → `TR2104R003_02`
   - `300..399` → `TR2204R009_03`
   - `400..499` → `TR2104R003_04`
   - `500..599` → `TR2304R004-05` (`508` → `TR2304R004-16`)
   - `700..799` → `TR2104R003-07`
   - `800..899` → `R2305R021_08`
   - `1000..1099` → `TR2304R009-10`
   - `1300..1399` → `R2305R021_13`
   - `2800..4599` → `TR2408R015_28_...` hasta `TR2601R027_43_...` (concatenando `cid + pid`)
2. **Llamada HTTP (`Retrofit`)**:
   - Base URL: `https://api.e-toys.cn/api/`
   - Método: `ApiService.firmwareInfo("137", modelCode, type.toString(), appVersion)` → devuelve `OTAInformation` (`availableVersionCode`, `desc_cn`, URL del binario `.ufw`).
3. **Transferencia BLE**:
   - Descarga el `.ufw` (`OTARequest.getHttpToStream`) y lo pasa a `JLOTA.checkOTA(...)` / `RcspOTA` sobre el servicio `0000ae00` (`AE01` / `AE02`).

---

## 4. Descarga y análisis del firmware oficial (`.ufw`)

### Anuncio BLE real de la gorra (`ScanRecord`)
```text
020106 1109 4C45445F424C455F4343373432344442 08FF 5452 0072 0001 0A
```
- Manufacturer Specific Data (`08 FF`): `54 52` (`"TR"`), `00 72`, `cid = 0001`, `pid = 0A` (`10`).
- Bluetooth Company ID en `dumpsys bluetooth_manager`: `1494` (`0x05D6` = **Zhuhai Jieli Technology Co., Ltd.**), LMP 12 (BLE 5.3).

### Llamada OTA verificada (`manage.heaton.com.cn`)
- `JLOTA.checkOTA` mapea `version = 1706` (`1700..1799`) al prefijo `TR2311R003_2_` + `cid` + `pid` → **`TR2311R003_2_000110`**.
- Endpoint: `POST https://manage.heaton.com.cn/api/rm/getFirmwareInfo?sign=...&timestamp=...&random=...`
  - Firma `sign`: MD5 en minúsculas de los parámetros ordenados + `random` + `timestamp` + `app_key`.
  - Cuerpo y respuesta: `AES/CBC/PKCS7Padding` (256 bits) con IV `0000000000000000`.
- Respuesta del servidor (`status = 0`):
  - `version_no`: `1706` (`desc_en`: `"Fix the known problems."`)
  - `file_path`: `https://images.heaton.com.cn/uploads/firmware/137/1706/TR2311R003_2_000110/20250303/TR2403R005_17_06_000110.ufw`

### Descifrado completo (`chipkey = 0xDB62`) y extracción de `app_area.bin`
Recuperando la clave `chipkey` de 16 bits mediante CRC-16/XMODEM contra `script.ver` (`0x1880`) e `isd_config.ini` (`0x6dc3`), todas las entradas del `.ufw` validan su CRC:
- **`chipkey` de `AC635N` en esta placa**: **`0xDB62`** (modo `enc_blocks` por dirección de archivo para `isd_config.ini`, `script.ver`, `blimit.bin`; `flash.bin` y `flash2.bin..flash4.bin` van en crudo a nivel UFW).
- **`script.ver`**: `AC695X-v0.01-cfg_tool-v0.08`
- **`isd_config.ini` (UFW)**: `CHIP_NAME = AC635N`, `FLASH_SIZE = 0x100000` (1 MB), `PID = TR2403R005`, `ENTRY = 0x1e00120`, `DOWNLOAD_MODEL = USB`.
- **`app_area.bin`** (`flash[0x2220 : 0x2220 + 0x2bd80]` = `179,584 B`, descifrado con `enc_blocks(data, 0xDB62, 0)`):
  - Build ID interno: **`TR2403R005-06`**
  - Nombre BLE base: **`LED_BLE_`** / stack **`JL_BT(BLE)`** / **`JLOTA`**
  - Subsistema de audio/ritmo: **`audio_adc_demo`**
  - **6 animaciones `GIF89a`** embebidas directamente en el binario de fábrica.

---

## 5. Precauciones para custom firmware

1. **No flashear** binarios modificados sin tener primero un mecanismo de recuperación o emulación: la gorra sellada no expone los pines `PA05`/`PB05` (UART) sin abrirla.
2. Aunque ya podemos desempaquetar, verificar CRC y leer el `app_area.bin` completo con `chipkey = 0xDB62`, cualquier `app.bin` modificado para `AC635N` debe respetar la inicialización BLE + `JLOTA` (`0000ae00`) o la gorra quedará sin recuperación inalámbrica.
