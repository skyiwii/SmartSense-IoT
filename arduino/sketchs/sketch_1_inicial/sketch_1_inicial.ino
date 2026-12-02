
#include <DHT.h>

#define DHTPIN 2
#define DHTTYPE DHT22

const int LED_ROJO = 9;
const int LED_VERDE = 8;
const int BUZZER = 3;
const int LDR = A0;

DHT sensor(DHTPIN, DHTTYPE);

float temperaturaManual = 0;
bool modoManual = false;

void setup() {

  pinMode(LED_ROJO, OUTPUT);
  pinMode(LED_VERDE, OUTPUT);
  pinMode(BUZZER, OUTPUT);

  Serial.begin(9600);

  sensor.begin();

  Serial.println("=== SMARTSENSE IOT ===");
  Serial.println("Escribe una temperatura para probar manualmente.");
  Serial.println("Ejemplo: 25 o 35");
}

void loop() {

  // Comprobar entrada Serial
  if (Serial.available() > 0) {

    temperaturaManual = Serial.parseFloat();

    while (Serial.available() > 0) {
      Serial.read();
    }

    modoManual = true;

    Serial.print("Temperatura manual: ");
    Serial.print(temperaturaManual);
    Serial.println(" °C");
  }

  // Lectura de sensores
  float temperatura = sensor.readTemperature();
  float humedad = sensor.readHumidity();

  int luminosidad = analogRead(LDR);

  Serial.println("-------------------------");

  // Seleccionar temperatura
  if (modoManual) {

    temperatura = temperaturaManual;
    Serial.println("Modo: MANUAL");

  } else if (!isnan(temperatura) && !isnan(humedad)
             && temperatura >= -40 && temperatura <= 80
             && humedad >= 0 && humedad <= 100) {

    Serial.println("Modo: AUTOMATICO");

    Serial.print("Humedad: ");
    Serial.print(humedad);
    Serial.println(" %");

  } else {

    Serial.println("DHT22: ERROR DE LECTURA");
    Serial.println("Ingresa una temperatura por Serial.");
    Serial.println("Los actuadores conservan su ultimo estado.");
  }

  // Control de temperatura
  if (modoManual || !isnan(temperatura)) {

    Serial.print("Temperatura: ");
    Serial.print(temperatura);
    Serial.println(" °C");

    if (temperatura <= 30) {

      digitalWrite(LED_VERDE, HIGH);
      digitalWrite(LED_ROJO, LOW);
      noTone(BUZZER);

      Serial.println("Temperatura normal");

    } else {

      digitalWrite(LED_VERDE, LOW);
      digitalWrite(LED_ROJO, HIGH);
      tone(BUZZER, 1000);

      Serial.println("ALERTA: Temperatura alta");
    }
  }

  // Luminosidad
  Serial.print("Luminosidad: ");
  Serial.print(luminosidad);
  Serial.println(" / 1023");

  if (luminosidad > 700) {
    Serial.println("Ambiente oscuro");
  }
  else if (luminosidad > 300) {
    Serial.println("Luminosidad media");
  }
  else {
    Serial.println("Ambiente iluminado");
  }

  Serial.println("-------------------------");

  delay(2500);
}
