# Cumplimiento de la guía TI3042 (Unidad 3) y de la escala de apreciación

Cada criterio indica dónde está implementado y cómo demostrarlo en la presentación con el
Arduino UNO R4 WiFi (`arduino/SmartSenseArduino`). Antes de tener el circuito, `SENSOR_MODE 0`
genera mediciones simuladas en el propio Arduino para demostrar la comunicación.

## Escala de apreciación

| Criterio | Pts | Implementación | Cómo demostrarlo |
|---|---|---|---|
| **3.1.1.1** Instrucciones cumplen estándares de envío seguro | 10 | Protocolo SSP: autenticación mutua, AES-128-CTR, HMAC-SHA256, anti-repetición (`data/bluetooth/protocol`, `ss_protocol.cpp`) | Mostrar `docs/PROTOCOLO_BLE.md` y la tarjeta "Enlace autenticado · AES-128 + HMAC-SHA256" del panel |
| **3.1.1.2** Integridad de datos durante la codificación | 10 | MAC por trama verificado antes de descifrar; validación de largo y rangos; pruebas que alteran cada byte (`SecureProtocolTest.tamperedFrame_isRejected`) | Ejecutar las pruebas unitarias; contador "Tramas rechazadas (integridad)" en Conexiones |
| **3.1.1.3** Comunicación serial con cifrado | 5 | Contenido cifrado en cada trama (`payload_isNotSentInClear`) | Con nRF Connect se ve que los valores no viajan en claro |
| **3.1.2.4** Envía instrucciones app → microcontrolador | 10 | Comandos SET_MODE, SET_ACTUATORS, SET_CONFIG, TEST_ACTUATOR, SYNC, PING por la característica RX | Cambiar el modo o un actuador desde la app |
| **3.1.2.5** Recibe en la app desde el microcontrolador | 10 | Notificaciones TX: SENSOR, STATE, ACK, LOG, PONG | Ver sensores y estado de actuadores en el panel |
| **3.1.2.6** Sensores y actuadores responden a la app | 10 | El dispositivo aplica el comando y responde ACK + STATE; la UI muestra el estado confirmado | Encender un LED en MANUAL; probar el buzzer en PRUEBA; cambiar umbrales y ver la reacción en AUTO |
| **3.1.3.7** Envía desde el microcontrolador a la app | 10 | `Device::sendSensor/sendState` (`ss_device.cpp`) | Tapar el LDR o calentar el sensor y ver el cambio en la app |
| **3.1.3.8** Recibe en el microcontrolador desde la app | 10 | `onRxWritten` → `Device::onFrame` → `handleCommand` | Monitor Serie del Arduino y respuesta de los LED/buzzer |
| **3.1.3.9** Estabilidad de la comunicación bidireccional | 5 | RTT por PING/ACK, tramas enviadas/recibidas/rechazadas, % de comandos confirmados, reconexiones | Tarjeta "Estabilidad del enlace" en Conexiones |
| **3.1.4.10** Conexión cumple estándares ISO de seguridad | 10 | Controles del Anexo A de ISO/IEC 27001:2022 e ISO/IEC 27400/27402; identidad del dispositivo y propiedad única por cuenta | `docs/SEGURIDAD_ISO27001.md`; mostrar "Tu dispositivo" e **Identificar** |
| **3.1.4.11** Protección de datos personales durante la conexión | 5 | Datos por usuario + reglas Firestore; ID seudónimo; TLS; BLE cifrado; almacenamiento local cifrado; sin respaldos | Mostrar `firestore.rules` y la sección 4 de SEGURIDAD |
| **3.1.4.12** Gestión segura de credenciales y datos sensibles | 5 | Verificación de correo obligatoria, recuperación de contraseña sin revelar cuentas, política de contraseñas, límite de intentos, PSK con PBKDF2 en Keystore, borrado de claves, sin modo invitado | Registrar una cuenta (no entra sin verificar); 5 logins fallidos; Configuración > Seguridad del enlace |

## Pasos de la guía

### Paso 3: Comunicación app ↔ sensores

- **Codificación**: `DeviceLinkController.send` / `SspCodec`; el dispositivo notifica sensores.
- **Verificación**: la app solo muestra datos de tramas autenticadas; cada comando recibe ACK.
- **Reconexión automática**: espera exponencial, búsqueda de nuevo si cambia la dirección, watchdog con PING.
- **Consumo de energía**:
  - Búsqueda BLE en modo `BALANCED` y detenida automáticamente a los 12 s (antes no se detenía).
  - Prioridad de conexión `BALANCED`, no `HIGH`.
  - El Arduino notifica solo si cambian los valores o cada 10 s (latido), anuncia cada 200 ms
    y usa un intervalo de conexión de 30–100 ms.
  - Firebase: valor actual cada 30 s y 1 muestra de historial cada 5 min en lotes, en vez de 2 escrituras cada 3 s (≈ 94 % menos escrituras).
  - El modo AUTO se calcula en el dispositivo: se eliminó el ciclo de 1 s que corría en la app.
  - Las pantallas usan `collectAsStateWithLifecycle`: no se procesan actualizaciones en segundo plano.

### Paso 4: Comunicación app ↔ actuadores

- **Codificación**: SET_ACTUATORS (MANUAL), TEST_ACTUATOR (PRUEBA), SET_MODE, SET_CONFIG (AUTO).
- **Compatibilidad**: `minSdk 24` (Android 7.0) a `targetSdk 37`. Ramas específicas para las API de
  Bluetooth de Android 13+ y anteriores, permisos según versión (12+ sin ubicación) y diseño
  *edge-to-edge*. Kotlin/Java puro, sin código nativo: funciona en ARM, ARM64 y x86.
- **Plan de contingencia y continuidad operativa** (ver tabla en `PROTOCOLO_BLE.md` §6):
  1. El dispositivo es autónomo en AUTO y guarda la configuración en EEPROM.
  2. Si se pierde el enlace en MANUAL/PRUEBA, vuelve a AUTO a los 10 s.
  3. Las pruebas de actuadores se apagan solas en el dispositivo.
  4. La app reconecta sola y vuelve a enviar los umbrales al reconectar.
  5. Comandos no confirmados se informan al usuario.
- **Desempeño bajo distintas condiciones**: la tarjeta de estabilidad permite comparar RTT y comandos
  fallidos a distintas distancias u obstáculos (registrar los valores en el informe).

### Paso 5: Funcionalidades restantes

- **Almacenamiento temporal en la app**: `EncryptedMeasurementStore` (cifrado, máx. 5 000 mediciones)
  + `MeasurementSyncManager` (sube al volver la red, reintentos crecientes, sin duplicados).
- **Almacenamiento temporal en el microcontrolador**: búfer circular de 120 mediciones (1 por minuto,
  2 horas) entregado con SYNC_REQUEST al reconectar. La app sube esas mediciones a Firebase con su
  hora real (marcadas `fromDeviceBuffer`).
- **Capacidad del UNO R4**: 32 KB de RAM; el búfer usa ≈ 1 KB. Ampliable o persistible en EEPROM
  (8 KB emulados) si se necesita más.

### Paso 6: Verificación de la escala

- Seguridad ISO 27000: `docs/SEGURIDAD_ISO27001.md`.
- Integridad: pruebas automáticas (`app/src/test`) y autotest del firmware (`arduino/test`).
- Encriptación: AES-128-CTR (BLE) y AES-256-GCM (almacenamiento local).

## Guion sugerido de demostración

1. Registrar una cuenta: la app exige verificar el correo antes de entrar.
2. Configuración → Seguridad del enlace → el código de `PAIRING_CODE`.
3. Conexiones → aparece *"Tu dispositivo: SmartSense-XXXX"* (igual al Monitor Serie) → Conectar.
4. **Identificar**: el Arduino parpadea y suena → es el dispositivo correcto.
5. Tapar el LDR / calentar el sensor → cambian los valores y, en AUTO, los LED.
6. MANUAL → encender el LED rojo; PRUEBA → probar el buzzer (se apaga solo a los 3 s).
7. Apagar el Bluetooth del teléfono en MANUAL → el Arduino vuelve a AUTO a los 10 s; al reactivarlo, la app reconecta y avisa.
8. Cambiar `PAIRING_CODE` (o usar otra cuenta) → la app rechaza el dispositivo.
9. Firebase → `usuarios/{uid}/dispositivos/{id}/mediciones/actual` se actualiza cada 30 s.
10. Modo avión con el enlace activo → "Sin internet"; al volver la red se suben las mediciones pendientes.
