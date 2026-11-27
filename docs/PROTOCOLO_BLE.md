# Protocolo seguro SmartSense (SSP v1)

Protocolo de comunicación entre la app Android (central BLE) y el dispositivo IoT
(Arduino UNO R4 WiFi). Implementaciones:

| Lado | Archivos |
|---|---|
| App (Kotlin) | `app/.../data/bluetooth/protocol/` (`SspCrypto`, `SspMessages`, `SecureChannel`, `SecureSession`) |
| Dispositivo falso para pruebas (Kotlin) | `app/src/test/.../fakes/SimulatedDevice.kt` |
| Arduino (C++) | `arduino/SmartSenseArduino/ss_crypto.*`, `ss_protocol.*`, `ss_device.*` |

Las tres implementaciones se prueban entre sí (ver "Pruebas" al final).

## 1. Servicio GATT

| Elemento | UUID | Propiedades | Uso |
|---|---|---|---|
| Servicio | `7b3e0001-7d5a-4f6b-9c2a-1a2b3c4d5e6f` | primario | Se anuncia para que la app lo encuentre |
| TX | `7b3e0002-7d5a-4f6b-9c2a-1a2b3c4d5e6f` | NOTIFY | Dispositivo → app |
| RX | `7b3e0003-7d5a-4f6b-9c2a-1a2b3c4d5e6f` | WRITE (con respuesta) | App → dispositivo |

Toda trama mide **20 bytes o menos**, así que cabe en el MTU mínimo de BLE (23 bytes) y
funciona con cualquier teléfono Android y con ArduinoBLE sin negociar MTU.

## 2. Emparejamiento (clave compartida)

1. El usuario define un **código de emparejamiento** (≥ 10 caracteres, letras y números).
   Se escribe en `config.h` del Arduino y en la app (Configuración > Seguridad del enlace).
2. Ambos derivan la clave de 32 bytes:
   `PSK = PBKDF2-HMAC-SHA256(código, "SmartSense-IoT-PSK-v1", 10 000 iteraciones)`.
3. La app guarda **solo la PSK**, cifrada con una clave del Android Keystore.
   El código nunca viaja por Bluetooth ni se guarda en texto plano.

## 2.1 Identidad del dispositivo

- `ID = HMAC(PSK, "SSID")[0..6]` en hexadecimal (12 caracteres): seudónimo, no expone la MAC.
- Nombre anunciado: `SmartSense-` + 4 primeros caracteres del ID en mayúscula (va en la respuesta de escaneo).
- La app calcula el mismo nombre desde el código y marca ese equipo como *"Tu dispositivo"*.
  El nombre solo ayuda a encontrarlo: la prueba de identidad es la autenticación mutua.
- Tras autenticarse, la app vincula el ID a la cuenta en `registro_dispositivos/{ID}` (un dueño por dispositivo).

## 3. Handshake (autenticación mutua)

```
App                                          Dispositivo
 | HELLO      A0 | 01 | nonceApp(16)       ->  |
 |                                             |  genera nonceDisp(8)
 | <- CHALLENGE  A1 | nonceDisp(8) | macDisp(8)  |
 | verifica macDisp                            |
 | PROOF      A2 | macApp(8)               ->  |
 |                                             |  verifica macApp
 | <- AUTH_OK    A3 | confirmación(8)          |
```

| Valor | Cálculo |
|---|---|
| macDisp | `HMAC(PSK, "SSD" ‖ nonceApp ‖ nonceDisp)[0..8]`: el dispositivo demuestra conocer la PSK |
| macApp | `HMAC(PSK, "SSA" ‖ nonceDisp ‖ nonceApp)[0..8]`: la app demuestra conocer la PSK |
| claves de sesión | `M = HMAC(PSK, "SSK" ‖ nonceApp ‖ nonceDisp)`; `Kenc = M[0..16]`, `Kmac = M[16..32]` |
| confirmación | `HMAC(Kmac, "SSOK")[0..8]`: ambos derivaron las mismas claves |

- Cada conexión genera **claves nuevas** (los nonces cambian); se borran de memoria al desconectar.
- `AUTH_FAIL` = `AF | motivo` (1 versión, 2 código incorrecto, 3 bloqueado, 4 no autenticado, 5 error).
- **Fuerza bruta**: tras 5 pruebas fallidas el dispositivo rechaza intentos durante 30 s.
- **Tiempo límite**: el Arduino desconecta a un central que no se autentica en 10 s.
- Antes de autenticarse, el dispositivo **ignora** cualquier comando.

## 4. Tramas cifradas

```
[tipo 1][contador 4][contenido cifrado 0..7][etiqueta 8]     (≤ 20 bytes)
```

| Propiedad | Mecanismo |
|---|---|
| Confidencialidad | AES-128-CTR. Bloque contador = `dirección ‖ tipo ‖ 0x00×10 ‖ contador(4)` |
| Integridad y autenticidad | `HMAC-SHA256(Kmac, dirección ‖ cabecera ‖ cifrado)` truncado a 8 bytes (encrypt-then-MAC) |
| Anti-repetición | El contador debe ser estrictamente mayor que el último aceptado (por dirección) |
| Anti-reflexión | Dirección `0x41` (app→disp.) o `0x44` (disp.→app) incluida en el MAC y en el bloque contador |
| Validación | Largo exacto por tipo; los valores fuera de rango se rechazan con `ACK BAD_VALUE` |

Orden al recibir: 1) verificar etiqueta en tiempo constante, 2) verificar contador, 3) descifrar, 4) validar contenido.
Una trama que falla cualquiera de los pasos se descarta y se cuenta como "trama rechazada".

## 5. Mensajes

Valores en big-endian. Temperatura en décimas de °C (`int16`, `0x7FFF` = no disponible);
humedad y luminosidad en % (`uint8`, `0xFF` = no disponible).

**Dispositivo → app**

| Tipo | Nombre | Contenido |
|---|---|---|
| `01` | SENSOR | temp(2) hum(1) luz(1) |
| `02` | STATE | actuadores(1: bit0 verde, bit1 rojo, bit2 buzzer) modo(1: 0 AUTO, 1 MANUAL, 2 PRUEBA) flags(1: bit0 falla sensor, bit1 datos en búfer, bit2 contingencia activada) |
| `03` | ACK | tipoComando(1) resultado(1: 0 OK, 1 inválido, 2 no permitido en el modo, 3 valor incorrecto) contadorComando(2) |
| `04` | LOG | antigüedad en s(2) temp(2) hum(1) luz(1) (medición tomada sin conexión) |
| `05` | LOG_END | cantidad(2) |
| `07` | PONG | secuencia(1) |

**App → dispositivo**

| Tipo | Nombre | Contenido | Respuesta |
|---|---|---|---|
| `10` | SET_MODE | modo(1) | ACK + STATE |
| `11` | SET_ACTUATORS | bits(1), solo en MANUAL | ACK + STATE |
| `12` | SET_CONFIG | advertencia(2) crítica(2) humedad(1) luz(1) habilitados(1) | ACK (+ STATE si cambió) |
| `13` | SYNC_REQUEST | (vacío) | ACK + LOG… + LOG_END + STATE |
| `14` | PING | secuencia(1) | PONG |
| `15` | TEST_ACTUATOR | actuador(1) segundos(1..10), solo en PRUEBA | ACK + STATE (y STATE al terminar) |
| `16` | IDENTIFY | segundos(1..10), en cualquier modo | ACK; el dispositivo emite un pitido y alterna los LED, luego restaura su estado |

## 6. Continuidad del servicio

| Situación | Comportamiento |
|---|---|
| Se pierde el enlace | La app reintenta con espera exponencial (1, 2, 4, 8, 15, 30 s; máx. 10 intentos). Desde el 3.er intento vuelve a buscar el servicio (por si el periférico cambió de dirección). |
| Enlace "zombie" | La app envía PING cada 15 s (o tras 6 s sin datos); sin respuesta en 20 s reinicia el enlace. |
| Comando sin confirmar | Si no llega ACK en 4 s se informa al usuario y se cuenta como fallido. |
| App desconectada en MANUAL/PRUEBA | El dispositivo vuelve solo a AUTO a los 10 s (contingencia) y lo informa (flag) al reconectar. |
| Prueba de actuador en curso | El temporizador vive en el dispositivo: el actuador se apaga aunque se corte la conexión. |
| Sin conexión app–dispositivo | El dispositivo guarda 1 medición por minuto (hasta 120) y la entrega con SYNC_REQUEST. |
| Sin internet | La app guarda las mediciones cifradas en el teléfono y las sube cuando vuelve la red. |
| Código de emparejamiento incorrecto | No se reintenta (para no provocar el bloqueo); se informa al usuario. |

## 7. Pruebas

- `app/src/test/...`: JUnit (Android Studio → *Run tests*). Vectores oficiales (FIPS-197, RFC 4231, RFC 7914),
  handshake, manipulación de cada byte, repetición, reflexión, tramas de sesiones antiguas, bloqueo,
  modos, contingencia, búfer offline, política de credenciales.
- `arduino/test/host_emulator.cpp`: compila el núcleo del firmware en el computador.
  `./host_emulator selftest` verifica los vectores oficiales en C++.
- La prueba de interoperabilidad ejecuta la sesión Kotlin de la app contra el firmware C++ compilado
  (handshake, sensores, comandos, contingencia, búfer y rechazo de código incorrecto).
