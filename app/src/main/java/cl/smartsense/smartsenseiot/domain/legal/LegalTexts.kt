package cl.smartsense.smartsenseiot.domain.legal

/**
 * Textos legales que se muestran en la app. Al cambiar los términos se sube
 * [TERMS_VERSION]; la versión aceptada queda registrada en el perfil del usuario.
 */
object LegalTexts {

    const val TERMS_VERSION = "2026-12"

    val TERMS_TITLE = "Términos de uso y privacidad"

    /** Cláusula breve que se acepta al crear la cuenta. */
    val CONSENT_CLAUSE =
        "Acepto los Términos de uso y la Política de privacidad, y autorizo que SmartSense IoT " +
            "guarde las mediciones de mi dispositivo en la nube para mostrármelas."

    val TERMS_SECTIONS: List<Pair<String, String>> = listOf(
        "1. Qué hace la app" to
            "SmartSense IoT es una app de LECTURA y control de tu dispositivo SmartSense. " +
            "La app recibe los datos que mide el dispositivo (temperatura, humedad y luz) por Bluetooth, " +
            "te los muestra y los guarda en tu cuenta. El dispositivo también puede enviar esas mediciones " +
            "a la nube por WiFi cuando tiene internet. La app no mide nada por sí misma.",
        "2. Datos que se tratan" to
            "Nombre y correo (para tu cuenta), las mediciones del dispositivo con su fecha y hora, " +
            "el estado de los LED y del buzzer, y tus umbrales. No se recopila tu ubicación, " +
            "contactos ni otros datos del teléfono. La contraseña WiFi que entregas al dispositivo " +
            "viaja cifrada y solo queda guardada, cifrada, dentro del dispositivo.",
        "3. Para qué se usan" to
            "Solo para mostrarte el estado actual y el historial de tu dispositivo, aplicar tus reglas " +
            "automáticas y avisarte cuando se alcanza el nivel crítico. No se venden ni se ceden a terceros " +
            "y no se usan con fines publicitarios.",
        "4. Dónde se guardan" to
            "En Google Firebase (Authentication y Cloud Firestore), con conexión cifrada (TLS). " +
            "Solo tu cuenta, con el correo verificado, puede leer los datos de tu dispositivo. " +
            "En el teléfono, los datos pendientes de subir y el código de la caja se guardan cifrados.",
        "5. Cuánto tiempo" to
            "Mientras tu cuenta exista. Puedes borrar tu cuenta y todos sus datos desde " +
            "Configuración > Cuenta > Eliminar cuenta; el borrado es inmediato y definitivo.",
        "6. Tus derechos" to
            "Puedes acceder a tus datos (Historial > Exportar CSV), corregirlos, oponerte a su uso " +
            "y eliminarlos, conforme a la Ley N° 19.628 sobre protección de la vida privada y a la " +
            "Ley N° 21.719 que la moderniza.",
        "7. Uso responsable" to
            "El dispositivo es un sistema de monitoreo ambiental de apoyo. No reemplaza alarmas " +
            "certificadas de incendio, gas o humo. Mantén el código de la caja en un lugar seguro: " +
            "quien lo tenga puede vincular el dispositivo si tú lo desvinculas.",
        "8. Cambios" to
            "Si estos términos cambian, la app te pedirá aceptarlos de nuevo."
    )

    /** Aviso de la sección "Acerca de": la app es de lectura de datos. */
    val DATA_READING_NOTICE =
        "Esta app recibe y muestra los datos que mide tu dispositivo SmartSense. " +
            "Cerca del dispositivo los lee por Bluetooth cifrado; lejos de él, muestra lo último " +
            "que el dispositivo subió a la nube por WiFi."
}
