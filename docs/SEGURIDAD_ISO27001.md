# Seguridad de la información: SmartSense IoT y la familia ISO/IEC 27000

Este documento explica qué medidas de seguridad implementa el sistema (app Android +
dispositivo IoT + Firebase) y con qué controles de la familia ISO/IEC 27000 se relacionan.

Normas de referencia:

- **ISO/IEC 27001:2022**: sistema de gestión de seguridad de la información; Anexo A con 93 controles.
- **ISO/IEC 27002:2022**: guía de implementación de esos controles.
- **ISO/IEC 27400:2022**: seguridad y privacidad en IoT (riesgos, principios y controles).
- **ISO/IEC 27402:2023**: requisitos de seguridad básicos para dispositivos IoT.
- **ISO/IEC 27701**: extensión de privacidad (protección de datos personales).

> Alcance: es un prototipo académico. Se aplicaron los controles técnicos que corresponden
> al software; los controles organizacionales (políticas, auditorías, gestión de incidentes)
> se documentan como recomendaciones.

## 1. Activos y riesgos considerados

| Activo | Riesgo principal | Tratamiento |
|---|---|---|
| Comandos a actuadores | Un tercero cercano controla el dispositivo por Bluetooth | Autenticación mutua + MAC por trama |
| Identidad del dispositivo | Conectarse a un equipo falso con el mismo nombre | El nombre deriva del código y la autenticación mutua prueba la identidad; botón Identificar |
| Cuentas | Registro con correos ajenos o falsos | Verificación de correo obligatoria |
| Propiedad del dispositivo | Otra cuenta usa un dispositivo ajeno | `registro_dispositivos`: un dueño por dispositivo |
| Mediciones en tránsito (BLE) | Escucha pasiva | Cifrado AES-128-CTR con claves de sesión |
| Tramas capturadas | Reenvío (replay) o modificación | Contador anti-repetición + HMAC-SHA256 |
| Código de emparejamiento | Fuerza bruta / robo del teléfono | PBKDF2, Keystore, bloqueo tras 5 intentos |
| Cuenta del usuario | Acceso a datos de otros usuarios | Firebase Auth + reglas Firestore por usuario |
| Datos en el teléfono | Extracción del almacenamiento o copia de seguridad | Cifrado AES-256-GCM (Keystore) + respaldos deshabilitados |
| Disponibilidad | Corte de BLE o de internet | Reconexión, watchdog, contingencia AUTO, búferes offline |

## 2. Controles implementados (ISO/IEC 27001:2022, Anexo A)

| Control | Qué exige | Implementación en SmartSense | Dónde |
|---|---|---|---|
| **A.5.15** Control de acceso | Acceso según reglas | Sin modo invitado; pantallas protegidas exigen sesión; reglas Firestore `usuarios/{uid}` | `SmartSenseNavHost.kt`, `firestore.rules` |
| **A.5.16** Gestión de identidades | Identidades verificadas | Verificación de correo obligatoria (sin ella no hay sesión ni acceso a Firestore); identidad del dispositivo derivada del código y propiedad única por cuenta | `FirebaseAuthRepository.kt`, `firestore.rules` |
| **A.5.17** Información de autenticación | Gestión segura de credenciales | Contraseñas ≥ 8 con mayúsculas, minúsculas y números; código de emparejamiento sin valor por defecto (el Arduino no inicia BLE si no se define) | `CredentialPolicy.kt`, `config.h` |
| **A.5.30** Continuidad TIC | Disponibilidad ante fallas | Reconexión exponencial, watchdog, modo AUTO local, fail-safe a los 10 s | `DeviceLinkController.kt`, `ss_device.cpp` |
| **A.5.34** Privacidad y protección de PII | Proteger datos personales | Datos aislados por usuario; ID de dispositivo seudónimo (no se sube la MAC); perfil con datos mínimos; sin nombre del teléfono en el anuncio BLE | `FirebaseIoTRepository.kt`, `SspHandshake.deviceIdFor` |
| **A.8.2/A.8.3** Privilegios y restricción de acceso | Mínimo privilegio | Permisos Android mínimos por versión (`neverForLocation` en Android 12+); Firestore deniega por defecto | `AndroidManifest.xml`, `BluetoothAccess.kt` |
| **A.8.5** Autenticación segura | Métodos de autenticación robustos | Firebase Auth (hash en servidor); correo verificado; recuperación de contraseña por correo sin revelar si la cuenta existe; límite de 5 intentos de login (30 s); autenticación mutua desafío-respuesta con el dispositivo | `AuthViewModel.kt`, `SecureSession.kt` |
| **A.8.10** Eliminación de información | Borrado cuando ya no se necesita | Claves de sesión borradas al desconectar; "Olvidar código"; el borrado de la clave Keystore deja ilegibles los datos | `SecureChannel.destroy`, `SecretStore.wipeAll` |
| **A.8.12** Prevención de fuga de datos | Evitar salida no autorizada | `allowBackup=false` y exclusión de transferencia entre equipos; caché de Firestore solo en memoria | `AndroidManifest.xml`, `data_extraction_rules.xml`, `SmartSenseApp.kt` |
| **A.8.13** Respaldo de información | Copias para no perder datos | Búfer local cifrado + búfer en el microcontrolador + sincronización idempotente | `EncryptedMeasurementStore.kt`, `ss_device.cpp` |
| **A.8.15/A.8.16** Registro y monitoreo | Registrar eventos sin exponer datos | Registro sin datos sensibles (producción: solo advertencias); métricas de estabilidad y tramas rechazadas visibles | `SecureLog.kt`, pantalla Conexiones |
| **A.8.20/A.8.21** Seguridad de redes y servicios | Proteger las comunicaciones | Solo TLS hacia Firebase (`cleartextTrafficPermitted=false`); BLE con cifrado de aplicación | `network_security_config.xml` |
| **A.8.24** Uso de criptografía | Algoritmos y gestión de claves adecuados | AES-128-CTR, HMAC-SHA256, PBKDF2 (10 000 it.), AES-256-GCM en reposo; claves de sesión efímeras; claves del teléfono en Android Keystore (no exportables) | `SspCrypto.kt`, `KeystoreCipher.kt` |
| **A.8.25–A.8.29** Desarrollo seguro y pruebas | Programación segura y pruebas de seguridad | Validación de entradas en ambos extremos; comparación en tiempo constante; pruebas automáticas de manipulación, repetición y vectores oficiales | `app/src/test`, `arduino/test` |
| **A.8.26** Requisitos de seguridad de la aplicación | Integridad de transacciones | Cada comando se confirma con ACK; la UI muestra el estado confirmado por el dispositivo, nunca un estado supuesto | `IoTViewModel.kt` |

## 3. Requisitos IoT (ISO/IEC 27400 / 27402)

| Requisito para el dispositivo | Implementación |
|---|---|
| Sin credenciales universales por defecto | `PAIRING_CODE` vacío por defecto: el firmware se detiene con error hasta definir uno propio |
| Comunicación segura | SSP v1: autenticación mutua, cifrado, integridad y anti-repetición |
| Protección ante fuerza bruta | Bloqueo de 30 s tras 5 pruebas fallidas; desconexión si no se autentica en 10 s |
| Validación de datos de entrada | Largo exacto por tipo de trama; rangos de configuración validados (`Config::isValid`) |
| Resiliencia | Opera en AUTO sin la app, vuelve a AUTO si pierde el enlace, conserva la configuración en EEPROM |
| Minimización de datos | Solo temperatura, humedad y luminosidad; no se recolectan datos personales en el dispositivo |

## 4. Protección de datos personales

- **Qué datos personales hay**: nombre y correo (perfil), y las mediciones asociadas a la cuenta.
- **Dónde viven**: Firebase (Auth + Firestore) bajo `usuarios/{uid}`; nadie más puede leerlos (reglas).
- **En tránsito**: TLS hacia Firebase; BLE cifrado entre app y dispositivo.
- **En reposo en el teléfono**: mediciones pendientes y secretos cifrados con AES-256-GCM (Android Keystore).
- **Minimización**: el ID del dispositivo es seudónimo (derivado de la clave, no de la MAC); la lista de
  dispositivos encontrados muestra la intensidad de señal en vez de la dirección MAC.
- **Mensajes de error genéricos**: el inicio de sesión no revela si un correo existe.

## 5. Gestión de credenciales y datos sensibles en la app

| Dato | Tratamiento |
|---|---|
| Contraseña de la cuenta | Nunca se guarda; se borra del estado de la pantalla tras usarla |
| Sesión de Firebase | Gestionada por el SDK de Firebase |
| Código de emparejamiento | Se deriva a PSK (PBKDF2) y solo la PSK se guarda, cifrada con Keystore |
| Claves de sesión BLE | Solo en memoria; se borran (sobrescriben con ceros) al desconectar |
| Último dispositivo | Guardado cifrado; se elimina con "Olvidar código y dispositivo" |
| Registros (logcat) | Nunca incluyen claves, tramas, correos ni mediciones |

## 6. Configuración pendiente en la consola de Firebase

1. **Reglas de Firestore**: copiar `firestore.rules` en *Firestore Database > Reglas* y publicar.
2. **Authentication**: activar *Email/Password*. Recomendado: activar *Email enumeration protection*.
3. **App Check** (recomendado): registrar la app con Play Integrity para que solo la app oficial acceda a Firebase.
4. **Restringir la API key** en Google Cloud Console al paquete `cl.smartsense.smartsenseiot` y su huella SHA-1.
5. *Authentication > Templates*: idioma español para los correos de verificación y recuperación.
6. Los datos antiguos en `dispositivos/simulador_1` quedan bloqueados por las nuevas reglas; pueden eliminarse.

## 7. Limitaciones conocidas (riesgo residual)

- El UNO R4 no expone un generador aleatorio por hardware en el core de Arduino; el nonce del dispositivo
  se obtiene de ruido analógico y tiempos mezclados con SHA-256. La seguridad de cada sesión se apoya
  también en el nonce de 16 bytes de la app (`SecureRandom`).
- La etiqueta de 8 bytes (64 bits) es suficiente para sesiones cortas, pero es menor que la estándar
  de 16 bytes; se eligió para caber en el MTU mínimo de BLE.
- El código de emparejamiento está en el firmware: quien tenga acceso físico al Arduino podría leerlo.
  En un producto real se usaría un elemento seguro o almacenamiento protegido.
- No se implementó BLE *Secure Connections* (emparejamiento a nivel de enlace) porque ArduinoBLE no
  lo soporta de forma estable en el UNO R4; la seguridad se resuelve en la capa de aplicación.
