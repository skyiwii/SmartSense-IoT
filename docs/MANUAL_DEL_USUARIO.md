# SmartSense IoT – Guía de inicio rápido

*Monitor de temperatura, humedad y luz para tu hogar u oficina.*

---

## Contenido de la caja

* 1 dispositivo SmartSense (con sensor de temperatura y humedad, sensor de luz, luz verde, luz roja y alarma sonora).
* 1 cable USB-C.
* 1 tarjeta con tu **código de dispositivo** (por ejemplo `SSIOT-K7Q9-XM4P-2026`).

> **Guarda la tarjeta del código.** Es la llave de tu dispositivo: sin ella nadie puede conectarse,
> y la necesitarás si cambias de teléfono. No la publiques ni la compartas.

## Lo que necesitas

* Un teléfono Android 7.0 o superior con Bluetooth.
* Un cargador USB de 5 V y al menos 1 A.
* Opcional, pero recomendado: una red WiFi de **2,4 GHz** con internet (para ver tus datos desde lejos).

---

## Paso 1. Ubica y enchufa el dispositivo

1. Colócalo en el lugar que quieres vigilar, a la altura de una mesa, lejos del sol directo, de estufas
   y de la cocina (evitan mediciones falsas).
2. Déjalo a menos de 10 metros del lugar donde usarás el teléfono y lejos de objetos metálicos grandes.
3. Conéctalo al cargador. Se encenderá la **luz verde** si todo está en orden.

## Paso 2. Descarga la app y crea tu cuenta

1. Instala **SmartSense IoT**.
2. Toca **Crea tu cuenta**, escribe tu nombre, tu correo y una contraseña de al menos 8 caracteres
   (con mayúsculas, minúsculas y números).
3. Lee y acepta los **Términos de uso y la Política de privacidad**.
4. Abre el correo que te enviamos (revisa también *Spam*) y toca el enlace de verificación.
5. Vuelve a la app e inicia sesión. Verás **"Bienvenido, [tu nombre]"**.

## Paso 3. Vincula tu dispositivo

1. En el inicio, toca **Configura tu dispositivo** (o *Mi dispositivo* en el menú).
2. Escribe el **código de la tarjeta**, tal como aparece, y toca **Guardar código**.
3. Toca **Buscar** y acepta los permisos de Bluetooth.
4. Elige el que dice **Tu dispositivo**. La app comprueba con el código que es el tuyo.
5. ¿Tienes dudas de cuál es? Toca **Hacer parpadear y sonar**: tu dispositivo parpadeará y sonará 5 segundos.

Un dispositivo solo puede estar vinculado a **una cuenta**. Si ya pertenece a otra persona, esta debe
desvincularlo primero (*Configuración → Desvincular este dispositivo*).

## Paso 4. Conéctalo a tu WiFi (recomendado)

1. Con el dispositivo conectado, ve a *Mi dispositivo → WiFi del dispositivo*.
2. Escribe el nombre de tu red y su contraseña y toca **Enviar al dispositivo**.
3. Listo: cuando te alejes, el dispositivo enviará sus mediciones a la nube cada 5 minutos.
   En la app verás *"Dispositivo enviando datos por WiFi"*.

La contraseña de tu WiFi viaja cifrada y queda guardada solo dentro del dispositivo.

---

## Cómo leer las luces

| Lo que ves o escuchas | Qué significa | Qué hacer |
|---|---|---|
| Luz **verde** | Todo en orden | Nada |
| Luz **roja** | Atención: hace calor, hay mucha humedad o poca luz | Ventila, revisa el lugar |
| Luz roja **y alarma** | Temperatura crítica | Revisa de inmediato la causa del calor |
| Parpadeo con pitido corto | Alguien tocó *Identificar* en la app | Nada |

Los límites de fábrica son: atención desde 30 °C o 70 % de humedad o menos de 20 % de luz;
crítico desde 35 °C. Puedes cambiarlos en **Configuración → Reglas automáticas**.

## Usar la app

* **Inicio**: estado general, temperatura, humedad y luz. Si estás cerca, los datos son en vivo por
  Bluetooth; si estás lejos, verás la última lectura en la nube y hace cuánto llegó.
* **Historial**: elige 24 horas, 7 días, 30 días o tus propias fechas; cambia entre temperatura,
  humedad y luz; mira mínimos, máximos y promedio, y **exporta un archivo CSV** (se abre en Excel).
* **Control manual**: enciende o apaga las luces y la alarma a tu gusto.
* **Pruebas y diagnóstico**: prueba cada luz y la alarma, o **simula una temperatura** para ver cómo
  reacciona el dispositivo (lo simulado no se guarda).
* **Configuración**: tema claro u oscuro, grados Celsius o Fahrenheit, avisos en el teléfono,
  conexión automática, nombre del dispositivo (por ejemplo, *Dormitorio*) y tu cuenta.

La app **recibe y muestra** los datos que mide tu dispositivo; no mide nada por sí misma.

---

## Si algo no funciona

| Problema | Solución |
|---|---|
| No aparece mi dispositivo al buscar | Acércate a menos de 3 m, revisa que esté enchufado y que el Bluetooth del teléfono esté activo. Si nadie está conectado, el dispositivo puede estar enviando datos por WiFi unos segundos: espera 30 s y busca otra vez |
| "El código no es correcto" | Escríbelo tal como está en la tarjeta (mayúsculas, guiones) |
| "Este dispositivo pertenece a otra cuenta" | El dueño anterior debe desvincularlo desde su app |
| Se desconecta solo | La app reintenta sola; no necesitas hacer nada. Si te alejas, sigue en la nube por WiFi |
| No llegan datos a la nube | Revisa que la red sea de 2,4 GHz y tenga internet; vuelve a enviar la red desde *Mi dispositivo* |
| No me llega el correo de verificación | Revisa *Spam* o toca **Reenviar** en la pantalla de inicio de sesión |
| Valores raros o "no logra leer un sensor" | Desenchufa 10 segundos y vuelve a enchufar. Si sigue, contacta a soporte |
| Cambié de teléfono | Instala la app, inicia sesión con tu misma cuenta e ingresa el código de la tarjeta |

## Regalar o vender el dispositivo

1. *Configuración → Mi dispositivo → Desvincular este dispositivo*.
2. *Mi dispositivo → WiFi del dispositivo → Olvidar red*.
3. Entrega la tarjeta del código junto con el dispositivo.

## Tus datos y tu privacidad

* Solo tú puedes ver los datos de tu dispositivo.
* Se guardan tu nombre, tu correo y las mediciones con su fecha y hora. No se usa tu ubicación ni
  tus contactos, y no se comparten con terceros.
* Puedes **exportar** tus datos (Historial → descargar) y **eliminar tu cuenta y todos tus datos**
  (Configuración → Cuenta → Eliminar mi cuenta).

## Seguridad y cuidados

* Uso solo en interiores y en lugares secos. No lo mojes ni lo cubras.
* No reemplaza alarmas certificadas de incendio, gas o humo.
* Usa un cargador de buena calidad de 5 V.
* Fuera del alcance de niños pequeños (tiene piezas pequeñas).

## Datos técnicos

| | |
|---|---|
| Temperatura | 0 a 50 °C (precisión ±2 °C) |
| Humedad | 20 a 90 % (precisión ±5 %) |
| Luz | 0 a 100 % (relativa) |
| Conexión | Bluetooth LE cifrado · WiFi 2,4 GHz |
| Alimentación | USB-C 5 V, 1 A |
| Envío a la nube | Cada 5 minutos (guarda hasta 4 horas sin internet) |
