
package cl.smartsense.smartsenseiot.app

sealed class AppDestination(val route: String) {

    data object Login : AppDestination("login")

    data object Register : AppDestination("register")

    data object Dashboard : AppDestination("dashboard")

    data object History : AppDestination("history")

    data object Devices : AppDestination("devices")

    data object Connections : AppDestination("connections")

    data object Settings : AppDestination("settings")

    data object Manual : AppDestination("manual")

    data object Test : AppDestination("test")



    data object Simulator : AppDestination("simulator")

}


