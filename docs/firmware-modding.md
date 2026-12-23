# Guía de Arquitectura y Modding de Firmware — Gorra LED (`AC635N` / `TR2403R005`)

Este documento detalla la estructura completa del firmware oficial de la gorra (`TR2403R005_17_06_000110.ufw`) y el procedimiento equivalente al flujo de **Fogg-1** para desempaquetar, inspeccionar, modificar recursos/código y reempaquetar con CRCs válidos.

---

## 1. Mapa del contenedor `.ufw` (`AC635N`)

- **Archivo oficial**: `TR2403R005_17_06_000110.ufw` (`0xf8c00` bytes = 1,018,880 B)
- **Chip / SoC**: **JieLi `AC635N`** (`BR22` / `AC695X` family, arquitectura `pi32v2`, Company ID `0x05D6`)
- **`chipkey` de 16 bits**: **`0xDB62`** (verificado con CRC-16/XMODEM, polinomio `0x1021`, init `0x0000`)
- **Cifrado de cabecera y tabla**: `xor(data, 0xFFFF)`

### Entradas del contenedor UFW

| Índice | Nombre | Offset UFW | Tamaño | Cifrado UFW | CRC-16 |
|---|---|---|---|---|---|
| `[0]` | `flash.bin` | `0x000400` | `0x2e000` (184 KB) | En crudo | OK |
| `[1]` | `info.log` | `0x02e400` | `0x0` | — | OK |
| `[2]` | `isd_config.ini` | `0x02e400` | `0x28c` (652 B) | `enc_blocks(data, 0xDB62, file_off)` | OK (`0x6dc3`) |
| `[3]` | `ota.bin` | `0x02e6a0` | `0x3e445` (255 KB) | En crudo | OK |
| `[4]` | `script.ver` | `0x06cb00` | `0x1b` (27 B) | `enc_blocks(data, 0xDB62, file_off)` | OK (`0x1880`) |
| `[5]` | `flash2.bin` | `0x06cb20` | `0x2f000` (188 KB) | En crudo | OK (`0x8584`) |
| `[6]` | `flash3.bin` | `0x09bb20` | `0x2f000` (188 KB) | En crudo | OK (`0x63df`) |
| `[7]` | `flash4.bin` | `0x0cab20` | `0x2e000` (184 KB) | En crudo | OK (`0xa8af`) |
| `[8]` | `blimit.bin` | `0x0f8b20` | `0x90` (144 B) | `enc_blocks(data, 0xDB62, file_off)` | OK (`0x1382`) |
| `[9]` | `tail.bin` | `0x0f8bc0` | `0x40` (64 B) | En crudo | OK |

> **Diferencia frente a `Fogg-1` (`JL701N`)**: en `AC635N`, `flash2.bin..flash4.bin` también se almacenan en crudo en el `.ufw` (al igual que `flash.bin`, `ota.bin` y `tail.bin`), mientras que `jl_ufw.py` de `Fogg-1` solo incluía `{"flash.bin", "ota.bin", "tail.bin"}` en `RAW_MEMBERS`.

---

## 2. Mapa interno de `flash.bin` y `app_area.bin`

### Directorio raíz de `flash.bin`
- `0x0000c0 .. 0x0020a8`: `uboot.boot` (`0x1fe8` B)
- `0x0020a8 .. 0x00213b`: `isd_config.ini` interno (`UTTX PA05`, `UTRX PB05`, `RESET PB01_08_0`)
- **`0x002220 .. 0x02dfa0`**: **`app_area_head` (`0x2bd80` B = 179,584 B)**, cifrado con `enc_blocks(data, 0xDB62, 0)`

### Tabla interna de `app_area.bin` (descifrada)

| Índice | Nombre | Offset local | Dirección mapeada | Tamaño | CRC-16 |
|---|---|---|---|---|---|
| `[0]` | `app_area_head` | `0x00000` | `0x1e00120` | `0x2bd80` | `0x4a86` |
| `[1]` | **`app.bin`** | `0x00120` | `0x1e00120` | `0x2b8cc` (178,380 B) | **`0x0ac3`** |
| `[2]` | `cfg_tool.bin` | `0x2b9ec` | — | `0x394` (916 B) | **`0x549d`** |
| `[3]` | `VM` | `0xfcf00` | — | `0x2000` (8 KB) | `0xffff` |
| `[4]` | `PRCT` | `0x00000` | — | `0xfcf00` | `0xffff` |
| `[5]` | `BTIF` | `0xfef00` | — | `0x1000` (4 KB) | `0xffff` |

- **Base de ejecución (`ENTRY`)**: `0x1e00120` (confirmado en `isd_config.ini`: `CHIP_NAME = AC635N`, `FLASH_SIZE = 0x100000`, `PID = TR2403R005`).
- **Direcciones virtuales (`VA = 0x1e00000 + offset`) localizadas en `app_area.bin`**:
  - Tabla GATT (`FA02`/`FA03`/`AE01`/`AE02`): `0x1e23ff0 .. 0x1e24070`
  - `LED_BLE_` (prefijo BLE): `0x1e2b8ea`
  - `TR2403R005-06` (build ID): `0x1e1fc5a`
  - `audio_adc_demo` (subsistema ADC/mic): `0x1e1fc0c`
  - `JLOTA`: `0x1e233ee`
- **Herramienta de empaquetado**: [ac635n_ufw.py](../firmware/tools/ac635n_ufw.py) (`verify`, `unpack`, `pack`, `replace-gif`, `rename-ble`) verificada con round-trip **byte-por-byte idéntico** (`BYTE_FOR_BYTE_IDENTICAL=YES`).

---

## 3. Animaciones `GIF89a` de fábrica dentro de `app.bin`

`app.bin` contiene **6 animaciones `GIF89a` (`32×16`)** listas para ejecutarse al arrancar o en modo por defecto:

| # | Offset en `app_area.bin` | Fin | Tamaño | Resolución |
|---|---|---|---|---|
| 1 | `0x1ff1c` | `0x20f46` | `4,138 B` | `32×16` |
| 2 | `0x20f46` | `0x21336` | `1,008 B` | `32×16` |
| 3 | `0x21336` | `0x21459` | `291 B` | `32×16` |
| 4 | `0x21459` | `0x21658` | `511 B` | `32×16` |
| 5 | `0x21658` | `0x21a67` | `1,039 B` | `32×16` |
| 6 | `0x24f78` | `0x25584` | `1,548 B` | `32×16` |

---

## 4. Niveles de modding posibles (de menor a mayor riesgo)

### Nivel 1 — Mod de datos *in-place* (bajo riesgo)
Reemplazar cualquiera de los **6 GIFs de fábrica** dentro de `app.bin` por un `GIF89a` (`32×16`) propio que quepa en `<= tamaño original` (rellenando los bytes sobrantes tras `0x3B` con `0x00`), o editar strings/configuración (`LED_BLE_`, `cfg_tool.bin`) sin mover offsets de código:
1. Modificar los bytes dentro de `app_area.bin`.
2. Recalcular `dcrc` de `app.bin` (`0x0002` del descriptor `app_dir[1]`) y `hcrc` de `app_dir[1]` (`crc16(entry[2:32])`), más `app_area_head`.
3. Re-cifrar `app_area.bin` con `enc_blocks(app_area, 0xDB62, 0)` y escribirlo en `flash.bin[0x2220:0x2dfa0]`.
4. Recalcular el CRC de `flash.bin` en la tabla UFW y re-cifrar la tabla UFW con `xor(..., 0xFFFF)` + CRC de tabla y cabecera.

### Nivel 2 — Parches de código `pi32v2` (`AC635N` / `mem-read` / nuevos comandos)
Como `app.bin` corre mapeado en `0x1e00120` (base `0x1e00000`):
- Se puede desensamblar `app.bin` como **`pi32v2`** (igual que en `Fogg-1/firmware/mods/`), localizar la tabla de dispatch de comandos `00FA` (`FA02`) y `RCSP AE00`, y añadir hooks/mods (por ejemplo `mem-read` sobre `RCSP` o animaciones/efectos propios en MCU).
- **Regla crítica anti-brick**: la gorra sellada no expone `UTTX PA05` / `UTRX PB05` ni `RESET PB01` sin abrirla físicamente. Todo mod de código debe preservar intacta la inicialización de `JL_BT(BLE)` + `JLOTA` (`0000ae00`) para poder recuperar o reflashear por BLE.

---

## 5. Flujo de flasheo OTA por BLE (`JLOTA` / `AE00`)

El protocolo de flasheo OTA de la gorra es el estándar de JieLi RCSP (`com.jieli.jl_bt_ota` / `ota.bin`):
1. Conectar al servicio **`0000ae00`** (`AE01` write without response, `AE02` notify).
2. Completar autenticación **E1 (SAFER+)** sobre RCSP.
3. Fase 1 (`app.bin` corriendo): consultar estado (`03`), verificar marca (`E1`), iniciar modo OTA (`E2`), servir `ota.bin` (`E5`), reiniciar en loader (`0B 00 01`).
4. Fase 2 (`JLOTA` loader anunciando `0x05D6` + `"ATOLJ"`): reconectar, autenticar E1 y transferir el `.ufw` bloque a bloque (`E5` → `E6` → `E7` reboot).

---

## 6. Mod 1 implementado: `mem-read` (`0x80F0`) sobre `FA02`/`FA03`

Se implementó y compiló con el toolchain oficial `pi32v2` (`clang 4.0.1` + `ld`) un hook seguro que añade el comando BLE **`0x80F0`** al dispatcher de `FA02`, **sin tocar `AE00`/`JLOTA`**.

### Mapa de desensamblado localizado (`app.bin` @ `0x01e00000`)
- `0x01e1b762`: `att_write_callback` (`handle == 0x0006` → `FA02` reassembly en `0x4e94`; `handle == 0x0082` → `AE01` RCSP).
- `0x01e17282`: Dispatcher principal de comandos `FA02` (`r11 = 0x4e94`, `r2 = cmd16`, `r0 = pkt_len`).
- `0x01e17432`: Rama final (`0xF004` → `0x01e177f2`, `0xF005` → `0x01e17444`, resto → salida `0x01e172ca`).
- `0x01e1b664`: `fa03_notify(const void *buf, uint32_t len)` (notifica por `FA03` handle `0x0009`).
- `0x01e24f78`: `embedded_6_32x16.gif` (1,130 bytes) → reemplazado por un GIF mínimo válido de 43 bytes (`0x01e24f78..0x01e24fa3`), liberando **1,084 bytes** XIP en `0x01e24fa4..0x01e253e0` (el hook ocupa **142 bytes**).

### Protocolo `0x80F0`
- **Petición (`FA02`)**: `0A 00 F0 80 <addr_u32_LE> <size_u16_LE>` (`size` acotado a `1..240` bytes).
- **Respuesta (`FA03`)**: `<len_u16_LE> F0 80 <data...>` (`len = 4 + size`).

### Construcción y uso
```bash
# Generar UFW parcheado y verificar todos los CRCs:
python3 firmware/mods/mem_read/patch_ufw.py \
  ./TR2403R005_17_06_000110.ufw \
  ./TR2403R005_17_06_000110_memread.ufw

# Leer memoria/flash XIP tras flashear el UFW por JLOTA:
python3 firmware/tools/ble_mem_read.py --addr 0x01e00000 --size 256
python3 firmware/tools/ble_mem_read.py --addr 0x00000000 --size 0x10000 --out sram_dump.bin
```
