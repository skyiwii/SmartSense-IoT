# SmartSense IoT — Registro de pruebas

## 1. Objetivo

Registrar la verificación funcional de la versión estable del prototipo SmartSense IoT, compuesto por dos aplicaciones Android que se comunican mediante Bluetooth Low Energy (BLE).

## 2. Entorno de pruebas

- **Dispositivo Controlador:** teléfono Android con la aplicación en el rol Controlador.
- **Dispositivo Simulador:** teléfono Android con la aplicación en el rol Simulador IoT.
- **Comunicación:** Bluetooth Low Energy (BLE).
- **Persistencia:** Firebase/Firestore, para las funciones de configuración e historial implementadas.

## 3. Pruebas funcionales

| ID | Prueba | Resultado |
|---|---|---|
| PF-01 | Establecimiento de comunicación BLE entre los dos teléfonos. | Verificado en la validación final. |
| PF-02 | Recepción de mediciones de los sensores simulados en el Controlador. | Verificado en la validación final. |
| PF-03 | Envío de comandos para controlar los actuadores simulados. | Verificado en la validación final. |
| PF-04 | Funcionamiento del modo automático según las reglas configuradas. | Verificado en la validación final. |
| PF-05 | Comportamiento de la aplicación ante la desconexión BLE. | Verificado en la validación final. |

## 4. Incidencias y correcciones

Durante el desarrollo se detectó un problema relacionado con el envío de notificaciones BLE cuando el dispositivo remoto se desconectaba. El problema podía provocar una excepción y cerrar inesperadamente la aplicación Simulador.

Se modificó el manejo de las notificaciones para tolerar errores de envío y retirar las suscripciones que dejan de funcionar. Posteriormente, se verificó el funcionamiento de la versión corregida.

## 5. Estado final

En la validación final, el prototipo funcionó correctamente en los dos teléfonos utilizados. Las funcionalidades principales indicadas en este registro fueron verificadas.

No se conservó un registro detallado de todas las pruebas realizadas durante las etapas anteriores del desarrollo. Por ello, este documento describe la validación final conocida y no pretende reconstruir resultados históricos que no quedaron registrados.

Las pruebas exhaustivas de rendimiento, seguridad y compatibilidad con hardware IoT físico no se consideran acreditadas por esta validación.

## 6. Conclusión

La versión actual se considera estable para continuar el desarrollo del prototipo. Se recomienda conservar esta versión en el repositorio Git y registrar las futuras pruebas junto con los cambios que se incorporen.
