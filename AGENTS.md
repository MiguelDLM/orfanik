# Orfanik — Reglas para agentes (`AGENTS.md`)

1. **Compatibilidad entre dispositivos (regla estricta):**
   - Ningún cambio para un dispositivo o protocolo nuevo (`LOY`, `RHXPlus`, `iPixel` u otros futuros) puede romper la compatibilidad con dispositivos ya soportados.
   - Mantener los cambios específicos acotados mediante `LedProtocolKind`, `DeviceCapabilities` y/o parámetros opcionales con valor por defecto seguro (por ejemplo, `flipY = false` en `YstpEncoder.encodeRgbFrame`, `timeSync = 3` en `LoyProgramBuilder.buildImageProgram`).
   - En `UI`, mostrar solo las opciones que el firmware activo (stock o modificado) realmente soporta. Si una función avanzada requiere firmware modificado o renderizado por app, no mostrar controles falsos o rotos para firmware stock.
   - Antes de dar por terminado un cambio de protocolo, verificar que la app compile (`./gradlew assembleDebug --offline`) y documentar el comportamiento probado en hardware real dentro de `docs/`.

2. **Privacidad y seguridad en el repositorio:**
   - **Nunca** incluir direcciones MAC, números de serie completos, IPs locales/VPN/cloud, contraseñas, claves de firma ni rutas absolutas personales en código, documentación ni mensajes de commit.
   - Usar prefijos genéricos (p. ej. `YS526*`, `RHX8-Q1C`) y placeholders (`<mac>`, `<cloud_ip>`).

3. **Build y verificación:**
   - Para releases offline usar `-x lintVitalRelease -x lintVitalAnalyzeRelease` si Gradle no tiene en caché los artefactos de lint.
   - No hacer `git push` sin confirmación explícita del usuario.
