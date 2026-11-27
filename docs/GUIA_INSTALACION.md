# Guía de instalación y prueba (desde cero, en otro PC)

Flujo completo:

**Descargar repo → Instalar → Crear cuenta y verificar correo → Cargar el Arduino →
Vincular y conectar por Bluetooth → Ver los datos en Firebase → Probar con el circuito real**

Tiempo estimado: 45–60 minutos la primera vez.

---

## 0. Antes de empezar (lo hace quien administra el repositorio y Firebase)

Estos pasos se hacen una sola vez.

1. **Subir el código a GitHub** desde la carpeta del proyecto:
   ```bash
   git add -A
   git commit -m "SmartSense IoT v2: BLE seguro, Arduino, verificación de correo"
   git push origin main
   ```
   Si el repositorio es privado: GitHub → *Settings > Collaborators* → invitar al compañero.

2. **Firebase** (consola en https://console.firebase.google.com, proyecto `smartsenseiot-65139`):
   - *Authentication > Sign-in method*: activar **Correo electrónico/contraseña**.
   - *Authentication > Templates*: elegir **español** como idioma de las plantillas
     (correo de verificación y de restablecimiento de contraseña).
   - *Authentication > Settings*: activar **Email enumeration protection** (recomendado).
   - *Firestore Database > Reglas*: pegar el contenido de `firestore.rules` y **Publicar**.
   - Para que el compañero vea los datos: *Configuración del proyecto > Usuarios y permisos* →
     agregar su correo con rol **Lector** (o Editor).

> El archivo `app/google-services.json` ya viene en el repositorio: la app de cualquier PC
> se conecta al mismo proyecto Firebase sin configurar nada más.

---

## 1. Requisitos

| Necesitas | Detalle |
|---|---|
| PC | Windows 10/11, macOS o Linux, 8 GB de RAM o más |
| Git | https://git-scm.com (o descargar el ZIP desde GitHub) |
| Android Studio | Versión estable más reciente: https://developer.android.com/studio |
| Teléfono Android | Android 7.0 o superior con Bluetooth LE y cable USB de datos |
| Arduino IDE 2 | https://www.arduino.cc/en/software |
| Arduino UNO R4 WiFi | Con cable USB-C |

> El emulador de Android **no** sirve: no tiene Bluetooth real. Usa un teléfono físico.

---

## 2. Descargar el repositorio

```bash
git clone https://github.com/skyiwii/SmartSense-IoT.git
```

O en GitHub: **Code > Download ZIP** y descomprimir.

---

## 3. Instalar la app en el teléfono

1. Android Studio → **Open** → seleccionar la carpeta `SmartSense-IoT`.
2. Esperar a que termine **Gradle Sync**: la primera vez descarga dependencias (varios minutos).
   Si pregunta por el JDK, aceptar el que trae Android Studio.
3. En el teléfono, activar **Opciones de desarrollador** (Ajustes > Acerca del teléfono >
   tocar 7 veces "Número de compilación") y luego **Depuración por USB**.
4. Conectar el teléfono por USB y aceptar el aviso de depuración.
5. En Android Studio, elegir el teléfono arriba y presionar **Run ▶**.

Comprobación opcional: clic derecho en `app/src/test` → **Run 'Tests in test'**: deben pasar todas.

---

## 4. Crear la cuenta y verificar el correo

1. En la app: **Regístrate** → nombre, correo real y contraseña
   (8 caracteres o más, con mayúsculas, minúsculas y números).
2. La app avisa: *"Te enviamos un correo de verificación"*. La cuenta todavía **no** puede entrar.
3. Abrir el correo (revisar también **Spam**) y tocar el enlace de verificación.
4. Volver a la app e **Iniciar sesión**.

| Situación | Qué hacer |
|---|---|
| "Debes verificar tu correo" | Abrir el enlace; si no llegó, tocar **Reenviar correo de verificación** |
| Olvidaste la contraseña | Escribir el correo y tocar **¿Olvidaste tu contraseña?** |
| 5 intentos fallidos | Esperar 30 segundos |

> Las cuentas creadas con la versión anterior también deben verificar su correo
> (iniciar sesión → **Reenviar correo de verificación**).

---

## 5. Preparar y cargar el Arduino (todavía sin circuito)

1. Arduino IDE → **Gestor de placas** → instalar **Arduino UNO R4 Boards**.
2. **Gestor de bibliotecas** → instalar **ArduinoBLE**.
3. (Recomendado) **Herramientas > Firmware Updater**: actualizar el módulo WiFi/BLE del UNO R4.
4. Abrir `arduino/SmartSenseArduino/SmartSenseArduino.ino`.
5. En la pestaña `config.h`:
   ```c
   #define PAIRING_CODE "Laboratorio2026"   // inventa uno: ≥10 caracteres, letras y números
   #define SENSOR_MODE 0                     // 0 = sensores simulados (sin circuito)
   ```
6. Elegir la placa **Arduino UNO R4 WiFi** y el puerto → **Subir**.
7. Abrir el **Monitor Serie** a **115200** baudios. Debe aparecer:
   ```
   Derivando clave de emparejamiento (PBKDF2)...
   Nombre BLE (etiqueta del producto): SmartSense-3F9A
   ID del dispositivo: 3f9a...
   SmartSense listo: anunciando servicio BLE
   ```
   Anota el nombre `SmartSense-XXXX`: es la "etiqueta" de tu dispositivo.

> Si el LED de la placa parpadea rápido y el monitor dice *"ERROR: define PAIRING_CODE"*,
> el código está vacío o es demasiado débil.

---

## 6. Vincular y conectar por Bluetooth

1. App → menú → **Configuración** → *Seguridad del enlace* → escribir **el mismo código**
   que `PAIRING_CODE` → **Guardar código**.
2. Menú → **Conexiones**. La tarjeta muestra *"Tu dispositivo: SmartSense-XXXX"*:
   debe coincidir con el nombre del Monitor Serie.
3. **Buscar** → aparece el dispositivo marcado como *"Tu dispositivo"* → seleccionarlo →
   **Conectar** → *Autenticando...* → **Conectado (cifrado)**.
4. Tocar **Identificar**: los LED parpadean y suena el buzzer (ver §8). Con eso se confirma
   físicamente que es el dispositivo correcto.
5. El LED integrado del Arduino queda encendido mientras el enlace está autenticado.

| Mensaje | Causa |
|---|---|
| "El dispositivo no conoce el código de emparejamiento" | Código distinto en la app y en `config.h` |
| "Dispositivo bloqueado temporalmente" | 5 intentos con código incorrecto: esperar 30 s |
| "Este dispositivo pertenece a otra cuenta" | Otro usuario lo vinculó: debe tocar **Desvincular dispositivo** en su app |

---

## 7. Ver los datos en Firebase

Consola de Firebase → **Firestore Database → Datos**:

```
usuarios/{tu UID}/
├── configuracion/umbrales                 umbrales del modo AUTO
└── dispositivos/{ID del dispositivo}/
    ├── mediciones/actual                  se actualiza cada 30 s
    ├── historial/{marca de tiempo}        1 medición cada 5 min
    └── actuadores/actual                  estado y modo, al cambiar
registro_dispositivos/{ID}                 dueño del dispositivo
```

Tu UID se ve en *Authentication > Users*. El ID del dispositivo es el que muestra el Monitor Serie.

---

## 8. Probar con el circuito real

1. Armar el circuito según `arduino/README.md` (tabla de conexiones).
2. En `config.h` cambiar `SENSOR_MODE` a `1` (DHT22 + LDR) o `2` (TMP36/LM35 + LDR) y volver a subir.
3. Recorrer esta lista y anotar el resultado:

| # | Prueba | Resultado esperado |
|---|---|---|
| 1 | Tapar el LDR | Baja la luminosidad; en AUTO se enciende el LED rojo |
| 2 | Calentar el sensor (con los dedos) por sobre el umbral de advertencia | LED rojo; sobre el umbral crítico también suena el buzzer |
| 3 | Modo MANUAL → encender cada actuador | Responde el LED/buzzer correspondiente |
| 4 | Modo PRUEBA → probar el buzzer | Suena 3 s y se apaga solo |
| 5 | Configuración → cambiar umbrales | El modo AUTO reacciona con los nuevos valores |
| 6 | Apagar el Bluetooth del teléfono estando en MANUAL | A los 10 s el Arduino vuelve a AUTO |
| 7 | Volver a encender el Bluetooth | La app reconecta sola y avisa la contingencia |
| 8 | Dejar el Arduino 3 minutos sin la app y reconectar | La app avisa "Se recuperaron N mediciones" |
| 9 | Modo avión con el enlace activo y luego desactivarlo | Las mediciones pendientes se suben a Firebase |
| 10 | Conexiones → *Estabilidad del enlace* a 1, 5 y 10 metros | Anotar RTT y % de comandos confirmados |

---

## 9. Problemas frecuentes

| Problema | Solución |
|---|---|
| No aparece el dispositivo al buscar | Arduino encendido y "SmartSense listo" en el monitor; en Android 11 o anterior, activar la **ubicación** del teléfono |
| Se conecta y se desconecta enseguida | Revisar que el código sea idéntico (mayúsculas incluidas) |
| `BLE.begin()` falla | Actualizar el firmware del módulo con *Firmware Updater* |
| Gradle Sync falla | *File > Invalidate Caches > Restart*; revisar la conexión a internet |
| No llega el correo de verificación | Revisar Spam; esperar 1 minuto y usar **Reenviar** |
| "Permission denied" en Firebase | Publicar `firestore.rules` y usar una cuenta con correo verificado |
| No hay datos en `historial` | Es normal los primeros 5 minutos; `mediciones/actual` aparece a los 30 s |
