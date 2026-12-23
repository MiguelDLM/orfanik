# iPixel Color (`com.wifiled.ipixels` v3.8.1) — protocolo nativo

Análisis de interoperabilidad a partir del APK instalado (artefactos en `~/loy_analysis/`, NO incluidos en el repo).
Servicio GATT `000000FA`: escritura `FA02`, notificaciones `FA03`.

Leyenda: ✅ verificado en el bytecode · ⚠️ inferido / pendiente de probar en la gorra.

## Comandos cortos (`[len, 0, cmd, sub, args…]`) ✅

| Función | Bytes |
|---|---|
| Borrar todo | `04 00 03 80` |
| Salir de modo | `04 00 04 01`... (`sendExitCmd` = `04 00 01 01`) |
| Encender/apagar | `05 00 07 01 v` |
| Modo DIY | `05 00 04 01 v` |
| Velocidad texto | `05 00 03 01 v` |
| Ritmo (modo/estilo) | `06 00 00 01 00 00` con `[4]=modo`, `[5]=estilo` |
| Gráfica ritmo | `05 00 01 02 n` + 11 bytes (nivel 0‥15 por banda) |
| Reloj | 11 bytes: `0B 00 06 01 estilo 24h? fecha? año mes día díaSemana` (año = y-2000) |
| Cuenta atrás | `07 00 0D 80 modo min seg` |
| Cronómetro | `05 00 09 80 v` |
| Marcador | `08 00 0A 80 aLo aHi bLo bHi` |
| Deporte | `07 00 06 00 a b c` |
| Borrar slot de canal | `[len16][02 01?]` + lista de índices (`sendChannelDelIndex`) |

## Tipo de dato (`getDataType`) ✅
`TEXT=[0,1]`, `GIF=[3,0]`, `IMAGE=[2,0]`, `CAMERA=[0,0]`, más tipos 4/5 (plantillas/DIY).

## Cabecera de subida (`payload`) ✅
- Cabecera de 9 bytes (10 para tipo 4, 5 para tipo 5):
  `[lenLo, lenHi, tipo0, tipo1, opción, int32 LE de tamaño(4)]`
  - `len` = datos + cabecera (+5 si lleva CRC).
- Tipos con CRC (1,2,3,4,7): tras la cabecera van 4 bytes **CRC32 (java.util.zip) LE** de los datos + 1 byte (`2` si tipo 3).
- Luego los datos. Subida en bloques; la MCU responde por `FA03` con 5 bytes, `[4]`: `0` comando inválido, `2` sin espacio, `1/3` ok/terminado.
- Envío en bloques de `ledFrameSize` (4096 por defecto; 12288 para cámara) esperando ACK; timeout 3 s.

## Texto nativo (`getTextHead` + glifos) ✅
Cabecera de 14 bytes:
`[nCharsLo, nCharsHi, alineH, alineV, efecto, velocidad, modoColor, R, G, B, bgActivo, bgR, bgG, bgB]`
- `efecto` += 128 si dirección invertida (`textdirction==1`).
- Para modelos con bordes: +3 bytes `[tipoBorde, velBorde, efectoBorde]`.
- Cada carácter: `[0x80, R, G, B, ancho, alto]` + mapa de bits 1bpp, filas rellenadas a múltiplo de 8, **LSB = primer píxel**.
- Emoji en texto: marca `[tipoTam, R,G,B]` + imagen JPG de assets (`emoji/text_emoji_<alto>_<n>.jpg`) precedida de longitud de 3 bytes LE.
- Límite ~`0x19000` bytes por texto.
- Alturas de fuente soportadas: 8, 10, 12, 16, 20, 24, 32, 64.

## Imagen/GIF nativos ⚠️
`sendChannelImageData/GifData` usan `payloadChannel` (cabecera de 9 bytes + CRC de 4 + 2 bytes de canal/índice).
Los GIF se codifican en la app con un `GifEncoder` propio (NeuQuant + LZW) y se suben como GIF89a. Los slots de canal se numeran 1…N (`ChannelIndex`, hasta 100).

## Tamaño de pantalla (`ChooseActivity.setLedType`) ✅
Byte de respuesta de `setTime` `[4]` (signed): `0x81…0xA0` → tipos 1…35 (p.ej. `0x82`=32×16 → tipo 4). `ledFrameSize` por defecto 4096.

## Assets útiles (para recrear, no copiar)
- `border/ani_border_<w>_<h>_<n>.png`: 24 bordes animados por tamaño.
- `emoji/text_emoji_{16,24,32,64}_<n>.jpg`: 525 emojis.
- `gif/text_ani_bg_<h>_<w>_<n>.gif`: 10 fondos animados de texto.
- `remote/…eye_anim…`: ojos animados por tamaño.
- Animaciones de texto creativo (`AnimationType`): NEON, PRINTER, THREE_D_ROTATE, WAVE_IN, ROTATE_ENTER, ROTATE_SCALE, CLOCK, PARTICLE, MIDDLE_SPLIT, EXPAND_SHRINK, BOUNCE, THREE_D_Y_ROTATE, ROTATE_ENTER_LEFT (se renderizan como GIF en el móvil).
- Módulos: Texto, Galería, Canales (slots), Control remoto/ojos, Ritmo (micro/música), Reloj, Cuenta atrás, Cronómetro, Marcador, Alarma, Temporizador, Juegos (Tetris, Snake, Pong), Modo ciclista, Cámara/vídeo→GIF, Plantillas por zonas.

## Pendiente de verificar en hardware
1. Orden exacto de bytes del tipo GIF/imagen y del ACK por bloque.
2. Mapa de modos de `efecto` de texto (0‥N).
3. Que `FA03` confirme cada bloque en la gorra 32×16.
