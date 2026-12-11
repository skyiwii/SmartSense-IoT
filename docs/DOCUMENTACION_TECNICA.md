# SmartSense IoT 3.0 – Documentación técnica de lo integrado

Documento de referencia del sistema (app Android + dispositivo Arduino UNO R4 WiFi + Firebase).
Sirve como base para el informe de la Evaluación 4, pero **no** es el informe ni la plantilla.

---

## 1. Resumen del sistema

SmartSense IoT es un monitor ambiental de interior. El dispositivo mide temperatura, humedad
y luz, aplica reglas automáticas (LED verde, LED rojo y buzzer) y envía sus datos por dos caminos:

| Camino | Cuándo | Para qué |
|---|---|---|
| **Bluetooth Low Energy** (dispositivo ↔ teléfono) | El teléfono está cerca y la app abierta | Lectura en vivo, control (modos, actuadores, reglas), pruebas y configuración del WiFi |
| **WiFi → Firebase** (dispositivo → nube) | Nadie está conectado por Bluetooth y hay una red configurada | Que las mediciones lleguen a la nube aunque el teléfono esté lejos |

La app es de **lectura**: no mide nada; recibe, muestra y guarda lo que mide el dispositivo.

```text
                ┌───────────────────────────────┐
                │        App Android 3.0        │
                │  Kotlin + Jetpack Compose     │
                │  Lectura en vivo / control    │
                └──────┬─────────────────┬──────┘
   BLE cifrado (SSP v1)│                 │ HTTPS (SDK Firebase)
   AES-128-CTR + HMAC  │                 │ usuario con correo verificado
                ┌──────▼──────┐   ┌──────▼─────────────────────────┐
                │ Arduino UNO │   │ Firebase                        │
                │  R4 WiFi    │──►│  Authentication (correo+clave)  │
                │ DHT11 + LDR │   │  Cloud Firestore (reglas)       │
                │ LED + buzzer│   └─────────────────────────────────┘
                └─────────────┘  HTTPS REST (cuenta propia del dispositivo,
                                 ventana WiFi cada 5 min)
```

---

## 2. Hardware

### 2.1 Componentes

| Componente | Modelo | Función |
|---|---|---|
| Microcontrolador | Arduino UNO R4 WiFi (Renesas RA4M1 48 MHz, 32 kB RAM) | Lógica, reglas, cifrado |
| Radio | Módulo ESP32-S3 integrado en la placa | Bluetooth LE 5 y WiFi 2,4 GHz |
| Temperatura y humedad | **DHT11** | 0 a 50 °C (±2 °C), 20–90 % HR (±5 %), lectura cada 2 s |
| Luz | LDR + resistencia 10 kΩ | Luminosidad relativa 0–100 % |
| Indicador normal | LED verde + resistencia | Todo en orden |
| Indicador advertencia | LED rojo + resistencia | Algún valor sobre el límite |
| Alarma | Buzzer pasivo (tone, 2 kHz en pulsos) | Nivel crítico |

### 2.2 Conexiones (versión 3)

| Componente | Pin | Conexión |
|---|---|---|
| DHT11 | D2 | VCC → 5V, GND → GND, DATA → **D2**, resistencia **10 kΩ entre datos y 5V** (los módulos de 3 pines ya la traen) |
| LDR | A0 | 5V → LDR → **A0** → 10 kΩ → GND |
| LED verde | D8 | **D8** → resistencia **1 kΩ** → ánodo; cátodo → GND |
| LED rojo | D9 | **D9** → resistencia **1 kΩ** → ánodo; cátodo → GND |
| Buzzer pasivo | D3 | **D3** → (+) buzzer; (−) → GND (ver 2.3) |

### 2.3 Correcciones de hardware

1. **Límite de corriente por pin.** El RA4M1 entrega como máximo **8 mA por pin**. Con 220 Ω un LED
   consume unos 12 mA y supera ese límite. Usar **1 kΩ** (≈3 mA, brillo suficiente en interior) o 470 Ω
   como mínimo (≈6 mA).
2. **Buzzer.** Un buzzer piezoeléctrico pasivo consume pocos mA y puede ir directo al pin. Si el buzzer
   es **magnético** (bobina), usar un transistor NPN (2N2222 o BC547) con resistencia de base de 1 kΩ y un
   diodo 1N4148 en paralelo al buzzer.
3. **DHT11.** Requiere resistencia de *pull-up* de 10 kΩ en la línea de datos (algunos módulos ya la traen).
   Con cables de más de 1 m, bajar a 4,7 kΩ. El firmware no lee más rápido que cada 2 s.
4. **Alimentación.** Fuente USB-C de 5 V / 1 A. Los picos del WiFi superan los 300 mA por instantes;
   un cargador débil o un cable largo puede reiniciar la placa durante la subida a la nube.

### 2.4 Antena y radio

* La placa usa la **antena impresa (PCB) del módulo ESP32-S3**, compartida por Bluetooth y WiFi.
  Solo opera en **2,4 GHz** (no se conecta a redes de 5 GHz).
* **Una sola radio**: el UNO R4 WiFi no puede tener Bluetooth y WiFi activos al mismo tiempo
  (limitación documentada por Arduino). Por eso el firmware usa **turnos** (sección 4).
* Ubicación recomendada: a más de 30 cm de superficies metálicas y microondas, sin caja metálica.
  Alcance Bluetooth esperado en interior: 5–10 m. WiFi: el router a no más de 2 muros de distancia.
* La señal Bluetooth se muestra en la app como *excelente / buena / débil / muy débil* (RSSI ≥ -60,
  ≥ -75, ≥ -85 dBm y menor).

### 2.5 Consumo de energía (estimación)

Valores de orden de magnitud para dimensionar la fuente; **deben medirse** con un medidor USB en el
circuito real para el informe.

| Estado | Corriente aprox. a 5 V | Duración |
|---|---|---|
| Bluetooth anunciando / conectado + sensores | 90–130 mA | Casi todo el tiempo |
| LED encendido (1 kΩ) | +3 mA por LED | Según reglas |
| Buzzer sonando | +5–30 mA | Solo en crítico |
| Ventana WiFi (conexión + HTTPS) | 150–350 mA (picos) | 5–20 s cada 5 min |

Estimación diaria: ≈ 0,12 A × 24 h ≈ **2,9 Ah/día a 5 V (≈ 14 Wh/día)**. No es apto para pilas;
se alimenta con cargador. Medidas de ahorro ya aplicadas: lectura del DHT11 cada 2 s, notificaciones
solo al cambiar los valores o cada 10 s, WiFi encendido solo durante la ventana y luego apagado
(`WiFi.end()`), subida en lotes de hasta 8 mediciones.

---

## 3. Firmware (arduino/SmartSenseArduino)

| Archivo | Responsabilidad |
|---|---|
| `config.h` | Lo único que se edita por unidad: código de la caja, sensores, pines, tiempos, proyecto Firebase |
| `SmartSenseArduino.ino` | Pines, lectura de sensores, BLE, EEPROM, WiFi cifrado, turnos BLE/WiFi, ciclo principal |
| `ss_device.*` | Modos AUTO/MANUAL/PRUEBA, reglas, contingencia, búfer sin conexión, identificar, WiFi y diagnóstico |
| `ss_protocol.*` | Protocolo seguro SSP v1 (autenticación mutua, cifrado, antirrepetición, derivación de claves) |
| `ss_crypto.*` | AES-128, SHA-256, HMAC-SHA256, PBKDF2 (sin bibliotecas externas) |
| `ss_cloud_core.*` | Cola de mediciones, hora, reintentos y JSON de Firestore (probado en PC) |
| `ss_cloud.*` | Ventana WiFi: conexión, hora NTP, inicio de sesión y envío HTTPS |

### 3.1 Reglas del modo AUTO (idénticas en la app y en el firmware)

| Condición | LED verde | LED rojo | Buzzer |
|---|---|---|---|
| Todo bajo los límites | Encendido | Apagado | Apagado |
| Temp. ≥ advertencia **o** humedad ≥ límite **o** luz ≤ límite | Apagado | Encendido | Apagado |
| Temp. ≥ crítica | Apagado | Encendido | **Encendido (pulsos)** |

Valores de fábrica: advertencia 30 °C, crítica 35 °C, humedad 70 %, luz 20 %. Cada actuador se puede
deshabilitar. Los umbrales se guardan en la EEPROM y en la cuenta del usuario.

### 3.2 Memoria EEPROM

| Rango | Contenido | Protección |
|---|---|---|
| 0–63 | Umbrales y actuadores habilitados | Número mágico y validación de rangos |
| 64–186 | Red WiFi: largo, nonce (8 B), datos (102 B), etiqueta (8 B) | **Cifrado AES-128-CTR + HMAC-SHA256** con clave derivada del código de la caja (`HMAC(PSK,"SSWF")`) |

---

## 4. Conexión y reintentos

### 4.1 Turnos Bluetooth / WiFi en el dispositivo

```text
 Bluetooth anunciando ──(app conectada)──► Lectura en vivo (WiFi apagado)
        │
        │ 15 s sin app conectada y hay una medición pendiente cada 5 min
        ▼
 BLE.stopAdvertise → WiFi.begin → hora NTP → inicio de sesión → POST :commit → WiFi.end
        │
        └──► BLE.advertise (si falla: se reinicia el Bluetooth; en último caso, reinicio de la placa)
```

| Parámetro | Valor | Dónde |
|---|---|---|
| Inactividad Bluetooth antes de usar WiFi | 15 s | `BLE_IDLE_BEFORE_WIFI_MS` |
| Intervalo de muestras a la nube | 5 min | `SAMPLE_INTERVAL_MS` |
| Tiempo máximo de conexión WiFi | 12 s | `WIFI_TIMEOUT_MS` |
| Tiempo máximo de respuesta HTTPS | 15 s | `HTTP_TIMEOUT_MS` |
| Reintento si falla | 30 s, 60 s, 120 s… máx. 10 min, **sin límite de intentos** | `retryDelayMs()` |
| Token de sesión | Reutilizado 50 min (expira a los 60) | `ss_cloud.cpp` |
| Bluetooth que no arranca | Reintento cada 30 s sin reiniciar | `.ino` |

### 4.2 Reconexión en la app

| Parámetro | Valor |
|---|---|
| Espera entre intentos | 1, 2, 4, 8, 15, 30 y luego **60 s**, **sin límite** mientras la app esté abierta |
| Búsqueda de la dirección nueva | Desde el 3.er intento (por si cambió la dirección Bluetooth) |
| Ping de vida del enlace | Cada 15 s, o tras 6 s sin mensajes |
| Enlace dado por perdido | 20 s sin respuesta |
| Tiempo límite de cada comando | 4 s (si no llega el ACK se informa como fallido) |
| Conexión automática al abrir | Sí, con el último dispositivo (se puede desactivar en Configuración) |

### 4.3 Contingencia

| Situación | Comportamiento |
|---|---|
| Se pierde el teléfono en MANUAL o PRUEBA | A los 10 s el dispositivo vuelve a AUTO y lo informa al reconectar |
| Sin teléfono ni internet | El dispositivo sigue aplicando sus reglas; guarda 1 medición/min (120 = 2 h) para la app y 1 cada 5 min (48 = 4 h) para la nube |
| Teléfono sin internet | Las mediciones se guardan **cifradas** en el teléfono y se suben al volver la red (reintento 5 s → 5 min) |
| Corte de luz | Al volver, recupera umbrales y red WiFi desde la EEPROM y arranca en AUTO |
| Sensor desconectado | Indicador `sensorFault`; la app muestra un aviso; las reglas usan solo los valores válidos |

---

## 5. Protocolo seguro SSP v1 (Bluetooth)

### 5.1 Autenticación y claves

* **PSK** = PBKDF2-HMAC-SHA256(código de la caja, "SmartSense-IoT-PSK-v1", 10 000 iteraciones, 32 B).
* **Desafío-respuesta mutuo**: HELLO (A0, nonce app 16 B) → CHALLENGE (A1, nonce dispositivo 8 B) →
  PROOF (A2, HMAC de la app) → AUTH_OK (A3, HMAC del dispositivo). El código nunca viaja.
* **Claves de sesión** nuevas en cada conexión: HMAC(PSK, "SSK" | nonces).
* **Bloqueo**: 5 pruebas fallidas → 30 s; desconexión si no se autentica en 10 s.

### 5.2 Formato de trama (≤ 20 bytes, cabe en un paquete BLE)

`[tipo 1 B][contador 4 B][contenido cifrado AES-128-CTR ≤ 7 B][etiqueta HMAC-SHA256 truncada 8 B]`

El contador es estrictamente creciente (antirrepetición) y la etiqueta incluye la dirección
(0x41 app→dispositivo, 0x44 dispositivo→app), por lo que una trama no se puede reenviar ni reflejar.

### 5.3 Lista de comandos y respuestas

| Código | Nombre | Sentido | Contenido | Respuesta |
|---|---|---|---|---|
| 0x01 | SENSOR | D→A | temperatura (décimas, int16), humedad %, luz % | — |
| 0x02 | STATE | D→A | actuadores, modo, indicadores | — |
| 0x03 | ACK | D→A | tipo, contador, resultado (0 ok, 1 inválido, 2 no permitido en el modo, 3 valor fuera de rango) | — |
| 0x04 / 0x05 | LOG / LOG_END | D→A | mediciones guardadas sin conexión | — |
| 0x10 | SET_MODE | A→D | AUTO / MANUAL / PRUEBA | ACK + STATE |
| 0x11 | SET_ACTUATORS | A→D | bits de LED/buzzer (solo MANUAL) | ACK + STATE |
| 0x12 | SET_CONFIG | A→D | umbrales y actuadores habilitados | ACK (se guarda en EEPROM) |
| 0x13 | SYNC_REQUEST | A→D | — | LOG… + LOG_END |
| 0x14 / 0x07 | PING / PONG | A↔D | número | PONG |
| 0x15 | TEST_ACTUATOR | A→D | actuador, segundos (1–10, solo PRUEBA) | ACK + STATE |
| 0x16 | IDENTIFY | A→D | segundos | ACK (parpadeo y pitido) |
| 0x17 | WIFI_CHUNK | A→D | índice + 6 bytes de la red | ACK |
| 0x18 | WIFI_APPLY | A→D | largo total (0 = olvidar red) | ACK + STATE |
| 0x19 | TEST_TEMPERATURE | A→D | temperatura (décimas) + segundos 1–30 (solo PRUEBA) | ACK + SENSOR + STATE |

**Datos mal formados**: una trama con largo incorrecto, etiqueta inválida, contador repetido o tipo
desconocido se descarta sin procesarse (la app la cuenta en *Mensajes rechazados*). Un comando con valores
fuera de rango recibe ACK con resultado 3. Esto está cubierto por pruebas (sección 12).

---

## 6. Nube (Firebase)

### 6.1 Modelo de datos (Cloud Firestore)

| Ruta | Contenido | Lee | Escribe |
|---|---|---|---|
| `usuarios/{uid}` | nombre, correo, rol, creado, versión y fecha de términos aceptados | Dueño verificado | Dueño |
| `usuarios/{uid}/configuracion/umbrales` | reglas AUTO | Dueño verificado | Dueño verificado |
| `usuarios/{uid}/dispositivos/{id}` | nombre, última conexión | Dueño verificado | Dueño verificado |
| `registro_dispositivos/{id}` | dueño, nombre, fecha, UID de la cuenta del dispositivo | Solo su dueño | Dueño (crear si no existe) |
| `telemetria/{id}/lecturas/{intervalo}` | temperatura, humedad, luz, timestamp, origen (`app`/`dispositivo`) | Dueño del dispositivo | Dueño o cuenta del dispositivo |
| `telemetria/{id}/estado/actual` | última lectura + LED, buzzer, modo | Dueño del dispositivo | Dueño o cuenta del dispositivo |

El identificador del documento de historial es `timestamp / 300 000` (intervalo de 5 min). La app y el
dispositivo calculan el mismo valor, así que si ambos suben el mismo intervalo **se sobrescribe, no se duplica**.

### 6.2 Capacidad y política de almacenamiento

* 1 documento por intervalo de 5 min ⇒ 288/día, ≈ 8 640/mes por dispositivo, ≈ 150 bytes cada uno
  ⇒ **≈ 1,3 MB/mes por dispositivo**. El plan gratuito de Firestore (1 GiB) alcanza para cientos de
  dispositivos-año.
* Lecturas: el historial pide como máximo 9 000 documentos (31 días).
* Retención: los datos se conservan mientras la cuenta exista; el usuario los borra todos con
  *Eliminar cuenta*. Para producción a gran escala se recomienda una política TTL de 12 meses en
  `lecturas` (configurable en la consola de Firestore).
* En el teléfono: cola cifrada sin límite práctico (se vacía al subir); en el dispositivo: 120 + 48 mediciones.

### 6.3 Identidad de la nube del dispositivo

* Correo: `<id>@dispositivos.smartsense-iot.cl` (no es un buzón real; Firebase no lo verifica).
* Contraseña: 32 caracteres hexadecimales = `HMAC(PSK,"SSFB")`; no está escrita en ningún archivo.
* Al vincular, la app crea esa cuenta con una **instancia separada** de Firebase (la sesión del usuario
  no se cierra) y guarda su UID en `registro_dispositivos`. Las reglas solo dejan escribir
  telemetría a ese UID.

---

## 7. Aplicación Android

### 7.1 Pantallas

| Pantalla | Contenido |
|---|---|
| Inicio de sesión / Registro | Correo verificado obligatorio; cláusula de términos; recuperación de contraseña |
| Inicio | "Bienvenido, [nombre]", estado general (Todo en orden / Atención / Crítico), temperatura, humedad, luz, origen del dato, modo, actuadores, estado de la nube, accesos rápidos y aviso de app de lectura |
| Mi dispositivo | Código de la caja, conexión, identidad verificada, identificar, WiFi del dispositivo, calidad del enlace, búsqueda |
| Historial | Períodos, rango de fechas, variable, gráfico con límites, resumen, lista y exportación CSV |
| Control manual | Interruptores confirmados por el dispositivo |
| Pruebas y diagnóstico | Prueba de LED/buzzer y simulación de temperatura |
| Configuración | Tema, unidades, alertas, conexión automática, reglas, nombre del dispositivo, desvincular, cuenta, eliminar cuenta |
| Acerca de | Qué hace la app, cómo llegan los datos, seguridad, términos, versión |

### 7.2 Arquitectura

* **Capas**: `domain` (modelos, reglas, contratos) → `data` (Bluetooth, Firebase, almacenamiento
  cifrado) → `feature` (pantallas y ViewModels) → `core` (diseño, permisos, notificaciones, registro).
* **Fuente de verdad**: el dispositivo. La interfaz muestra lo que el dispositivo confirma (ACK/STATE).
* **Tema**: claro/oscuro con colores de estado accesibles (contraste ≥ 4,5:1), objetivos táctiles ≥ 48 dp,
  descripciones para lectores de pantalla.

### 7.3 Versiones de Android (minSdk / targetSdk)

| Valor | Justificación |
|---|---|
| **minSdk 24** (Android 7.0) | Cubre más del 97 % de los teléfonos activos; tiene Android Keystore con AES-GCM (necesario para cifrar el código y la cola local) y BLE estable |
| **targetSdk / compileSdk 37** | Exigido por Google Play para publicar actualizaciones; activa los permisos Bluetooth modernos (`BLUETOOTH_SCAN` sin ubicación), notificaciones con permiso (Android 13+) y pantalla completa obligatoria (Android 15+) |

---

## 8. Seguridad por niveles

| Nivel | Control | Implementación |
|---|---|---|
| Dispositivo | Sin contraseñas por defecto | Código único por unidad; sin código válido no inicia el Bluetooth |
| Dispositivo | Secretos almacenados cifrados | WiFi en EEPROM con AES-CTR + HMAC |
| Dispositivo | Monitor Serie sin secretos | Solo imprime nombre, ID, mediciones y resultados |
| Bluetooth | Autenticación mutua y cifrado | SSP v1 (sección 5) |
| Bluetooth | Antirrepetición y bloqueo | Contadores, dirección en la etiqueta, 5 intentos / 30 s |
| Teléfono | Secretos protegidos por hardware | Código y cola en Android Keystore (AES-256-GCM) |
| Teléfono | Sin respaldos de datos sensibles | `allowBackup=false`, reglas de extracción |
| Teléfono | Solo tráfico cifrado | `network_security_config` sin texto plano |
| Teléfono | Registros sin datos personales | `SecureLog` (solo tipo de error en producción) |
| Teléfono | Mínimo privilegio | Permisos Bluetooth sin ubicación (Android 12+), notificaciones opcionales |
| Cuenta | Identidad verificada | Correo verificado antes de entrar; mensajes que no revelan si una cuenta existe |
| Cuenta | Fuerza bruta | Bloqueo progresivo de inicio de sesión en la app + protección de Firebase |
| Nube | Acceso por dueño | Reglas de Firestore con denegación por defecto y validación de datos |
| Nube | Integridad | Tipos, claves permitidas y rangos validados en las reglas |
| Privacidad | Consentimiento | Cláusula aceptada y versionada al registrarse |
| Privacidad | Derechos del titular | Exportar (CSV) y eliminar cuenta y datos desde la app |

### 8.1 Relación con normas

| Norma | Requisito | Dónde se cumple |
|---|---|---|
| ISO/IEC 27001:2022 A.5.15 / A.8.3 Control de acceso | Solo el dueño accede | `firestore.rules`, `AuthViewModel.kt` |
| ISO/IEC 27001 A.5.17 Información de autenticación | Secretos únicos, no por defecto | `config.h`, `SecretStore.kt` |
| ISO/IEC 27001 A.8.5 Autenticación segura | Correo verificado, bloqueo de intentos | `FirebaseAuthRepository.kt`, `CredentialPolicy.kt` |
| ISO/IEC 27001 A.8.15 Registro | Registros sin datos sensibles | `SecureLog.kt` |
| ISO/IEC 27001 A.8.20 / A.8.24 Redes y criptografía | TLS, AES, HMAC, PBKDF2 | `network_security_config.xml`, `ss_crypto.*`, `SspCrypto.kt` |
| ISO/IEC 27001 A.5.34 Privacidad y datos personales | Consentimiento, supresión | `LegalTexts.kt`, `SettingsScreen.kt` |
| ISO/IEC 27400:2022 (seguridad y privacidad IoT) | Controles para dispositivo, red y servicio | Toda la tabla 8 |
| ETSI EN 303 645 5.1 | Sin contraseñas universales por defecto | Código único por unidad |
| ETSI EN 303 645 5.4 | Guardar parámetros sensibles de forma segura | EEPROM cifrada, Keystore |
| ETSI EN 303 645 5.5 | Comunicación segura | SSP v1, HTTPS |
| ETSI EN 303 645 5.8 | Proteger datos personales | Reglas, cifrado local |
| ETSI EN 303 645 5.9 | Resiliencia ante caídas | Contingencia (4.3) |
| ETSI EN 303 645 5.11 | Borrado de datos del usuario | Eliminar cuenta, olvidar WiFi, desvincular |
| OWASP IoT Top 10 (I1 a I10) | Contraseñas débiles, servicios inseguros, interfaces del ecosistema, actualización, componentes, privacidad, transferencia, gestión, configuración, físico | I1 código único; I3 reglas + Auth; I6 consentimiento y supresión; I7 cifrado; I9 sin valores por defecto inseguros |
| IEC 62443 (entorno OT) | Zonas y conductos, mínimo privilegio, disponibilidad | Ver 8.2 |

### 8.2 Análisis del entorno IoT/OT (IEC 62443)

* **Zonas**: (1) dispositivo de campo, (2) teléfono del usuario, (3) nube.
* **Conductos**: BLE cifrado (1↔2), HTTPS con cuenta propia (1→3), HTTPS con usuario verificado (2↔3).
  No hay conducto directo de internet hacia el dispositivo (no abre puertos ni escucha conexiones).
* **Disponibilidad primero** (prioridad en OT): las reglas de seguridad física (LED/buzzer) funcionan en el
  dispositivo aunque fallen el teléfono, la nube o el WiFi.
* **Nivel de seguridad objetivo**: SL-2 (protección contra ataques intencionales con medios simples):
  autenticación de cada parte, integridad y confidencialidad de los mensajes, registro de rechazos.

### 8.3 Protección de datos personales (Chile)

* Ley N° 19.628 sobre protección de la vida privada (vigente).
* Ley N° 21.719, que la reforma y crea la Agencia de Protección de Datos Personales. Su entrada en
  vigencia fue postergada al **15 de octubre de 2027** por la Ley N° 21.855 (publicada el 23-11-2026).
  La app ya aplica sus principios: finalidad (solo monitoreo), proporcionalidad (sin ubicación ni
  contactos), consentimiento informado, seguridad, y derechos de acceso (CSV) y supresión.
* Datos tratados: nombre, correo, mediciones ambientales con fecha y hora. Las mediciones de un hogar
  pueden revelar hábitos (presencia, horarios), por eso solo el dueño las ve.

---

## 9. Riesgos y tratamiento

| Riesgo | Probab. | Impacto | Tratamiento |
|---|---|---|---|
| Robo o copia del código de la caja | Baja | Alto | El código no está en el teléfono en texto plano; desvincular libera la cuenta; nuevo código requiere reprogramar |
| Suplantación del dispositivo por Bluetooth | Baja | Alto | Autenticación mutua; el nombre no basta |
| Captura y reenvío de tramas | Media | Medio | Contador y etiqueta HMAC |
| Acceso a datos de otro usuario | Baja | Alto | Reglas de Firestore por dueño |
| Clave de API de Firebase visible en la app/firmware | Alta | Bajo | Es pública por diseño; el acceso lo controlan Auth y reglas; restringirla por app en Google Cloud y activar App Check |
| Red WiFi sin internet | Media | Bajo | Cola de 4 h y respaldo por la app |
| Pérdida del teléfono | Media | Medio | Sesión de Firebase revocable cambiando la contraseña; datos locales cifrados |
| Interferencia en 2,4 GHz | Media | Bajo | Reintentos ilimitados; reglas locales siguen funcionando |
| Sobrecorriente en pines | Media | Medio | Resistencias de 1 kΩ y transistor para buzzer magnético (2.3) |
| Falla del DHT11 | Media | Medio | Indicador de falla y aviso en la app |

## 10. Plan de contingencia (operación)

1. **Sin teléfono**: el dispositivo continúa en AUTO; el usuario ve los LED y oye el buzzer.
2. **Sin internet en el dispositivo**: guarda 4 h para la nube; al conectarse la app, se suben por Bluetooth.
3. **Firebase caído**: la app guarda las mediciones cifradas y reintenta; el dispositivo reintenta hasta 10 min.
4. **Dispositivo no responde**: desenchufar 10 s; conserva su configuración. Si el Bluetooth no aparece,
   actualizar el firmware del módulo con *Firmware Updater* del IDE.
5. **Código comprometido**: desvincular en la app, reprogramar `PAIRING_CODE` con un código nuevo y
   volver a vincular.
6. **Respaldo**: los datos viven en Firestore (servicio replicado de Google); el usuario puede exportar CSV.

## 11. Preparación para producción

* Firmar la app con una clave de *release* guardada fuera del repositorio (Android Studio → *Build →
  Generate Signed App Bundle*); publicar como `.aab`.
* Publicar `firestore.rules` y restringir la clave de API a la app Android (huella SHA-256) y a las APIs
  *Identity Toolkit* y *Cloud Firestore*. Activar **App Check** (Play Integrity) en producción.
* Activar la protección contra enumeración de correos en Firebase Authentication.
* Plantillas de correo de Firebase en español.
* Cada unidad sale de fábrica con su propio `PAIRING_CODE` impreso en la caja.

## 12. Pruebas realizadas

| Prueba | Resultado |
|---|---|
| Pruebas unitarias de la app (credenciales, criptografía, protocolo, dispositivo simulado, preferencias) | 47 aprobadas |
| Interoperabilidad con el **firmware real compilado para PC** (sesión completa, código incorrecto, identidad, contingencia y búfer, WiFi, contraseña de nube, diagnóstico de temperatura) | 6 aprobadas |
| Autoprueba del firmware: AES FIPS-197, SHA-256 (2), HMAC RFC 4231 (2), PBKDF2 RFC 7914, reglas (2), nube | 9 de 9 |
| JSON de Firestore generado por el firmware | Válido (verificado con un analizador JSON) |
| Tramas mal formadas, repetidas o con etiqueta inválida | Rechazadas (pruebas `SecureProtocolTest`) |
| Comando fuera de modo o fuera de rango | ACK con error (pruebas `SimulatedDeviceTest`) |
| Red WiFi incompleta o contraseña corta | Rechazada (pruebas `SimulatedDeviceTest`) |

**Pendiente** (requiere el circuito y Android Studio): compilar la app, medir consumo real, probar los
turnos Bluetooth/WiFi con el router y la placa, y el alcance Bluetooth.
