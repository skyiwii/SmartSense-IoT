// =====================================================================
// SmartSense IoT - Configuración de fábrica del dispositivo (Arduino UNO R4 WiFi)
// Edita SOLO este archivo para adaptar el firmware a cada unidad.
// =====================================================================
#pragma once

// ---------------------------------------------------------------------
// 1) CÓDIGO ÚNICO DEL PRODUCTO (obligatorio)
// Es el código impreso en la caja / etiqueta de ESTA unidad. Cada unidad
// fabricada debe tener uno distinto (10–64 caracteres, letras y números).
// De él se derivan: la clave de cifrado Bluetooth, el nombre "SmartSense-XXXX",
// el ID del dispositivo y la contraseña de su cuenta en la nube.
// Nunca viaja por Bluetooth ni por internet. Si no es válido, el firmware
// no inicia la comunicación (ISO/IEC 27001 A.5.17, ETSI EN 303 645 5.1).
// No publiques este archivo con un código real.
// ---------------------------------------------------------------------
#define PAIRING_CODE "SSIOT-K7Q9-XM4P-2026"

// ---------------------------------------------------------------------
// 2) SENSORES
//   0 = valores simulados (solo para pruebas de laboratorio sin circuito)
//   1 = DHT11 (temperatura + humedad) + LDR   <- producto
//   2 = TMP36/LM35 analógico (solo temperatura) + LDR
// ---------------------------------------------------------------------
#define SENSOR_MODE 1

#define PIN_LDR A0          // divisor de tensión: 5V -> LDR -> A0 -> 10 kΩ -> GND
#define PIN_TEMP_ANALOG A1  // TMP36 / LM35 (SENSOR_MODE 2)
#define PIN_DHT 2           // datos del DHT11 (SENSOR_MODE 1)
#define LDR_INVERTED 0      // 1 si tu divisor entrega más voltaje con menos luz

// ---------------------------------------------------------------------
// 3) ACTUADORES
// ---------------------------------------------------------------------
#define PIN_LED_GREEN 8
#define PIN_LED_RED 9
#define PIN_BUZZER 3        // buzzer pasivo: suena con tone() en pulsos (alarma)
#define BUZZER_FREQUENCY_HZ 2000

// ---------------------------------------------------------------------
// 4) TIEMPOS (ahorro de energía)
// ---------------------------------------------------------------------
#define SENSOR_READ_INTERVAL_MS 2000UL   // el DHT11 necesita >= 1 s entre lecturas (se usan 2 s)
#define HEARTBEAT_INTERVAL_MS 10000UL    // notificación aunque no cambien los valores
#define AUTH_TIMEOUT_MS 10000UL          // tiempo máximo para autenticarse tras conectar
#define BLE_IDLE_BEFORE_WIFI_MS 15000UL  // sin app conectada este tiempo -> se permite la ventana WiFi

// ---------------------------------------------------------------------
// 5) NUBE (Firebase) - envío directo por WiFi
// La red WiFi NO se escribe aquí: el usuario la configura desde la app
// (Mi dispositivo > WiFi del dispositivo) y se guarda cifrada en la EEPROM.
// Estos dos valores son identificadores PÚBLICOS del proyecto (los mismos de
// google-services.json); el acceso lo controlan las reglas de Firestore.
// ---------------------------------------------------------------------
#define ENABLE_WIFI_CLOUD 1
#define FIREBASE_API_KEY "AIzaSyDUPb3VLBfaYw26fFnvUYqjt2HwIju3pc4"
#define FIREBASE_PROJECT_ID "smartsenseiot-65139"

// Mensajes por el Monitor Serie (115200 baudios). Nunca se imprimen claves.
#define DEBUG_SERIAL 1
