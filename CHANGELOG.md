# Lista de cambios – SmartSense IoT

## Versión 3.0.0 (10-12-2026) – Versión de producción para consumidores

Esta versión se hizo en una carpeta aparte (`SmartSenseIoT-Test`) a partir del estado del
repositorio del 02-12-2026. La carpeta original `SmartSenseIoT` no se modificó.

### Hardware y firmware (Arduino UNO R4 WiFi)

| # | Cambio | Archivos |
|---|---|---|
| 1 | Sensor de temperatura y humedad cambiado de DHT22/DHT11 a **DHT21 (AM2301)**, con validación de rango (-40 a 80 °C, 0 a 100 %) y aviso por Monitor Serie si el sensor falla | `config.h`, `SmartSenseArduino.ino` |
| 2 | **Envío directo a Firebase por WiFi**: el dispositivo sube sus mediciones cada 5 minutos aunque el teléfono esté lejos (Firebase Auth REST + Firestore REST por HTTPS) | `ss_cloud.*`, `ss_cloud_core.*` (nuevos) |
| 3 | **Turnos Bluetooth/WiFi**: el UNO R4 WiFi no puede usar ambas radios a la vez; el firmware pausa el Bluetooth unos segundos para subir datos solo cuando nadie está conectado (15 s sin app) | `SmartSenseArduino.ino` |
| 4 | **Reintentos sin límite**: WiFi con espera creciente (30 s → 10 min máx.) y Bluetooth que se reanuda siempre después de cada ventana WiFi; si el Bluetooth no arranca, reintenta cada 30 s | `SmartSenseArduino.ino`, `ss_cloud_core.cpp` |
| 5 | Cola de 48 mediciones (4 horas) para cuando no hay internet; se suben en lotes de 8 al volver la conexión | `ss_cloud_core.*` |
| 6 | **Configuración de WiFi desde la app** (comandos `WIFI_CHUNK` y `WIFI_APPLY`), por el canal Bluetooth cifrado; la red queda guardada **cifrada** (AES-CTR + HMAC) en la EEPROM con una clave derivada del código de la caja | `ss_device.*`, `ss_protocol.*`, `SmartSenseArduino.ino` |
| 7 | **Diagnóstico de temperatura** (comando `TEST_TEMPERATURE`, solo en modo PRUEBA): el dispositivo aplica sus reglas reales con una temperatura elegida durante 1–30 s; el valor no se guarda ni se sube | `ss_device.*` |
| 8 | Nuevos indicadores en el estado: WiFi configurado, nube al día, error de nube, diagnóstico activo | `ss_device.*` |
| 9 | Cuenta de nube propia del dispositivo, derivada del código de la caja (no hay contraseñas escritas en el código) | `ss_protocol.cpp` |
| 10 | Emulador de PC ampliado (WiFi, contraseña de nube, diagnóstico) y prueba del JSON de Firestore | `arduino/test/host_emulator.cpp` |
| 11 | Corrección de hardware documentada: límite de **8 mA por pin** del UNO R4 (resistencias de LED de 1 kΩ y transistor para el buzzer si es magnético) | `arduino/README.md` |

### Aplicación Android

| # | Cambio | Archivos principales |
|---|---|---|
| 12 | **Diseño nuevo** claro y amigable, con tema claro/oscuro, componentes reutilizables, tarjetas, iconos y colores de estado accesibles | `core/designsystem/**` |
| 13 | Saludo **"Bienvenido, [nombre]"** en el inicio (y "Hola, [nombre]" en el menú), con el nombre registrado al crear la cuenta | `DashboardScreen.kt`, `AuthViewModel.kt`, `FirebaseAuthRepository.kt` |
| 14 | **Cláusula obligatoria de términos y privacidad** al crear la cuenta (casilla nunca marcada por defecto, texto completo y versión aceptada registrada en el perfil) | `RegisterScreen.kt`, `LegalTexts.kt` |
| 15 | Aviso visible de que **la app es de lectura** de los datos que mide el dispositivo (inicio y "Acerca de") | `DashboardScreen.kt`, `AboutScreen.kt` |
| 16 | Pantalla **Acerca de** con funcionamiento, seguridad, términos y versión | `AboutScreen.kt` (nueva) |
| 17 | **Sin simulación**: la app solo muestra datos reales del dispositivo; lejos de él muestra el último dato en la nube con su antigüedad y su origen (WiFi del dispositivo o app) | `IoTViewModel.kt`, `FirebaseIoTRepository.kt` |
| 18 | **Reconexión Bluetooth ilimitada** (1, 2, 4, 8, 15, 30, 60 s) y **conexión automática** al abrir la app | `DeviceLinkController.kt`, `IoTViewModel.kt` |
| 19 | Configurar y olvidar el **WiFi del dispositivo** desde "Mi dispositivo" | `ConnectionsScreen.kt` |
| 20 | **Historial personalizable**: 24 h / 7 días / 30 días / rango de fechas, variable a graficar (temperatura, humedad, luz), gráfico con eje de tiempo y líneas de límite, resumen (mín., máx., promedio, % sobre advertencia), lista y **exportación CSV** | `HistoryScreen.kt` |
| 21 | **Configuración personalizable**: tema, unidad °C/°F, alertas, conexión automática, nombre del dispositivo, reglas con deslizadores y valores de fábrica | `SettingsScreen.kt`, `SettingsStore.kt`, `AppSettings.kt` |
| 22 | **Notificación de alerta crítica** en el teléfono (máx. 1 cada 10 min, sin datos en pantalla bloqueada) | `AlertNotifier.kt` (nuevo) |
| 23 | Modo Pruebas con **simulación de temperatura** (Normal / Advertencia / Crítico según tus límites, o un valor a elección) | `TestModeScreen.kt` |
| 24 | **Eliminar cuenta y todos los datos** desde la app (con contraseña) | `SettingsScreen.kt`, `FirebaseIoTRepository.kt` |
| 25 | Nuevo modelo de datos: `telemetria/{dispositivo}/lecturas/{intervalo de 5 min}` (la app y el dispositivo escriben el mismo documento: sin duplicados) | `FirebaseIoTRepository.kt`, `MeasurementRecord` |
| 26 | Al vincular, la app crea la cuenta de nube del dispositivo con una instancia separada de Firebase (no cierra la sesión del usuario) | `FirebaseIoTRepository.kt` |
| 27 | Versión 3.0.0 (versionCode 3), nombre "SmartSense IoT" y permiso de notificaciones (Android 13+) | `build.gradle.kts`, `AndroidManifest.xml` |

### Seguridad (revisión en todos los niveles)

| # | Cambio | Archivo |
|---|---|---|
| 28 | Reglas de Firestore nuevas: lectura de telemetría solo por el dueño verificado; escritura solo por el dueño o por la cuenta del propio dispositivo; validación de claves, tipos y rangos; rutas antiguas bloqueadas | `firestore.rules` |
| 29 | Las mediciones de diagnóstico nunca se guardan ni generan alertas | `IoTViewModel.kt` |
| 30 | La contraseña WiFi no se guarda en el teléfono ni al rotar la pantalla; nunca se registra en logs | `ConnectionsScreen.kt`, `SspMessages.kt` |
| 31 | Exportación CSV con selector del sistema (el usuario elige dónde guardar; nada se comparte solo) | `HistoryScreen.kt` |

### Pruebas

* 53 pruebas unitarias de la app aprobadas (incluye 6 de interoperabilidad con el firmware real compilado para PC).
* Autoprueba del firmware: 9 de 9 (vectores oficiales FIPS-197, SHA-256, HMAC RFC 4231, PBKDF2 RFC 7914, reglas y nube).
* Ver `docs/DOCUMENTACION_TECNICA.md`, sección 12.

### Pendiente de validar en el circuito físico

* Turnos Bluetooth/WiFi en la placa real (probado en emulador, no en hardware).
* Compilación de las pantallas en Android Studio (el entorno de desarrollo usado no tenía las bibliotecas de Compose).
