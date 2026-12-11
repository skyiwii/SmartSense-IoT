# SmartSense IoT

Sistema de monitoreo y control inteligente de variables ambientales mediante dispositivos IoT. SmartSense IoT integra una aplicación Android con un dispositivo Arduino UNO R4 WiFi para supervisar sensores, controlar actuadores y gestionar distintos modos de funcionamiento mediante Bluetooth Low Energy (BLE).

## Descripción

SmartSense IoT busca facilitar el monitoreo de condiciones ambientales y la automatización de respuestas ante determinados valores de temperatura, humedad y luminosidad.

El proyecto contempla dos componentes principales:

- **Aplicación Android:** interfaz de usuario para visualizar mediciones, administrar dispositivos y enviar instrucciones de control.
- **Dispositivo IoT:** Arduino UNO R4 WiFi encargado de obtener las mediciones de los sensores, procesar reglas de funcionamiento y controlar los actuadores.

El dispositivo se comunica con la app por Bluetooth Low Energy (BLE) cifrado y, cuando tiene internet, envía sus mediciones directamente a Firebase por WiFi.

## Arquitectura (versión 3.0)

```text
┌───────────────────────────────┐        HTTPS         ┌──────────────────────────┐
│        App Android            │◄────────────────────►│ Firebase                 │
│  Kotlin + Jetpack Compose     │  usuario verificado  │  Authentication          │
│  Lectura en vivo y control    │                      │  Cloud Firestore         │
└──────────────┬────────────────┘                      └────────────▲─────────────┘
               │ Bluetooth LE cifrado (SSP v1)                      │ HTTPS (WiFi, cada 5 min,
┌──────────────▼────────────────┐                                   │ cuenta propia del dispositivo)
│ Arduino UNO R4 WiFi           │───────────────────────────────────┘
│ DHT21 + LDR · LED · buzzer    │  Bluetooth y WiFi por turnos (una sola radio)
└───────────────────────────────┘
```

* Cerca del dispositivo la app lee por Bluetooth y sube los datos a la nube.
* Lejos del dispositivo, el propio dispositivo sube sus datos por WiFi y la app muestra lo último en la nube.
* Si se corta cualquier conexión, ambos reintentan sin límite; las reglas siguen funcionando en el dispositivo.

Documentación: `CHANGELOG.md` (lista de cambios), `docs/DOCUMENTACION_TECNICA.md`,
`docs/INSTALACION.md` y `docs/MANUAL_DEL_USUARIO.md` (instrucciones para quien compra el dispositivo).

## Tecnologías utilizadas

### Aplicación Android
- Kotlin.
- Jetpack Compose.
- Android Studio.
- Bluetooth Low Energy (BLE).
- Firebase Authentication.
- Cloud Firestore.
- Navigation Compose.

### Firmware y hardware
- Arduino UNO R4 WiFi.
- C++ / Arduino.
- ArduinoBLE.
- EEPROM.
- DHT sensor library.
- Comunicación BLE mediante un protocolo propio de SmartSense.

## Hardware

El diseño contempla los siguientes componentes:

| Componente | Función |
|---|---|
| Arduino UNO R4 WiFi | Unidad de procesamiento y comunicación |
| DHT21 (AM2301) | Medición de temperatura y humedad |
| LDR | Medición de luminosidad |
| LED verde | Indicador de estado normal |
| LED rojo | Indicador de advertencia |
| Buzzer | Alarma sonora |

Conexiones y correcciones de hardware (límite de 8 mA por pin): ver `arduino/README.md`.

## Funcionalidades

### Monitoreo
- Lectura de temperatura.
- Lectura de humedad.
- Lectura de luminosidad.
- Transmisión de mediciones hacia la aplicación Android.

### Modos de funcionamiento
- **AUTO:** el Arduino procesa las mediciones y aplica reglas de control localmente.
- **MANUAL:** permite controlar los actuadores desde la aplicación.
- **PRUEBA:** permite comprobar individualmente el funcionamiento de los actuadores.

### Actuadores
- Control de LED verde.
- Control de LED rojo.
- Activación de buzzer.
- Alarma sonora intermitente ante condiciones críticas.

### Comunicación y seguridad
- Comunicación inalámbrica mediante BLE.
- Autenticación mediante código de emparejamiento.
- Derivación de claves mediante PBKDF2.
- Cifrado AES-128-CTR.
- Verificación de integridad mediante HMAC-SHA256.
- Protección contra repetición de mensajes.
- Desconexión ante autenticación incompleta.
- Retorno automático al modo AUTO ante pérdida de conexión en MANUAL o PRUEBA.

### Persistencia y contingencia
- Almacenamiento de configuración en EEPROM.
- Funcionamiento automático local sin depender de la aplicación.
- Búfer de mediciones durante períodos sin conexión.

## Estructura del repositorio

```text
SmartSense-IoT/
│
├── app/
│   └── Aplicación Android
│
├── arduino/
│   ├── SmartSenseArduino/
│   │   ├── SmartSenseArduino.ino
│   │   ├── config.h
│   │   └── Archivos del protocolo y seguridad
│   │
│   └── sketchs/
│       └── sketch_1_inicial/
│           └── sketch_1_inicial.ino
│
├── README.md
└── Otros archivos de configuración del proyecto
```

## Configuración del Arduino

1. Instalar Arduino IDE.
2. Instalar la biblioteca ArduinoBLE.
3. Instalar DHT sensor library de Adafruit si se utiliza el modo correspondiente.
4. Abrir `arduino/SmartSenseArduino/SmartSenseArduino.ino`.
5. Revisar los parámetros de `config.h`.
6. Configurar el código de emparejamiento.
7. Verificar los pines de sensores y actuadores.
8. Seleccionar Arduino UNO R4 WiFi y el puerto correspondiente.
9. Compilar y cargar el firmware.

El código de emparejamiento debe cumplir los requisitos de longitud y composición definidos por el firmware, y coincidir exactamente con el ingresado en la aplicación.

**Importante:** nunca publicar credenciales reales ni códigos de emparejamiento privados en un repositorio público.

## Configuración de la aplicación

1. Abrir el proyecto Android en Android Studio.
2. Configurar el proyecto de Firebase correspondiente.
3. Incorporar el archivo `google-services.json` cuando corresponda.
4. Verificar que Firebase Authentication y Cloud Firestore estén configurados.
5. Sincronizar Gradle.
6. Compilar e instalar la aplicación en un dispositivo Android compatible.

## Estado del proyecto

Versión 3.0.0: lista para consumidores (ver `CHANGELOG.md`). Pendiente: validar en el circuito físico los turnos Bluetooth/WiFi y medir el consumo real.

Los componentes de la aplicación Android y el firmware Arduino se trabajan como partes de un mismo sistema. La integración debe validarse mediante pruebas de comunicación, recepción de mediciones, control de actuadores, autenticación y recuperación ante desconexiones.

## Objetivo

Desarrollar una solución IoT que permita supervisar variables ambientales y controlar dispositivos electrónicos de forma inalámbrica, incorporando mecanismos de seguridad, automatización local y una interfaz móvil de administración.

---

**Repositorio:** [SmartSense-IoT](https://github.com/skyiwii/SmartSense-IoT)