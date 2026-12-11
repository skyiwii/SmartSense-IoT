# Instalación para desarrollo y demostración – SmartSense IoT 3.0

Pasos para compilar todo desde otro PC: Firebase → Arduino → App → prueba con el circuito.

## 1. Firebase (una sola vez por proyecto)

1. Consola de Firebase → proyecto `smartsenseiot-65139` (o uno nuevo).
2. **Authentication → Método de acceso → Correo electrónico/contraseña: Habilitar.**
   (La usan las personas y también la cuenta propia de cada dispositivo.)
3. **Authentication → Configuración → Protección contra la enumeración de correos: activada.**
4. **Authentication → Plantillas**: idioma **español** (verificación y restablecimiento).
5. **Firestore Database → Reglas**: pegar el contenido de `firestore.rules` y **Publicar**.
   Sin este paso el dispositivo no puede subir datos y la app no ve el historial.
6. Configuración del proyecto → app Android `cl.smartsense.smartsenseiot` → descargar
   `google-services.json` y copiarlo en `app/`.
7. (Producción) Google Cloud → APIs y servicios → Credenciales → restringir la clave de API a la app
   Android (huella SHA-256) y a *Identity Toolkit API* y *Cloud Firestore API*. Activar **App Check**.

## 2. Arduino

1. Arduino IDE 2.x → paquete **Arduino UNO R4 Boards**.
2. Bibliotecas: **ArduinoBLE**, **DHT sensor library** y **Adafruit Unified Sensor**.
3. Abrir `arduino/SmartSenseArduino/SmartSenseArduino.ino`.
4. En `config.h`:
   * `PAIRING_CODE`: el código de esa unidad (ejemplo de fábrica: `SSIOT-K7Q9-XM4P-2026`).
   * `SENSOR_MODE 1` (DHT11 + LDR).
   * `FIREBASE_API_KEY` y `FIREBASE_PROJECT_ID` iguales a los de `google-services.json`.
5. Armar el circuito según `arduino/README.md` (ojo con las resistencias de 1 kΩ).
6. Cargar y abrir el Monitor Serie a 115200 baudios. Anotar el nombre `SmartSense-XXXX`.

## 3. App Android

1. Android Studio (versión con AGP 9.4 o superior) → *Open* → carpeta del proyecto.
2. Esperar la sincronización de Gradle.
3. Conectar un teléfono con Android 7.0 o superior (Bluetooth LE) con *Depuración USB*.
4. *Run* (app `app`).
5. Para una versión de producción: *Build → Generate Signed App Bundle / APK* con una clave guardada
   **fuera** del repositorio.

## 4. Prueba completa con el circuito

1. Crear una cuenta en la app (aceptar los términos) → abrir el correo y verificar → iniciar sesión.
   Arriba debe aparecer **"Bienvenido, [nombre]"**.
2. *Mi dispositivo* → ingresar el código de `config.h` → **Guardar código**.
3. Buscar → tocar el que dice **Tu dispositivo** → aceptar permisos de Bluetooth.
4. Con internet en el teléfono, la app vincula el dispositivo a la cuenta y activa su cuenta de nube.
5. *Mi dispositivo → WiFi del dispositivo*: nombre de la red (2,4 GHz) y contraseña → **Enviar**.
6. Comprobar en Firestore → `telemetria/<ID>/estado/actual` con `origen: "app"`.
7. Desconectar desde la app y esperar ~5 minutos: en el Monitor Serie aparece
   `Ventana WiFi terminada: OK` y en Firestore `origen: "dispositivo"`.
8. *Pruebas y diagnóstico* → modo Prueba → **Crítico**: LED rojo y buzzer durante 15 s.

## 5. Pruebas automáticas

* App: *Run tests* sobre `app/src/test`. Para incluir la interoperabilidad con el firmware, compilar el
  emulador (`arduino/README.md`, sección 6) y definir la variable de entorno
  `SMARTSENSE_EMULATOR=<ruta>/host_emulator`.
* Firmware: `./test/host_emulator selftest`.
