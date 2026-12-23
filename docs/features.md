# Catálogo completo de funciones — App LOY (`open-loy-led`)

Inventario completo de todos los modos y funciones de `com.yskj.loypro` (`v2.1.29`) mapeados a sus comandos BLE/TLV reales, para que sirva como lista de requisitos y hoja de ruta de nuestra propia app.

---

## 1. Gestión de dispositivos y conexión

| Función | Página original | Comando BLE / TLV | Notas |
|---|---|---|---|
| Escaneo y lista de pantallas | `LOYPLAY/device/blelist` | BLE scan (`FFF0` / nombres `LOY-*`) | Conexión simultánea a múltiples pantallas |
| Información del dispositivo | `LOYPLAY/subpage/details` | `GET` `dev_info` (`Tag 10`) + `param_dev` (`Tag 27`) | Modelo, firmware, resolución `W×H`, color, gamma |
| Encendido / apagado | `COMMON/ledSetting` | `SET` `power` (`Tag 4`) | Directo, por horario semanal o ahorro (`type=129`) |
| Brillo | `COMMON/ledSetting` | `SET` `light` (`Tag 6`) | Fijo (`type=0`) o por franjas horarias (`type=1`) |
| Rotación | `COMMON/ledSetting` | `SET` `rotate` (`Tag 47`) | `0° / 90° / 180° / 270°` (`ángulo / 90`) |
| Modo espejo | `COMMON/ledSetting` | `SET` `mirror` (`Tag 58`) | Volteo horizontal |
| Sincronización de hora | `COMMON/setting` | `SET` `sync` (`Tag 37`) | Sincroniza reloj interno del panel |
| Contraseña del panel | `LOYPLAY/device/password` | `GET`/`SET` `pwd` (`Tag 55`) | Errores `13` / `14` si requiere auth |
| Enlace / agrupación (`linkage`) | `LOYPLAY/navigation/linkage`, `subpage/linkset` | Multi-BLE + `dispatch` | Sincronizar o controlar varias pantallas juntas |
| Restaurar ajustes de fábrica | `COMMON/restore` | `SET` `delete` / parámetros por defecto | Reinicia configuración o programas |
| Control remoto / teclas | `LOYPLAY/subpage/keys`, `navigation/control` | `GET`/`SET` `telecontrol` (`Tag 52`), `param_io` (`Tag 23`) | Vinculación MAC de mando físico y acciones de botón |
| Sensor | `COMMON/ledSetting` | `GET`/`SET` `sensor` (`Tag 62`) | Configuración de sensor integrado |
| Actualización OTA de firmware | `LOYPLAY/subpage/firmware` | `opcode=7` + `Tag 18`/`19` | **Opcional** (en la app original baja el `.bin` de `store-cdn.popled.cn`) |

---

## 2. Contenido visual (programas y multimedia)

| Función | Página original | Mecanismo BLE / Encoding | Local / Nube |
|---|---|---|---|
| **Imagen estática** (JPG/PNG → BMP 24-bit) | `LOYPLAY/navigation/imagegif`, `custom`, `upload` | `pkts_program` → **`YSTP01`** (`1/2/4/8/24 bpp` + gamma) | Local |
| **GIF animado** | `LOYPLAY/navigation/imagegif`, `material` | `pkts_program` → **paso directo GIF** por chunks (`Tag 18`/`19`) | Local (galería cloud opcional) |
| **Creador de GIF** | `LOYPLAY/navigation/creategif` | Compone frames/video → GIF → `pkts_program` | Local |
| **Texto con animación** | `LOYPLAY/navigation/textpic` | `pkts_program` → **GB2312** + estilos inline (`0x00..0x04`) + `Tag 20` | Local |
| **Texto + imagen combinados** | `LOYPLAY/navigation/textpic` | `pkts_program` con múltiples regiones (`Tag 13`/`29`) | Local |
| **Texto árabe / RTL** | `LOYPLAY/navigation/arabtextpic` | Renderizado a imagen/bitmap antes de enviar | Local |
| **Código QR** | `LOYPLAY/navigation/qrcode` | Genera QR como imagen → `pkts_program` (`YSTP01`) | Local |
| **Dibujo / Graffiti en tiempo real** | `LOYPLAY/navigation/graffiti` | `set_game {id: 16}` + **`rt_draw` (`Tag 50`)** (`type=0/1/16`) | Local |
| **Borradores locales** | `LOYPLAY/navigation/drafts` | Almacenamiento local de programas/diseños | Local |
| **Playlist / carrusel** | `LOYPLAY/index/playlist`, `COMMON/playSetting` | `GET`/`SET` `pgm_play` (`Tag 54`) + `pgm_key` (`Tag 53`) | Local |
| **Eliminar programas** | `LOYPLAY/index/playlist` | `SET` `delete` | Local |

---

## 3. Utilidades interactivas y tiempo

Todas se activan sobre la marcha con **`set_ani_num` (`Tag 51` / `0x33`)** y se controlan (iniciar, pausar, reiniciar, salir) con **`set_game` (`Tag 48` / `0x30`)**:

| Función | Página original | Comando exacto | Parámetros principales |
|---|---|---|---|
| **Reloj** | `LOYPLAY/navigation/clock`, `time` | `set_ani_num` `type=0` | `fmt`, `fmt_data` (`clock`, `date`, `color`) |
| **Cuenta atrás / Timer** | `LOYPLAY/navigation/time` | `set_ani_num` `type=1` + `set_game` | `fmt`, `h`, `m`, `s` + `start`/`pause`/`done`/`exit` |
| **Cronómetro** | `LOYPLAY/navigation/time` | `set_ani_num` `type=2` + `set_game` | `fmt` + `start`/`pause`/`done`/`exit` |
| **Marcador deportivo (`Scoring`)** | `LOYPLAY/navigation/scoring` | `set_ani_num` `type=3` | `fmt`, `score_r`, `score_b` |
| **Modo rítmico / voz (micrófono)** | `LOYPLAY/navigation/voice`, `voiceText` | `text_audio` (`Tag 17` tipo `9`) / voz a texto | Analiza audio local y envía visualizador/texto |
| **Voz con IA (`aivoice`)** | `LOYPLAY/navigation/aivoice` | Speech-to-text → `textpic` | En nuestra app se puede usar motor local/propio opcional |

---

## 4. Minijuegos integrados

Se lanzan y controlan con **`set_game` (`Tag 48` / `0x30`)**:

| Minijuego | ID | Cómo se activa | Controles soportados (`Wn`) |
|---|---|---|---|
| **Tetris** | `0` | `[0x30, 0x01, 0x80]` (`id + 128`) | `left=37`, `up=38`, `right=39`, `down=40`, `start=115`, `pause=112`, `done=100`, `exit=101` |
| **Snake** | `1` | `[0x30, 0x01, 0x81]` (`id + 128`) | Mismos códigos que Tetris (`left/up/right/down/start/pause/done/exit`) |
| *(Slot vacío en app original)* | — | `"nav.development"` (no implementado) | — |

- La pantalla envía actualizaciones de **puntuación en vivo** por notificaciones `FFF1` (`opcode=6`, `Tag 10`, `len=5`): `{ id: byte[12] - 128, score: u32 LE byte[13..16] }`.
- La app original repite el comando de dirección cada `50 ms` tras un retardo inicial de `160 ms` mientras se mantiene pulsada la tecla (`gamehandle.vue`).

---

## 5. Modo `LOYEYES` (pantallas tipo "ojos LED" / luz ambiental)

Misma base BLE/TLV, orientada a efectos de ojos y tiras/paneles de color:

| Función | Página original | Comando BLE / TLV |
|---|---|---|
| Galería de ojos / animaciones | `LOYEYES/nav/material`, `subpage/images` | `pkts_program` (GIF/`YSTP01`) |
| DIY / personalización | `LOYPLAY/navigation/custom`, `LOYEYES/subpage/diy`, `diy_alb` | `pkts_program` |
| Efectos dinámicos de luz | `LOYEYES/playGroup`, `LOYEYES/zgz/material` | `set_ani_num` `type=5`, `style_light=0` (`style_val`, `speed`, `arr_color[]`) |
| Color sólido ambiental | `LOYEYES/zgz/color` | `set_ani_num` `type=5`, `style_light=1` (`color` RGB 24-bit) |

---

## 6. Roadmap sugerido para nuestra app

1. **Fase 1 — Core BLE + controles básicos**: escaneo/conexión, `dev_info` + `param_dev`, encendido, brillo, rotación, espejo, sincronización de hora y contraseña.
2. **Fase 2 — Tiempo real y modos firmware**: `rt_draw` (graffiti), **Tetris**, **Snake** (con puntuación en vivo), **Reloj**, **Timer**, **Cronómetro** y **Marcador**.
3. **Fase 3 — Programas y multimedia**: imagen estática (`YSTP01`), GIF directo, texto animado (`GB2312` + RTL), QR, creador de GIF y gestión de playlist/borradores.
4. **Fase 4 — Avanzado / opcional**: modo rítmico por micrófono, multi-pantalla (`linkage`), control remoto/IO, modo `LOYEYES` y efectos de luz.
