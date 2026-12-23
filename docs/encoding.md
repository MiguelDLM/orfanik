# Codificación de programas, imágenes, texto y dibujo — LOY

Especificación verificada a partir de `node_modules/@yanse-package/tlv/dist/parse_data.js` en `com.yskj.loypro` (`v2.1.29`). Complementa la capa de transporte y framing descrita en [protocol.md](protocol.md).

---

## 1. Jerarquía de un programa (`pkts_program`)

Cuando la app envía un programa completo (`Fn` → `On` → `Rn`), construye una pila de bloques TLV en este orden lógico:

1. **Clave / versión del recurso** (`Tag 53`, opcional si `id_res` es un hash hex de 40 caracteres / 20 bytes + `ts_update` u32 LE).
2. **Cabecera del programa** (`Mn`):
   - `Tag 8` (`0x08`) o `Tag 25` (`0x19` si `cover == 1`): `[0x00, id_pro]` (len 2).
   - `Tag 9` (`0x09`): `1 - data_save` (`0` = guardar en flash, `1` = temporal).
   - `Tag 12` (`0x0C`): `id_pro` (base 0).
   - `Tag 28` (`0x1C`): propiedades de reproducción del programa (`type_bg`, modo `play_loop`/`play_fixed_time`/`play_cmd`, valor u16 LE opcional, `time_sync` u16 LE).
   - `Tag 22` (`0x16`, opcional): calendario/franjas horarias (`info_period_pro`).
   - Para cada región (`Vn`): `Tag 13` (`id_rect`) + `Tag 29` (`0x1D`, `[x, y, w, h]` en u16 LE + `background` u8).
3. **Metadatos + datos de cada ítem** (`$n` → `An` para gráficos o `Nn` para texto/reloj/etc.).
4. **Control de reproducción inmediato** (opcional):
   - Si `show_now == 1`: emite `Tag 54` (`pgm_play`) o `Tag 24` (`0x18`, `[0x02, id_pro, 0x00, mode, value?]`).
5. **Empaquetado final** (`Rn`):
   - Si la suma de bytes de todos los bloques ≤ `en` (`Xo + 37`), se concatenan en **una sola trama** `0xAA 0x55`.
   - Si supera `en`, cada bloque se envuelve en su propia trama `0xAA 0x55` con `sno` autoincremental (`opcode = 2`, `flags = 0xC1`).

---

## 2. Tags TLV de metadatos y fragmentación de recursos

| Tag (dec / hex) | Función | Formato de payload |
|---|---|---|
| `9` (`0x09`) | `data_save` | 1 B: `1 - data_save` (`0` = guardar, `1` = no guardar) |
| `12` (`0x0C`) | `id_pro` | 1 B: índice de programa (base 0) |
| `13` (`0x0D`) | `id_rect` | 1 B: índice de región (base 0) |
| `14` (`0x0E`) | `id_item` | 1 B: índice de ítem (base 0) |
| `17` (`0x11`) | `item_header` | Control de duración/repetición (`fn()`: `[mode, val_lo, val_hi]` donde `mode=0` es `play_loop` y `mode=1` es `play_fixed_time`) + descriptor de tipo (`10` para imagen/GIF; `6` para texto/reloj/etc., `9` para `text_audio`; `11` para `pre_data`). |
| `18` (`0x12`) | `chunk_info` | 7 B: `total_chunks` (u16 LE), `chunk_index` (u16 LE), `chunk_size` (u16 LE, normalmente `960` o `1024`), `type_flag` (u8: `0` = recurso de programa, `1` = upgrade/raw). |
| `19` (`0x13`) | `chunk_data` | Bytes crudos del fragmento de imagen, GIF, texto formateado o firmware. |
| `20` (`0x14`) | `animate` | 3 B: `[type_ani, speed, time_stay]` (`speed` enviado como `ui_speed - 1`). |
| `22` (`0x16`) | `period_pro` | Calendario: fecha inicio (`year u16 LE, month, day`), fecha fin (`year u16 LE, month, day`), bitmask de días de la semana (`week`), nº de franjas y pares horarios (4 B cada uno). |
| `24` (`0x18`) | `show_now` | `[0x02, id_pro, 0x00, mode, value_u16_le?]` (`mode=0` loop, `mode=1` tiempo fijo, `mode=255` sin valor). |
| `25` (`0x19`) | `cover` | En ítems: `[0x02, id_pro, id_rect, id_item]`. En programa: `[0x00, id_pro]`. |
| `28` (`0x1C`) | `pgm_prop` | `[type_bg, mode, (value u16 LE si mode != 2), time_sync u16 LE]`. |
| `29` (`0x1D`) | `rect_pos` | 9 B: `x` (u16 LE), `y` (u16 LE), `w` (u16 LE), `h` (u16 LE), `background` (u8). |

### Tipos de animación (`type_ani` en `Tag 20`)

- Scroll continuo:
  - `left` → `0`
  - `top` → `4`
  - `right` → `27`
- Animación normal: valor numérico de `model_normal` (default `1`).

---

## 3. Codificación de imágenes y GIF

### 3.1. GIF (paso directo)

Si el buffer de entrada empieza por la firma ASCII **`GIF`** (`0x47 0x49 0x46`), la app **no lo re-codifica**: lo envía directamente fragmentado en bloques de tamaño `Xo` (`960`/`1024` bytes) mediante `vn()` → `yn()`, usando `Tag 17` (tipo `10`), `Tag 18` y `Tag 19`.

### 3.2. BMP 24-bit → formato propietario `YSTP01`

Cuando la entrada es una o varias imágenes BMP de 24 bits (`'B','M'`, ≥ 54 bytes), `xn()` / `wn()` / `Tn()` / `Dn()` las convierten al contenedor **`YSTP01`**:

#### Paso 1: corrección gamma

Se construye una tabla LUT de 256 entradas (`wn()`):

```python
lut[i] = int(256 * (((i + 0.5) / 256.0) ** gamma) - 0.5)
```

- Cuando hay escala de grises / corrección activa (`gray > 0`), `gamma` por defecto es **`1.6`** (o `1.0` si está desactivada). Se puede sobrescribir con el campo `gamma` del ítem.
- Los píxeles BMP se leen **de abajo hacia arriba** (convención BMP) con padding de fila alineado a múltiplos de 4 bytes.

#### Paso 2: cuantización de paleta (`Tn()`)

La app cuenta los colores RGB únicos en todos los frames:

- Hasta 2 colores → **`1 bpp`** (paleta de `2` entradas = 6 B)
- Hasta 4 colores → **`2 bpp`** (paleta de `4` entradas = 12 B)
- Hasta 16 colores → **`4 bpp`** (paleta de `16` entradas = 48 B)
- Hasta 256 colores → **`8 bpp`** (paleta de `256` entradas = 768 B)
- Más de 256 colores → **`24 bpp`** (sin paleta; RGB directo)

#### Paso 3: cabecera y cuerpo `YSTP01`

```text
Offset  Tamaño          Campo      Descripción
------  --------------  ---------  ------------------------------------------------------
0       6 B             magic      ASCII "YSTP01"
6       2 B             width      Ancho en píxeles (uint16 LE)
8       2 B             height     Alto en píxeles (uint16 LE)
10      2 B             frames     Número de frames (uint16 LE)
12      2 B             len_valid  Longitud válida (por defecto w, o h si type_ani == 4)
14      1 B             bpp        Profundidad de color: 1, 2, 4, 8 o 24
15      3*(1<<bpp) B    palette    Solo si bpp <= 8 (3 bytes por color)
...     variable        pixels     Filas de abajo hacia arriba:
                                   - si bpp <= 8: índices empaquetados LSB-first por byte
                                   - si bpp == 24: bytes en orden R, G, B (BGR invertido desde BMP)
```

El buffer `YSTP01` resultante se divide en trozos de `Xo` bytes con `Tag 18` + `Tag 19`, igual que un GIF.

---

## 4. Codificación de texto y marcadores dinámicos

Los ítems de tipo `text`, `text_pic`, `text_clock`, `text_timing`, `text_temp_humid`, `text_audio`, `text_part` y `text_weather` pasan por `Nn()` → `In()` → `Pn()`.

### 4.1. Codificación de caracteres

- Para `code < 16`: el texto UTF-8 se convierte a **GB2312** (`utf8_bytes_gb`).
- Para `code >= 16`: se envía como ASCII byte a byte o desde string hexadecimal (`hex`).

### 4.2. Etiquetas de estilo inline

Antes del texto (o al cambiar de segmento en `list_text`), se insertan comandos de control de 1 byte:

| Código | Longitud | Formato |
|---|---|---|
| `0x00` | 7 B | Color: `[0x00, color_font (3B LE), color_bg (3B LE)]` |
| `0x01` | 4 B | Fuente: `[0x01, code, font, size]` (default: `code=1, font=0, size=16`) |
| `0x02` | 2 B | Rotación de texto: `[0x02, rotate / 90]` |
| `0x03` | 3 B | Alineación: `[0x03, axis, value]` (`axis=0` vertical / `1` horizontal / `2` font; `0=top/left`, `1=center`, `2=bottom/right`) |
| `0x04` | 3 B | Espaciado: `[0x04, axis, value]` (`axis=0` entre líneas, `1` entre caracteres) |

### 4.3. Marcadores dinámicos (tokens reemplazados por secuencias `0x06 ...`)

- **Reloj (`text_clock`)**:
  - `{YYYY}` → `06 04 00`
  - `{YY}` → `06 02 00`
  - `{MM}` → `06 02 01`
  - `{DD}` → `06 02 02`
  - `{hh}` → `06 02 03`
  - `{mm}` → `06 02 04`
  - `{ss}` → `06 02 05`
  - `{w}` → día de la semana (`06 00 06 02 07` + tabla GB2312 de lunes a domingo)
- **Temporizador (`text_timing`)**:
  - Prefijo `0x05` (cuenta atrás / reserva) o `0x07 0x08 0x00 0x03` + fecha objetivo de 7 bytes (`year u16 LE, month, day, hour, min, sec`).
  - Tokens: `{N}` (`06 04 08`), `{NNN}` (`06 03 08`), `{NN}` (`06 02 08`), `{hh}` (`06 02 09`), `{mm}` (`06 02 0A`), `{ss}` (`06 02 0B`).
- **Temperatura y humedad (`text_temp_humid`)**:
  - `{T}` → `06 D2 0C`
  - `{H}` → `06 02 0D`
  - `{S}` → `06 33 0E`
  - `{0S}` → `06 13 0E`
  - `{SS}` → `06 32 0E`
  - `{0SS}` → `06 12 0E`

---

## 5. Codificación de dibujo en tiempo real (`rt_draw`, Tag `50` / `0x32`)

A diferencia de `YSTP01`, el mapa de bits de `rt_draw` (`type = 0` y `type = 16`) codificado por `Zn()` es **1 bit por píxel empaquetado MSB-first por fila**, con un único color RGB:

```text
Offset      Tamaño              Campo    Descripción
----------  ------------------  -------  -------------------------------------------
0           1 B                 tag      0x32 (50)
1           1–3 B               length   Longitud TLV (ver protocolo §3)
+0          1 B                 type     0x00 (bitmap)
+1          3 B                 color    RGB 24-bit (little-endian)
+4          2 B                 x0       Esquina superior izquierda X (uint16 LE)
+6          2 B                 y0       Esquina superior izquierda Y (uint16 LE)
+8          2 B                 x1       Esquina inferior derecha X (uint16 LE)
+10         2 B                 y1       Esquina inferior derecha Y (uint16 LE)
+12         h * ceil(w / 8) B   bitmap   1 bit por píxel (bit 7 = píxel más a la izq.)
```

Para `type = 1` (rectángulo) se usa un payload fijo de 13 bytes: `[0x01, color(3B LE), type_rect(0), x0(2B), y0(2B), x1(2B), y1(2B)]`.

---

## 6. Subida de firmware (`jn()`)

El mismo mecanismo de fragmentación `Tag 18` + `Tag 19` se reutiliza para OTA (`opcode = 7`, `type_flag = 1`):

- El paquete `0` incluye una cadena terminada en `\0` con: `"{checksum_4hex},{model},00000000{md5}"` (comas sustituidas por bytes `0x00`).
- Los paquetes `1..N` transportan el binario del firmware en trozos de `Xo` bytes.
- El checksum de validación previo es la suma aritmética simple de todos los bytes del firmware `& 0xFFFF`.
