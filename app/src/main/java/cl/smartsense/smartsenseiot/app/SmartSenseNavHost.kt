package cl.smartsense.smartsenseiot.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cl.smartsense.smartsenseiot.feature.auth.AuthViewModel
import cl.smartsense.smartsenseiot.feature.dashboard.AboutScreen
import cl.smartsense.smartsenseiot.feature.auth.LoginScreen
import cl.smartsense.smartsenseiot.feature.auth.RegisterScreen
import cl.smartsense.smartsenseiot.feature.auth.RegisterViewModel
import cl.smartsense.smartsenseiot.feature.dashboard.ConnectionsScreen
import cl.smartsense.smartsenseiot.feature.dashboard.DashboardScreen
import cl.smartsense.smartsenseiot.feature.dashboard.HistoryScreen
import cl.smartsense.smartsenseiot.feature.dashboard.IoTViewModel
import cl.smartsense.smartsenseiot.feature.dashboard.ManualModeScreen
import cl.smartsense.smartsenseiot.feature.dashboard.SettingsScreen
import cl.smartsense.smartsenseiot.feature.dashboard.TestModeScreen
import kotlinx.coroutines.launch

/** Pantallas que exigen sesión iniciada (control de acceso). */
private val PROTECTED_ROUTES = setOf(
    AppDestination.Dashboard.route,
    AppDestination.History.route,
    AppDestination.Connections.route,
    AppDestination.Settings.route,
    AppDestination.Manual.route,
    AppDestination.Test.route,
    AppDestination.About.route
)

@Composable
fun SmartSenseNavHost() {
    val navController = rememberNavController()

    val authViewModel: AuthViewModel = viewModel()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val iotViewModel: IoTViewModel = viewModel()
    val userMessage by iotViewModel.userMessage.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val drawerAvailable = authState.isLoggedIn && currentRoute in PROTECTED_ROUTES

    // Mensajes del sistema (resultado de comandos, contingencias, errores).
    LaunchedEffect(userMessage) {
        val message = userMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        iotViewModel.dismissUserMessage()
    }

    // Control de acceso: al iniciar o cerrar sesión se navega y se activa/desactiva el servicio.
    LaunchedEffect(authState.isLoggedIn) {
        if (authState.isLoggedIn) {
            iotViewModel.onUserLoggedIn()
            if (currentRoute == null || currentRoute !in PROTECTED_ROUTES) {
                navController.navigate(AppDestination.Dashboard.route) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else if (currentRoute in PROTECTED_ROUTES) {
            navController.navigate(AppDestination.Login.route) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    fun logout() {
        scope.launch { drawerState.close() }
        iotViewModel.onLogout()
        authViewModel.logout()
    }

    fun navigateFromDrawer(route: String) {
        scope.launch {
            drawerState.close()
            if (currentRoute != route) {
                navController.navigate(route) {
                    popUpTo(AppDestination.Dashboard.route)
                    launchSingleTop = true
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerAvailable,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    text = "SmartSense IoT",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)
                )
                Text(
                    text = authState.userName?.let { "Hola, $it" } ?: "Monitoreo ambiental",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                )
                HorizontalDivider()

                DrawerItem("Inicio", Icons.Default.Home, AppDestination.Dashboard, currentRoute, ::navigateFromDrawer)
                DrawerItem("Historial", Icons.Default.History, AppDestination.History, currentRoute, ::navigateFromDrawer)
                DrawerItem("Mi dispositivo", Icons.Default.Bluetooth, AppDestination.Connections, currentRoute, ::navigateFromDrawer)
                DrawerItem("Control manual", Icons.Default.Tune, AppDestination.Manual, currentRoute, ::navigateFromDrawer)
                DrawerItem("Pruebas y diagnóstico", Icons.Default.Science, AppDestination.Test, currentRoute, ::navigateFromDrawer)
                DrawerItem("Configuración", Icons.Default.Settings, AppDestination.Settings, currentRoute, ::navigateFromDrawer)
                DrawerItem("Acerca de", Icons.Default.Info, AppDestination.About, currentRoute, ::navigateFromDrawer)

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                NavigationDrawerItem(
                    label = { Text("Cerrar sesión") },
                    selected = false,
                    onClick = ::logout,
                    icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) }
                )
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            SmartSenseGraph(
                navController = navController,
                userName = authState.userName,
                authViewModel = authViewModel,
                iotViewModel = iotViewModel,
                onMenuClick = { scope.launch { drawerState.open() } },
                onLogout = ::logout
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            )
        }
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    destination: AppDestination,
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = currentRoute == destination.route,
        onClick = { onNavigate(destination.route) },
        icon = { Icon(icon, contentDescription = null) }
    )
}

@Composable
private fun SmartSenseGraph(
    navController: NavHostController,
    userName: String?,
    authViewModel: AuthViewModel,
    iotViewModel: IoTViewModel,
    onMenuClick: () -> Unit,
    onLogout: () -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = AppDestination.Login.route,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None }
    ) {
        composable(AppDestination.Login.route) {
            LoginScreen(
                authViewModel = authViewModel,
                onRegisterClick = { navController.navigate(AppDestination.Register.route) }
            )
        }

        composable(AppDestination.Register.route) {
            val registerViewModel: RegisterViewModel = viewModel()
            val registerState by registerViewModel.uiState.collectAsStateWithLifecycle()

            RegisterScreen(
                onBackClick = { navController.popBackStack() },
                onLoginClick = { navController.popBackStack() },
                registerViewModel = registerViewModel
            )

            LaunchedEffect(registerState.isRegistered) {
                // La cuenta queda sin sesión hasta verificar el correo: se vuelve al login con el aviso.
                if (registerState.isRegistered) {
                    authViewModel.onRegistered(registerState.email.trim())
                    navController.popBackStack(AppDestination.Login.route, inclusive = false)
                }
            }
        }

        composable(AppDestination.Dashboard.route) {
            DashboardScreen(
                userName = userName,
                onMenuClick = onMenuClick,
                iotViewModel = iotViewModel,
                onManualClick = { navController.navigate(AppDestination.Manual.route) { launchSingleTop = true } },
                onTestClick = { navController.navigate(AppDestination.Test.route) { launchSingleTop = true } },
                onSettingsClick = { navController.navigate(AppDestination.Settings.route) { launchSingleTop = true } },
                onConnectionsClick = { navController.navigate(AppDestination.Connections.route) { launchSingleTop = true } },
                onHistoryClick = { navController.navigate(AppDestination.History.route) { launchSingleTop = true } },
                onAboutClick = { navController.navigate(AppDestination.About.route) { launchSingleTop = true } }
            )
        }

        val toConnections = { navController.navigate(AppDestination.Connections.route) { launchSingleTop = true } }

        composable(AppDestination.Connections.route) {
            ConnectionsScreen(onBackClick = { navController.popBackStack() }, iotViewModel = iotViewModel)
        }

        composable(AppDestination.Manual.route) {
            ManualModeScreen(
                onBackClick = { navController.popBackStack() },
                onConnectionsClick = toConnections,
                iotViewModel = iotViewModel
            )
        }

        composable(AppDestination.Test.route) {
            TestModeScreen(
                onBackClick = { navController.popBackStack() },
                onConnectionsClick = toConnections,
                iotViewModel = iotViewModel
            )
        }

        composable(AppDestination.Settings.route) {
            SettingsScreen(
                onBackClick = { navController.popBackStack() },
                onAboutClick = { navController.navigate(AppDestination.About.route) { launchSingleTop = true } },
                onLogout = onLogout,
                iotViewModel = iotViewModel,
                authViewModel = authViewModel
            )
        }

        composable(AppDestination.History.route) {
            HistoryScreen(onBackClick = { navController.popBackStack() }, iotViewModel = iotViewModel)
        }

        composable(AppDestination.About.route) {
            AboutScreen(onBackClick = { navController.popBackStack() })
        }
    }
}
