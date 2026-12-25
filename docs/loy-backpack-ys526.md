# Mochila LED LOY (`YS526*` / `EXYB-AS#GGMJXZ180`)

Documentación técnica del hardware y perfil BLE/TLV observado en una mochila LED **LOY** (`64×64` RGB) y plan de compatibilidad para **Orfanik**.

> **Privacidad:** este documento omite intencionalmente direcciones MAC, sufijos de serie completos, IPs locales/VPN y la IP de servidor en la nube devuelta por el dispositivo.

---

## 1. Resumen de hardware y transporte

| Parámetro | Valor observado |
|---|---|
| Nombre BLE (prefijo) | `YS526*` |
| Modelo (`DEV_INFO` `parts[1]`) | `EXYB-AS#GGMJXZ180` |
| Firmware (`DEV_INFO` `parts[2]`) | `V2.9.1#V20` |
| Módulo / SDK (`0x02`) | `CMIOT` |
| Resolución (`0x0B` / `0x1B`) | `64×64` |
| Tipo de color (`0x1B` byte `7`) | `3` (RGB color completo) |
| Escala de grises (`0x1B` byte `8` - 1) | `7` |
| Rotación inicial (`0x2F`) | `0x02` (`180°`) |
| Flags de capacidad (`DEV_INFO`) | `server`, `tc`, `pwd`, `remote`, `car_linkage`, `HS:2`, `MTU:512`, `power` |
| Servicio GATT principal | `0000fff0-0000-1000-8000-00805f9b34fb` |
| Característica TX (Host → Mochila) | `0000fff2-0000-1000-8000-00805f9b34fb` (`write-without-response`) |
| Característica RX (Mochila → Host) | `0000fff1-0000-1000-8000-00805f9b34fb` (`notify`) |
| Característica nombre GAP (`0x1800`) | `00002a00-0000-1000-8000-00805f9b34fb` (`read`, `write`) |
| MTU negociado | `512` bytes |
| Protocolo BLE | **LOY `AA 55 FF FF` TLV** (mismo framing que `LoyProtocol.kt`) |
| Wi-Fi local (anunciado en `0x01`) | Puertos TCP `9001` y `9090` (modo `open`, sin IP STA asignada) |
| Servidor nube (anunciado en `0x03`) | `auto,<cloud_ip>,9091,30` — **no requerido** para control local por BLE |

---

## 2. Perfil TLV capturado (`GET`, opcode `0x03`)

Sondeo realizado sobre el framing `AA 55 FF FF <len:u16LE> <sno:u16LE> <flags=0xC1> <opcode=0x03> <tlv> <sum:u16LE>`.
Se sondearon tags hasta `0x47`; respondieron **21 tags activos**:

| Tag | Nombre / Rol | Payload observado (sanitizado) | Notas |
|---|---|---|---|
| `0x01` | Config Wi-Fi AP/STA | `<mac>,9001,9090,open,0.0.0.0,0.0.0.0,0.0.0.0,0.0.0.0` | Expone puertos TCP locales `9001` / `9090` |
| `0x02` | Módulo / SDK | `CMIOT` | Plataforma del firmware |
| `0x03` | Endpoint nube | `auto,<cloud_ip>,9091,30` | No necesario para operación BLE |
| `0x04` | `POWER` | `00 01` | Encendida |
| `0x05` | Horario / params tiempo | `d0 07 01 01 00 04 1f 00 00` | Parámetros de programación horaria |
| `0x06` | `LIGHT` | `00 01` | Brillo (rango esperado `1..15`) |
| `0x07` | Estado / flags | `ff ff` | — |
| `0x0A` | `DEV_INFO` | `<id>,EXYB-AS#GGMJXZ180,V2.9.1#V20,server,tc,<hex_id>,pwd,remote,car_linkage,HS:2,MTU:512,power` | Ver nota de mapeo en §3 |
| `0x0B` | Geometría compacta | `40 00 40 00 03 01 00 00 00 00 ff 00` | `64×64` LE desde offset 0, color `3` |
| `0x1A` | Parámetros internos | `c8 08 08` | — |
| `0x1B` | `PARAM_DEV` | `00 40 00 40 00 07 00 03 08 25 00 00 01 00 ff 01 00 01 02 03 04 05` | `readU16LE(1)=64`, `readU16LE(3)=64`, `typeColor=value[7]=3`, `gray=value[8]-1=7` |
| `0x1E` | Bloque de estado (40 B) | `00 c2 01 ...` | Telemetría / estado extendido |
| `0x1F` | Flags extendidos | `07 00 00 00 00` | — |
| `0x21` | Parámetros hardware | `10 0e 20` | — |
| `0x25` | `SYNC` | `00` | — |
| `0x28` | Reservado / estado | `00 00 00 00` | — |
| `0x2A` | Capacidad / parámetro | `30 75 00 00` | `u32LE = 30000` (posible límite de memoria/velocidad) |
| `0x2D` | `PGM_FLICKER` | `00 00 00 00 00 00` | Control de parpadeo de programa |
| `0x2F` | `ROTATE` | `02` | `2 × 90° = 180°` |
| `0x35` | `PGM_KEY` | `b2 e4 25 6b` | Clave / hash de programa actual |
| `0x36` | `PGM_PLAY` | `01 01 01 02` | Slots / estado de reproducción |
| `0x37` | `PWD` | `02` | Flag de soporte/estado de contraseña |

---

## 3. Estado actual en Orfanik (comparativa)

La pila LOY existente en Orfanik ya cubre la base del protocolo de esta mochila:

- **Descubrimiento (`LoyBleManager.kt`)**: el filtro por UUID `0000FFF0` ya detecta dispositivos `YS526*` sin cambios.
- **Framing y MTU (`LoyBleManager.kt:369-373, 494`)**: solicita `requestMtu(512)` y usa chunks de `(currentMtu - 3).coerceIn(20, 512)`, lo que coincide con `MTU:512` reportado por el dispositivo. Dado que `FFF2` solo expone `write-without-response`, `effectiveAck` queda correctamente en `false` con retardo inter-chunk de `6 ms`.
- **Parser de `PARAM_DEV` (`LoyAckParser.kt:161-169`)**: lee `width = readU16LE(value, 1) = 64`, `height = readU16LE(value, 3) = 64`, `typeColor = value[7] = 3`, `gray = value[8] - 1 = 7`. **Ya funciona correctamente** para `YS526*`.
- **Capacidades (`LedViewModel.kt:623-648`)**: para `LedProtocolKind.LOY` con `h >= 32` ya habilita:
  - `supportsHardwareGames = true`
  - `supportsProgramSlots = true`
  - `supportsMirror = true`
  - `supportsQrCode = true`
  - `supportsExtendedClocks = true`
  - `availableRotations = listOf(0, 90, 180, 270)`

### Diferencias y riesgos detectados

1. **Mapeo de `DEV_INFO` (`LoyAckParser.kt:145-160`)**:
   - Actualmente asigna `version = "${parts[1]}_${parts[2]}"` y `model = parts[3]`.
   - En `YS526*`, `parts[1]` es el **modelo** (`EXYB-AS#GGMJXZ180`), `parts[2]` es la **versión** (`V2.9.1#V20`) y `parts[3]` es el flag `"server"`.
2. **Orientación física del panel (`ROTATE = 0x02`, `180°`) — Verificado en vivo**:
   - El valor inicial `0x02` (`180°`) es la **orientación correcta de montaje** del panel físico (al cambiarlo a `0°`, el texto nativo de la mochila se puso de cabeza).
   - **No** se debe forzar `ROTATE = 0°` al conectar.
   - Con `ROTATE = 180°`, la imagen de prueba `YSTP01` (`bpp=2`, filas *bottom-to-top* como `YstpEncoder.kt`) mostró la barra **«T»** invertida antes de volver al texto almacenado; queda por confirmar si `YSTP01` en `YS526*` requiere invertir el orden vertical de filas (*top-to-bottom*) o si aplica solo en `YS526*`.
3. **Flags `HS:2`, `car_linkage`, `pwd` (`0x37`) — Verificado en vivo**:
   - Los comandos `SET` (`opcode 0x02`) para `LIGHT`, `ROTATE` y la subida completa de `YSTP01` (`1051 B`, 5 frames, `chunkSize = 960`) respondieron con **`ACK 0x82` código `0x00`** sin requerir contraseña.
4. **Juegos hardware (`0x30`) y sensor (`0x3E`)**:
   - No respondieron al sondeo `GET` (`0x01..0x47`), por lo que conviene validar en vivo si los juegos hardware funcionan o si deben ocultarse para `YS526*`.

---

## 4. Resultados de pruebas en vivo (NUC)

| Prueba | Comando | Respuesta | Resultado |
|---|---|---|---|
| Leer encendido | `GET POWER (0x04)` | `op=0x83 body=04020001` | Encendida |
| Leer brillo inicial | `GET LIGHT (0x06)` | `op=0x83 body=06020001` | Nivel `1` |
| Leer rotación inicial | `GET ROTATE (0x2F)` | `op=0x83 body=2f0102` | `180°` (normal de montaje) |
| Cambiar brillo | `SET LIGHT = 5` + `GET` | `op=0x82 body=00` / `06020005` | OK (sin contraseña) |
| Subir `YSTP01` `64×64` | 5 frames (`1051 B`, `bpp=2`, `save=False`) | 5× `op=0x82 body=00` | OK (`T` blanca salió invertida) |
| Cambiar rotación a `0°` | `SET ROTATE = 0` + `GET` | `op=0x82 body=00` / `2f0100` | OK — el texto nativo quedó de cabeza |
| Restaurar rotación a `180°` | `SET ROTATE = 2` + `GET` | `op=0x82 body=00` / `2f0102` | OK — restaurado |

### Límites del firmware stock (`V2.9.1#V20`) vs. soluciones en app (sin mod de firmware)

| Función | Comportamiento stock `YS526*` | Estrategia en Orfanik (multi-dispositivo) |
|---|---|---|
| Animaciones / GIF | Requiere `PGM_PLAY (0x36)` tras subir para no volver al texto default | Codificar animación como GIF89a + `saveToFlash=true` + `setPgmPlay` |
| Dibujo libre (`RT_DRAW 0x32`) | Usa orden **`R, G, B`** (no `B, G, R`); se pinta encima del programa activo | `writeRgb` en `LoyProtocol.kt` + limpiar con `YSTP01` negro antes de dibujar |
| Texto con estilos/gradientes | `buildTextProgram` usa fuente interna GB2312 del firmware y `R,G,B` | Renderizar exactamente el preview a `YSTP01` (estático) o `GIF89a` (animado) + `setPgmPlay` |
| Marcador personalizado | `ANI_NUM type=3` no admite nombres ni colores de equipo | Renderizar `renderScoreboardFrame` a `YSTP01` (`saveToFlash=true` + `setPgmPlay`) |
| Minijuegos (`0x30`) | Soportados (`Tetris`, `Snake`, `Graffiti`) | D-pad elevado + botón `Rotar / Acción` (`GameOpt.DONE = 100`) |
| Cronómetro / Timer | `ANI_NUM type=1/2` inicia pausado; no admite texto arriba/abajo | Enviar `GameOpt.START (115)` tras iniciar; UI oculta color/etiqueta en LOY stock |
| Reloj nativo (`ANI_NUM type=0`) | Todos los `fmt` (`0..4`) muestran el mismo diseño | Sincronización RTC real vía **`Tag 0x05`** (9 B: `year:u16LE, month, day, hour, min, sec, 0, 0`); UI muestra solo el reloj nativo |
| Orientación `YSTP01` | Panel con `ROTATE = 180°` nativo; `YSTP01` bottom-to-top salía invertido verticalmente | `flipY = true` en `YstpEncoder.encodeRgbFrame` solo para `LOY` con `h >= 32` (sin tocar `ROTATE` ni dispositivos legacy) |
| Modo `Secuencia` | No soporta múltiples slots con `setPgmPlay(1, 0, [slot])` (deja el estado bloqueado) | Compilar toda la secuencia en un único **`GIF89a`** en bucle con `timeStay = timeSync = totalSec` (sin streaming continuo) |

> **Verificación final:** animaciones GIF, texto animado completo, marcador personalizado (al derecho y sin espejo), dibujo libre (`R,G,B`), reloj sincronizado (`Tag 0x05`), cronómetro/temporizador (`GameOpt.START`), minijuegos con controles y modo **Secuencia** funcionan en hardware real sin modificar el firmware stock.
> **Compatibilidad:** todos los ajustes específicos están acotados a `LOY` (`h >= 32` cuando aplica) con defaults seguros para no alterar `RHXPlus`, `iPixel` ni otros dispositivos `LOY`.

---

## 5. Plan de compatibilidad

### Fase 1 — Mejora de identificación y metadatos (bajo riesgo)
- Ajustar `LoyAckParser.kt` (`LoyTags.DEV_INFO`) para separar correctamente `model` (`EXYB-AS#GGMJXZ180`), `version` (`V2.9.1#V20`) y flags (`server`, `tc`, `pwd`, `remote`, `car_linkage`, `HS:2`, `MTU:512`, `power`) sin romper otros dispositivos LOY existentes.
- Exponer una etiqueta descriptiva en `capabilitiesFor(...)` (p. ej., `"Mochila LOY (64×64)"`).

### Fase 2 — Pruebas en vivo desde NUC (validación de protocolo)
- Probar comandos `SET` (`opcode = 0x02`) no destructivos y verificar `ACK 0x82` con código `0x00`:
  1. `LIGHT` (cambiar brillo y restaurar valor original).
  2. `POWER` (apagar/encender o confirmar estado).
  3. Color sólido / `YSTP01` estático `64×64` (verificar orientación con `ROTATE = 180°`, orden de canales RGB y velocidad de carga con `MTU 512`).
  4. GIF animado y `PGM_PLAY` (`0x36`).
  5. Dibujo en tiempo real, texto, reloj y marcador.
- Comprobar si `PWD` (`0x37`) o `HS:2` requieren algún paso adicional en `SET` o si `chunkSize = 960` / retardo `6 ms` es estable.

### Fase 3 — Ajustes de UI y funcionalidades en Orfanik
- Confirmar la experiencia `64×64` compartida con RHXPlus:
  - `PhotoCropDialog` (recorte/rotación previa a pixelar).
  - Reproducción de `Secuencia` / slots (`PGM_PLAY`) sin reenvíos continuos.
  - Control de velocidad en galería.
  - Ocultar `supportsHardwareGames` únicamente si las pruebas confirman que `YS526*` no soporta `0x30`.

### Fase 4 — Extensiones opcionales (solo si se necesitan)
- Transporte alternativo por **Wi-Fi TCP** (puertos `9001` / `9090` anunciados en `0x01`) para cargas grandes o GIFs pesados.
- Soporte de contraseña (`0x37`) en caso de que el usuario active bloqueo en la app oficial.
