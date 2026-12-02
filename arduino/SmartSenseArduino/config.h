// =====================================================================
// SmartSense IoT - Configuración del dispositivo (Arduino UNO R4 WiFi)
// Edita SOLO este archivo para adaptar el sketch a tu circuito.
// =====================================================================
#pragma once

// ---------------------------------------------------------------------
// 1) CÓDIGO DE EMPAREJAMIENTO (obligatorio)
// Debe ser EXACTAMENTE el mismo que ingreses en la app
// (Configuración > Seguridad del enlace). Mínimo 10 caracteres,
// combinando letras y números. No hay código por defecto: el sketch
// no inicia Bluetooth hasta que lo definas (ISO/IEC 27001 A.5.17).
// No subas este archivo con tu código real a un repositorio público.
// ---------------------------------------------------------------------
#define PAIRING_CODE "CODIGO-DE-EMPAREJAMIENTO-PARA-ARDUINO"

// ---------------------------------------------------------------------
// 2) SENSORES
//   0 = valores simulados (para probar sin circuito)
//   1 = DHT22 (temperatura + humedad) + LDR
//   2 = TMP36/LM35 analógico (solo temperatura) + LDR
// ---------------------------------------------------------------------
#define SENSOR_MODE 1

#define PIN_LDR A0          // divisor de tensión LDR + resistencia 10 kΩ
#define PIN_TEMP_ANALOG A1  // TMP36 / LM35 (SENSOR_MODE 2)
#define PIN_DHT 2           // DHT22 (SENSOR_MODE 1)
#define LDR_INVERTED 0      // 1 si tu divisor entrega más voltaje con menos luz

// ---------------------------------------------------------------------
// 3) ACTUADORES
// ---------------------------------------------------------------------
#define PIN_LED_GREEN 8
#define PIN_LED_RED 9
#define PIN_BUZZER 3       // buzzer activo (HIGH = suena)

// ---------------------------------------------------------------------
// 4) TIEMPOS (ahorro de energía)
// ---------------------------------------------------------------------
#define SENSOR_READ_INTERVAL_MS 2000UL   // lectura de sensores
#define HEARTBEAT_INTERVAL_MS 10000UL    // notificación aunque no cambien los valores
#define AUTH_TIMEOUT_MS 10000UL          // tiempo máximo para autenticarse tras conectar

// El nombre Bluetooth se genera solo a partir del código: "SmartSense-XXXX".
// Se muestra en el Monitor Serie al encender; anótalo en la etiqueta del dispositivo.

// Mensajes por el Monitor Serie (115200 baudios). Nunca se imprimen claves.
#define DEBUG_SERIAL 1
