# Firmware SmartSense 3.0 para Arduino UNO R4 WiFi

Firmware de producto: lee el **DHT11** y la **LDR**, aplica las reglas automáticas, se comunica con la
app por **Bluetooth cifrado** y, cuando nadie está conectado, sube sus mediciones a **Firebase por WiFi**.

## 1. Bibliotecas (Arduino IDE → Gestor de bibliotecas)

| Biblioteca | Para qué |
|---|---|
| **ArduinoBLE** | Bluetooth Low Energy |
| **DHT sensor library** (Adafruit) + **Adafruit Unified Sensor** | Sensor DHT11 |
| WiFiS3, EEPROM | Vienen con el paquete *Arduino UNO R4 Boards* |

Placa: *Arduino UNO R4 WiFi*. Si el Bluetooth no inicia, actualizar el módulo con
*Herramientas → Firmware Updater*.

## 2. Configuración (`SmartSenseArduino/config.h`)

| Opción | Valor | Para qué sirve |
|---|---|---|
| `PAIRING_CODE` | 10–64 caracteres con letras y números, **distinto en cada unidad** | Código impreso en la caja. Se escribe igual en la app (mayúsculas incluidas). De él salen la clave Bluetooth, el nombre `SmartSense-XXXX`, el ID y la cuenta de nube |
| `SENSOR_MODE` | `1` DHT11 + LDR (producto) · `2` TMP36/LM35 + LDR · `0` simulado (solo laboratorio) | Origen de las mediciones |
| `PIN_*` | Ver tabla de conexiones | |
| `LDR_INVERTED` | `0` / `1` | Si más luz da un % menor |
| `BUZZER_FREQUENCY_HZ` | 2000 | Tono del buzzer pasivo |
| `BLE_IDLE_BEFORE_WIFI_MS` | 15000 | Tiempo sin app antes de permitir la subida por WiFi |
| `ENABLE_WIFI_CLOUD` | `1` / `0` | Envío directo a Firebase |
| `FIREBASE_API_KEY`, `FIREBASE_PROJECT_ID` | Los de `google-services.json` | Identificadores públicos del proyecto |
| `DEBUG_SERIAL` | `1` / `0` | Mensajes en el Monitor Serie (nunca muestra claves) |

**La red WiFi no se escribe aquí**: el usuario la entrega desde la app (*Mi dispositivo → WiFi del
dispositivo*) y queda cifrada en la EEPROM. No publiques `config.h` con un código real.

## 3. Conexiones

| Componente | Pin | Conexión |
|---|---|---|
| DHT11 | D2 | VCC → 5V · GND → GND · DATA → **D2** · **10 kΩ entre D2 y 5V** (los módulos de 3 pines ya la traen) |
| LDR | A0 | 5V → LDR → **A0** → 10 kΩ → GND |
| LED verde | D8 | **D8** → **1 kΩ** → ánodo; cátodo → GND |
| LED rojo | D9 | **D9** → **1 kΩ** → ánodo; cátodo → GND |
| Buzzer pasivo | D3 | **D3** → (+); (−) → GND |

> **Corrección de hardware:** el UNO R4 entrega como máximo **8 mA por pin**. Con 220 Ω un LED consume
> ~12 mA: usa 1 kΩ (o 470 Ω como mínimo). Si tu buzzer es magnético, conéctalo con un transistor
> NPN (2N2222/BC547, base con 1 kΩ) y un diodo 1N4148 en paralelo.

## 4. Reglas de funcionamiento

### Modos

| Modo | Quién decide | Notas |
|---|---|---|
| **AUTO** (por defecto) | El Arduino, con las reglas | Funciona aunque no haya teléfono ni internet |
| **MANUAL** | La app | Si se pierde la app 10 s, vuelve a AUTO |
| **PRUEBA** | La app: actuador 1–10 s o **temperatura simulada 1–30 s** | Lo simulado no se guarda ni se sube |

### Reglas del modo AUTO

| Condición | Resultado |
|---|---|
| Todo normal | LED **verde** |
| Temp. ≥ 30 °C **o** humedad ≥ 70 % **o** luz ≤ 20 % | LED **rojo** |
| Temp. ≥ 35 °C | LED **rojo** + **buzzer** en pulsos |

Los límites se cambian en la app y se guardan en la EEPROM.

### Bluetooth y WiFi por turnos

El UNO R4 WiFi tiene **una sola radio** (ESP32-S3) y no puede usar Bluetooth y WiFi a la vez:

1. Con la app conectada: solo Bluetooth (lectura en vivo). La app sube los datos a la nube.
2. Sin app durante 15 s: cada 5 minutos el Bluetooth se pausa unos segundos, el dispositivo se
   conecta a la red, sube sus mediciones por HTTPS y vuelve a anunciarse por Bluetooth.
3. Si algo falla, reintenta **siempre**: WiFi cada 30 s, 1, 2, 4, 8 y luego 10 min; Bluetooth cada 30 s.
4. Sin internet guarda hasta 48 mediciones (4 horas) y las sube al volver.

## 5. Monitor Serie (115200 baudios)

| Mensaje | Significado |
|---|---|
| `Nombre BLE (etiqueta del producto): SmartSense-XXXX` | Debe coincidir con el que muestra la app |
| `ID del dispositivo: ...` | ID de 12 caracteres usado en la nube |
| `DHT11: 23.0 C, 51 % | Luz: 40 %` | Mediciones (cada 10 s) |
| `ERROR: el DHT11 no entrega una lectura completa` | Revisa cableado y pull-up |
| `Ventana WiFi terminada: OK` | Datos subidos a Firebase |
| `Ventana WiFi terminada: sin conexion WiFi` | Red apagada, lejos o contraseña incorrecta |
| `... sin hora de internet` | La red no tiene salida a internet |
| `... cuenta del dispositivo rechazada (vinculalo desde la app)` | Aún no se vincula desde la app con internet |
| `... error al subir` | Firestore rechazó los datos (revisa que las reglas estén publicadas) |

LED integrado: encendido = enlace autenticado · apagado = sin conexión · parpadeo rápido = falta el código.

## 6. Archivos

| Archivo | Contenido |
|---|---|
| `SmartSenseArduino.ino` | Pines, sensores, BLE, EEPROM, WiFi cifrado, turnos y ciclo principal |
| `config.h` | Lo único que se edita por unidad |
| `ss_device.*` | Modos, reglas, contingencia, búfer, identificar, WiFi y diagnóstico |
| `ss_protocol.*` | Protocolo seguro SSP v1 (idéntico a la app) |
| `ss_crypto.*` | AES-128, SHA-256, HMAC, PBKDF2 |
| `ss_cloud_core.*` | Cola, hora, reintentos y JSON de Firestore |
| `ss_cloud.*` | Ventana WiFi y HTTPS |
| `../test/host_emulator.cpp` | Autoprueba y emulador en PC |

### Probar el núcleo en el PC

```bash
g++ -std=c++17 -I SmartSenseArduino SmartSenseArduino/ss_crypto.cpp SmartSenseArduino/ss_protocol.cpp \
    SmartSenseArduino/ss_device.cpp SmartSenseArduino/ss_cloud_core.cpp test/host_emulator.cpp -o test/host_emulator
./test/host_emulator selftest
```
