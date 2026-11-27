# Firmware SmartSense para Arduino UNO R4 WiFi

Firmware listo para el circuito real. Funciona **sin circuito** (sensores simulados) para probar
la conexión desde ya, y se adapta al circuito cambiando solo `config.h`.
La instalación paso a paso está en `docs/GUIA_INSTALACION.md`.

## 1. Configuración (`SmartSenseArduino/config.h`)

| Opción | Valor | Para qué sirve |
|---|---|---|
| `PAIRING_CODE` | Texto de 10–64 caracteres, con letras y números | "Código de la etiqueta". Debe ser idéntico al que se ingresa en la app. Sin él no se inicia el Bluetooth |
| `SENSOR_MODE` | `0` simulado · `1` DHT22 + LDR · `2` TMP36/LM35 + LDR | Origen de las mediciones |
| `PIN_*` | Pines | Ver tabla de conexiones |
| `LDR_INVERTED` | `0` / `1` | Úsalo si más luz da un % menor |
| `SENSOR_READ_INTERVAL_MS` | 2000 | Cada cuánto se leen los sensores |
| `HEARTBEAT_INTERVAL_MS` | 10000 | Envío periódico aunque los valores no cambien |
| `AUTH_TIMEOUT_MS` | 10000 | Desconecta a quien no se autentica a tiempo |
| `DEBUG_SERIAL` | `1` / `0` | Mensajes en el Monitor Serie (nunca muestra claves) |

No publiques `config.h` con un código real en un repositorio público.

## 2. Conexiones del circuito

| Componente | Pin UNO R4 | Conexión |
|---|---|---|
| LDR | A0 | 5V → LDR → **A0** → resistencia 10 kΩ → GND |
| DHT22 (modo 1) | D2 | VCC 5V, GND, datos a **D2** con pull-up de 10 kΩ |
| TMP36 (modo 2) | A1 | VCC 5V, GND, salida a **A1** (para LM35 cambia la fórmula en `readSensors()`) |
| LED verde | D5 | **D5** → resistencia 220 Ω → ánodo LED; cátodo a GND |
| LED rojo | D6 | **D6** → resistencia 220 Ω → ánodo LED; cátodo a GND |
| Buzzer activo | D7 | **D7** → (+) buzzer; (−) a GND |

Para el modo 1 instala también la biblioteca **DHT sensor library** (Adafruit).

## 3. Reglas de funcionamiento

### Modos

| Modo | Quién decide los actuadores | Notas |
|---|---|---|
| **AUTO** (por defecto) | El Arduino, con las reglas de abajo | Funciona aunque la app esté cerrada |
| **MANUAL** | La app, actuador por actuador | Los sensores no cambian los actuadores |
| **PRUEBA** | La app enciende un actuador 1–10 s | El Arduino lo apaga solo al terminar |

### Reglas del modo AUTO

Valores por defecto (se cambian en la app, *Configuración*, y se guardan en la EEPROM del Arduino):

| Condición | Resultado |
|---|---|
| Todo normal | LED **verde** encendido |
| Temperatura ≥ 30 °C **o** humedad ≥ 70 % **o** luminosidad ≤ 20 % (advertencia) | LED **rojo** encendido, verde apagado |
| Temperatura ≥ 35 °C (crítico) | LED **rojo** + **buzzer** |
| Actuador deshabilitado en la configuración | Nunca se enciende en AUTO |
| Sin ninguna medición válida | Se mantiene el estado anterior |

### Seguridad y continuidad

| Situación | Comportamiento |
|---|---|
| Alguien se conecta sin el código correcto | Se rechaza; tras 5 intentos fallidos se bloquea 30 s |
| Se conecta pero no se autentica en 10 s | Se desconecta |
| Se pierde la app estando en MANUAL o PRUEBA | A los 10 s vuelve a AUTO (contingencia) y lo informa al reconectar |
| Sin app conectada | Guarda 1 medición por minuto (hasta 120 = 2 horas) y las entrega al reconectar |
| La app pide **Identificar** | Pitido corto y parpadeo verde/rojo durante 5 s; luego vuelve a su estado |
| Reinicio del Arduino | Recupera los umbrales desde la EEPROM y arranca en AUTO |

## 4. Identidad del dispositivo (lógica de producto)

Cada dispositivo se reconoce sin depender de algo que se pueda falsificar:

1. **Etiqueta**: el código de emparejamiento es lo que en un producto real vendría impreso en
   una etiqueta o código QR del equipo (como la clave de un router).
2. **Nombre Bluetooth**: `SmartSense-XXXX` se calcula a partir de ese código. La app hace el mismo
   cálculo y marca ese equipo como *"Tu dispositivo"* en la búsqueda. El nombre se muestra en el
   Monitor Serie al encender: anótalo en la etiqueta.
3. **Autenticación mutua**: aunque otro equipo copie el nombre, no puede completar la autenticación
   sin el código. El nombre solo ayuda a encontrarlo; la prueba real es criptográfica.
4. **Identificar**: botón de la app que hace parpadear y sonar el equipo (igual que una impresora
   que imprime una página de prueba).
5. **Propiedad**: al conectarse por primera vez, el dispositivo queda vinculado a la cuenta del usuario
   en Firebase; otra cuenta no puede usarlo hasta que el dueño lo desvincule.

## 5. Mensajes del Monitor Serie (115200 baudios)

| Mensaje | Significado |
|---|---|
| `ERROR: define PAIRING_CODE...` | Falta el código o es débil (el LED integrado parpadea rápido) |
| `Nombre BLE (etiqueta del producto): SmartSense-XXXX` | Nombre que debe coincidir con el de la app |
| `SmartSense listo: anunciando servicio BLE` | Esperando conexión |
| `Central conectado; esperando autenticacion` | La app se conectó |
| `Autenticacion no completada a tiempo` | Se desconectó a un central sin el código |
| `Configuracion guardada en EEPROM` | La app envió nuevos umbrales |
| `ERROR: no se pudo iniciar BLE` | Actualizar el firmware del módulo (*Firmware Updater*) |

LED integrado: **encendido** = enlace autenticado · **apagado** = sin conexión · **parpadeo rápido** = falta el código.

## 6. Archivos

| Archivo | Contenido |
|---|---|
| `SmartSenseArduino.ino` | BLE, pines, sensores, EEPROM, identidad y ciclo principal |
| `config.h` | Lo único que debes editar |
| `ss_device.*` | Modos, reglas AUTO, contingencia, búfer offline e identificación |
| `ss_protocol.*` | Autenticación y cifrado (idéntico a la app) |
| `ss_crypto.*` | AES-128, SHA-256, HMAC y PBKDF2 sin bibliotecas externas |
| `../test/host_emulator.cpp` | Pruebas del núcleo en el PC (vectores oficiales y emulador) |
