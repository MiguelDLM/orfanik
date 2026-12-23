# Protocolo BLE y TLV — Pantallas LED LOY

Especificación obtenida por análisis estático de `com.yskj.loypro` (`v2.1.29`, paquete `node_modules/@yanse-package/tlv` y `ysble-modules/tssdk/bleManager`).

> **Nota**: Los detalles marcados como *verificados* provienen directamente del código de empaquetado/desempaquetado (`parse_data.js`, `parse_ack.js`, `bleSendModule.ts`, `bleDataParse.ts`). Los campos pendientes se ampliarán al analizar el resto de builders y al probar contra hardware real.

---

## 1. Perfil GATT BLE

Todos los dispositivos compatibles (`LOY-*`, p. ej. `LOY-B3`, `LOY-C7`..`C10`, `LOY-CARLIGHT`, etc.) comparten los mismos UUIDs estándar de 16 bits expandidos:

| Rol | UUID | Propósito |
|---|---|---|
| **Service** | `0000FFF0-0000-1000-8000-00805F9B34FB` | Servicio principal de control |
| **Write** | `0000FFF2-0000-1000-8000-00805F9B34FB` | Envío de comandos y datos hacia la pantalla |
| **Notify** | `0000FFF1-0000-1000-8000-00805F9B34FB` | Respuestas ACK y eventos `upload` desde la pantalla |

### Parámetros de transporte

- **MTU negociado**: la app solicita hasta `512` bytes (`defaultConfig.mtuSize = 512`).
- **Tamaño de fragmento BLE (*slice*)**: `mtu - 3` (fallback legacy observado: `180` bytes).
- **Retardo entre escrituras (`writeDelay`)**: `5 ms` por defecto; si falla una escritura se duplica adaptativamente hasta `max(10 * writeDelay, 100)` ms.
- **Tamaño máximo de paquete lógico de recursos**: `1024` bytes por defecto (`cmd_index.ts` ajusta `set_pkt_size(960, GSize_max_pkt_tlv)`).

---

## 2. Estructura de trama (binario, *little-endian*)

```text
Offset  Tamaño  Valor / Campo   Descripción
------  ------  --------------  ---------------------------------------------------------
0       2 B     0xAA 0x55       Magic header (21930 en uint16 LE)
2       2 B     0xFF 0xFF       Reservado / dirección broadcast (65535 en uint16 LE)
4       2 B     length          Longitud de [6 .. fin] = len(tlv) + 4 + crc_size (uint16 LE)
6       2 B     sno             Número de secuencia (uint16 LE)
8       1 B     flags           Default: 0xC1 (ver bits abajo)
9       1 B     opcode          Tipo de mensaje / comando
10      N B     tlv_payload     Uno o más bloques [Tag, Length, Value...]
fin-2   0/2 B   checksum        Presente solo si (flags & 0x80) != 0
```

> **Longitud total en bytes de la trama**: `length + 6`.

### Bits de `flags` (byte 8)

- **Bit 7 (`0x80`)**: si es `1`, incluye un checksum de 2 bytes al final de la trama.
- **Bit 6 (`0x40`)**: si es `1`, solicita ACK. Cuando la app envía sin esperar ACK (`unack == 1`), hace `flags &= 0xBF` (`0xC1` → `0x81`).
- **Valor por defecto**: `0xC1` (`193` decimal).

### Checksum

Suma aritmética simple de todos los bytes de la trama excluyendo los 2 bytes finales del checksum:

```python
checksum = sum(frame[:-2]) & 0xFFFF  # escrito en uint16 little-endian en frame[-2:]
```

### Opcodes conocidos (byte 9)

| Dirección | Opcode (hex / dec) | Significado |
|---|---|---|
| TX (app → LED) | `0x02` (`2`) | `SET` (escritura de configuración / comando) |
| TX (app → LED) | `0x03` (`3`) | `GET` (consulta de estado / parámetros) |
| TX (app → LED) | `0x07` (`7`) | Transferencia / descarga (`dowmload`) |
| RX (LED → app) | `0x82` (`130`) / `0x84` (`132`) | ACK de comando: `byte[10] == 0` → `ok`; distinto de `0` → `errcode` |
| RX (LED → app) | `0x83` (`131`) | Respuesta a `GET` con uno o varios TLV (`ack` o `multi_ack`) |
| RX (LED → app) | `0x06` (`6`) | Evento `upload` espontáneo (p. ej. puntuación de juego o cambio de programa) |

> En el buffer de salida de `parse_data.js`, cada paquete lógico puede venir prefijado con 2 bytes de longitud (o 6 bytes en modo 2). `bleSendModule.ts` separa los paquetes lógicos buscando `0xAA 0x55` y leyendo `length` en `[pos+4..pos+5]`.

---

## 3. Codificación TLV

Cada elemento dentro del payload tiene formato `Tag | Len | Value`:

- **`Tag`**: 1 byte (`uint8`).
- **`Len`**:
  - Si `len < 128`: 1 byte directo.
  - Si primer byte == `0x81` (`129`): longitud en el siguiente 1 byte (`len_len = 2`).
  - Si primer byte == `0x82` (`130`): longitud en los siguientes 2 bytes en LE (`len_len = 3`).
- **`Value`**: `len` bytes.

---

## 4. Catálogo de Tags TLV verificados

| Tag (dec / hex) | Nombre interno | Descripción y formato observado |
|---|---|---|
| `4` (`0x04`) | `power` / `energy_saving` | Encendido/apagado (`type=0/1`), programación semanal (`type=2`), estado por defecto (`type=128`: `status_def`, `off_rc`) o ahorro energético (`type=129`: `val`). |
| `6` (`0x06`) | `light` | Brillo fijo (`type=0`, `value_fix`; si es `0`, la app fuerza `15`) o por franjas horarias (`type=1`, lista de `{value, HH:MM}`). |
| `10` (`0x0A`) | `dev_info` | Cadena ASCII separada por comas: `id_dev,ver_a,ver_b,model,expend[,cid,...]`. |
| `23` (`0x17`) | `param_io` | Configuración/lectura de pines IO y temporizadores asociados (`type=0,1,4,5`). |
| `27` (`0x1B`) | `param_dev` | Geometría y driver del panel: `width` (u16 LE), `height` (u16 LE), `polar_data`, `polar_oe`, `type_color`, `gray`, `decoder`, `type_scan`, `polar_nodecoder`, `line_bank`, `segment`, `delay_frame`, `rate_frame`, `backgroup`, `data_out[]`. |
| `37` (`0x25`) | `sync` | Sincronización (`1 B`). |
| `45` (`0x2D`) | `pgm_flicker` | Parpadeo de programa: `type` (u8), `count_pgm` (u8), `time` (u32 LE). |
| `47` (`0x2F`) | `rotate` | Rotación de pantalla: valor = `ángulo / 90` (`0, 1, 2, 3` ↔ `0°, 90°, 180°, 270°`). |
| `50` (`0x32`) | `rt_draw` | Dibujo en tiempo real (píxeles, rectángulo relleno o puntos sueltos; ver §5). |
| `51` (`0x33`) | `ani_num` | Parámetros de animación/reloj/marcador (`type=0..5`). |
| `52` (`0x34`) | `telecontrol` | Configuración/estado de control remoto (`model`, `model_ex`, teclas o `bind_mac`). |
| `53` (`0x35`) | `pgm_key` | Claves/hashes de programas almacenados (`id_pro` + 20 B hex cada entrada). |
| `54` (`0x36`) | `pgm_play` | Selección y modo de reproducción de lista (`model`, `index`, `ids_pro[]` base 0). |
| `55` (`0x37`) | `pwd` | Consulta/configuración de contraseña (`type=1` incluye valor ASCII). |
| `56` (`0x38`) | `global_ani` | Animación global (`type`, `val`, `speed`, `time_stay`). |
| `57` (`0x39`) | `channel_color` | Mapeo de color de canales (`type`, `arr_color[]`). |
| `58` (`0x3A`) | `mirror` | Modo espejo (`1 B`). |
| `62` (`0x3E`) | `sensor` | Configuración de sensor (`type`, `val`). |

---

## 5. Dibujo en tiempo real (`rt_draw`, tag `0x32`)

Permite actualizar zonas de la pantalla sin reenviar un programa completo:

- **`type = 0`**: mapa de bits/región rectangular `(x0, y0) → (x1, y1)` con matriz `data` de tamaño `(x1 - x0 + 1) * (y1 - y0 + 1)` y `color` de 3 bytes (RGB).
- **`type = 1`**: rectángulo (`type_rect = 0`):
  ```text
  [0]    0x32 (50)    Tag
  [1]    0x0D (13)    Len
  [2]    0x01         type = 1
  [3..5] color        3 B (LE)
  [6]    type_rect    0
  [7..8] x0           u16 LE
  [9..10] y0          u16 LE
  [11..12] x1         u16 LE
  [13..14] y1         u16 LE
  ```
- **`type = 16`**: lista de coordenadas `[[x, y], ...]`; la app calcula el bounding box, arma una máscara booleana y reutiliza el codificador de `type = 0`.

---

## 6. Códigos de error observados (`ack.errcode`)

| Código | Significado en la app |
|---|---|
| `3` | Error reportado que permite continuar el parseo en `bleDataParse.ts` |
| `10` | Error de datos (`app.data_error`) |
| `13` | Requiere autenticación por contraseña |
| `14` | Estado de autenticación por contraseña |
| `111` | Funcionalidad no soportada por el firmware |
| `255` | Trama ACK demasiado corta / fallo genérico |

---

## 7. Fragmentación y reconstrucción en recepción (RX)

`bleDataParse.ts` mantiene un buffer residual (`last_buf`, hasta `256` bytes) porque las notificaciones BLE en `FFF1` pueden llegar partidas:

1. Si el buffer empieza por `AT` (`65, 84`), lo trata como respuesta AT y no como TLV.
2. Concatena `last_buf + chunk` y llama a `parse_ack_ex()`.
3. Según `pkt_info.state`:
   - `-1`: no se encontró `0xAA 0x55`, limpia `last_buf`.
   - `2`: el último byte es `0xAA`, conserva `[0xAA]` esperando `0x55`.
   - `1`: cabecera encontrada pero trama incompleta; guarda desde `pos_h`.
   - `0`: trama completa; despacha `handleCompleteData()` y reprocesa los bytes sobrantes si existen.

---

## 8. Ejemplo de trama: consultar `dev_info_all`

Payload TLV para `get_dev_info_all` (sin `dev_key`):

- Tag `10` (`0x0A`), Len `0x00` → `dev_info`
- Tag `27` (`0x1B`), Len `0x00` → `param_dev`
- Tag `4` (`0x04`), Len `0x00` → `power`
- Tag `6` (`0x06`), Len `0x00` → `light`

```text
Payload TLV: 0A 00 1B 00 04 00 06 00          (8 bytes)
Length [4..5]: 8 + 4 + 2 = 14 (0x0E 0x00)
Sno [6..7]:    1 (0x01 0x00)
Flags [8]:     0xC1
Opcode [9]:    0x03 (GET)

Trama sin checksum (18 bytes):
AA 55 FF FF 0E 00 01 00 C1 03 0A 00 1B 00 04 00 06 00

Checksum = sum(...) & 0xFFFF = 0x03FF → LE: FF 03

Trama completa (20 bytes):
AA 55 FF FF 0E 00 01 00 C1 03 0A 00 1B 00 04 00 06 00 FF 03
```

*(Ejemplo pendiente de validación en vivo contra la pantalla LED.)*

---

## 9. Próximas secciones a documentar

- Codificación exacta de `rt_show` (envío de programas: `text`, `graphic`, `text_pic`, `text_clock`, `text_timing`, `text_temp_humid`, `text_audio`, `text_part`, `text_weather`).
- Conversión BMP 24-bit y GIF a frames con ajuste de gamma (`gamma = 1.6` cuando hay corrección activa).
- Subida de recursos por bloques (`Xo = 960 / 1024`) y control de `id_res`.
