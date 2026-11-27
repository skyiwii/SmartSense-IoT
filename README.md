# SmartSense IoT

Sistema de iluminación y monitoreo ambiental inteligente: app Android (Jetpack Compose) que
monitorea y controla un **Arduino UNO R4 WiFi** por **Bluetooth Low Energy**, con cuentas y
datos en **Firebase** y comunicación segura alineada con **ISO/IEC 27001 / 27400**.

- Sensores: temperatura, humedad, luminosidad (LDR).
- Actuadores: LED verde (normal), LED rojo (alerta), buzzer (crítico).
- Modos: **AUTO** (reglas en el Arduino), **MANUAL**, **PRUEBA**.
- Cuentas con **verificación de correo obligatoria** y recuperación de contraseña.
- Cada dispositivo se identifica por su código de etiqueta y queda vinculado a una sola cuenta.

## Empezar

👉 **`docs/GUIA_INSTALACION.md`**: descargar el repo, instalar, crear cuenta, cargar el Arduino,
conectar por Bluetooth, ver los datos en Firebase y probar el circuito real.

## Estructura

```
app/src/main/java/cl/smartsense/smartsenseiot/
├── app/                 Navegación y control de acceso
├── core/                Tema, permisos Bluetooth, registro seguro
├── domain/              Modelos, reglas AUTO, política de credenciales (sin Android)
├── data/
│   ├── bluetooth/       Cliente BLE (cola GATT) + enlace con reconexión y watchdog
│   │   └── protocol/    Protocolo seguro SSP (cifrado, integridad, autenticación)
│   ├── security/        Android Keystore y almacén de secretos
│   ├── local/           Búfer cifrado de mediciones y preferencias
│   ├── sync/            Sincronización con Firebase cuando vuelve la red
│   └── repository/      Firebase Auth y Firestore (datos por usuario, propiedad de dispositivos)
└── feature/             Pantallas: auth y dashboard (panel, conexiones, manual, pruebas,
                         configuración, historial)
app/src/test/            Pruebas unitarias (incluye un dispositivo falso que replica el firmware)
arduino/SmartSenseArduino/   Firmware del Arduino (sensores simulados hasta tener el circuito)
arduino/test/                Pruebas del firmware en el PC
docs/                        Instalación, protocolo, seguridad ISO y cumplimiento de la rúbrica
firestore.rules              Reglas de seguridad de Firestore
```

## Documentación

| Documento | Contenido |
|---|---|
| `docs/GUIA_INSTALACION.md` | Paso a paso en otro PC y lista de pruebas con el circuito |
| `arduino/README.md` | Configuración, conexiones, reglas de funcionamiento e identidad del dispositivo |
| `docs/PROTOCOLO_BLE.md` | Servicio GATT, autenticación, formato de tramas, mensajes, continuidad |
| `docs/SEGURIDAD_ISO27001.md` | Riesgos, controles ISO/IEC 27001:2022, IoT (27400/27402), datos personales |
| `docs/RUBRICA_Y_GUIA.md` | Cómo se cumple cada criterio de la escala y cada paso de la guía |

## Pruebas

### Automáticas

| Conjunto | Qué verifica | Resultado |
|---|---|---|
| `SspCryptoTest` | AES-128 (FIPS-197), HMAC-SHA256 (RFC 4231), PBKDF2 (RFC 7914) | 7/7 |
| `SecureProtocolTest` | Autenticación, suplantación, bloqueo, cifrado, manipulación de cada byte, repetición, reflexión, nombre del dispositivo | 17/17 |
| `SimulatedDeviceTest` | Modos, reglas AUTO, contingencia, búfer offline, identificación | 11/11 |
| `CredentialPolicyTest` | Política de contraseñas, límite de intentos, validación de umbrales | 5/5 |
| `FirmwareInteropTest` | La app (Kotlin) contra el firmware C++ real compilado en el PC | 5/5 |
| `host_emulator selftest` | Criptografía del firmware con vectores oficiales | 8/8 |

En Android Studio: clic derecho en `app/src/test` → *Run tests*. `FirmwareInteropTest` se omite
salvo que se defina `SMARTSENSE_EMULATOR` (ver el archivo).

### Funcionales (registrar con el circuito real)

| ID | Prueba | Resultado |
|---|---|---|
| PF-01 | Registro con verificación de correo e inicio de sesión | Pendiente |
| PF-02 | Enlace BLE autenticado con el Arduino ("Tu dispositivo" + Identificar) | Pendiente |
| PF-03 | Recepción de sensores en el panel y en Firebase (`mediciones/actual`) | Pendiente |
| PF-04 | Control de actuadores en MANUAL y PRUEBA con confirmación | Pendiente |
| PF-05 | Modo AUTO con umbrales configurados | Pendiente |
| PF-06 | Reconexión automática tras apagar y encender Bluetooth | Pendiente |
| PF-07 | Contingencia: vuelta a AUTO a los 10 s sin enlace | Pendiente |
| PF-08 | Rechazo de un dispositivo con otro código / de otra cuenta | Pendiente |
| PF-09 | Mediciones offline sincronizadas al volver la red | Pendiente |
| PF-10 | Recuperación del búfer del Arduino al reconectar | Pendiente |

## Historial

- **v1.0**: prototipo con comunicación BLE entre dos teléfonos (texto plano).
- **v2.0**: protocolo seguro, reconexión, contingencia, almacenamiento offline cifrado,
  datos por usuario en Firebase, firmware para Arduino UNO R4 WiFi y pruebas automáticas.
- **v2.1**: se eliminó el simulador de teléfono (la app trabaja solo con el Arduino),
  verificación de correo, recuperación de contraseña, identidad y propiedad del dispositivo,
  comando Identificar y guía de instalación.
