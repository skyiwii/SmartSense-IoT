package cl.smartsense.smartsenseiot.app

import android.annotation.SuppressLint
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cl.smartsense.smartsenseiot.feature.auth.AuthViewModel
import cl.smartsense.smartsenseiot.feature.auth.LoginScreen
import cl.smartsense.smartsenseiot.feature.auth.RegisterScreen
import cl.smartsense.smartsenseiot.feature.auth.RegisterViewModel
import cl.smartsense.smartsenseiot.feature.dashboard.DashboardScreen
import cl.smartsense.smartsenseiot.feature.dashboard.IoTViewModel
import cl.smartsense.smartsenseiot.feature.dashboard.ManualModeScreen
import cl.smartsense.smartsenseiot.feature.dashboard.SettingsScreen
import cl.smartsense.smartsenseiot.feature.dashboard.TestModeScreen
import cl.smartsense.smartsenseiot.feature.dashboard.ConnectionsScreen
import cl.smartsense.smartsenseiot.feature.dashboard.HistoryScreen
import kotlinx.coroutines.launch
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import cl.smartsense.smartsenseiot.feature.simulator.SimulatorScreen


@SuppressLint("ComposableDestinationInComposeScope")
@Composable
fun SmartSenseNavHost() {
    val navController = rememberNavController()

    val authViewModel: AuthViewModel = viewModel()
    val authState by authViewModel.uiState.collectAsState()
    val iotViewModel: IoTViewModel = viewModel()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val drawerAvailable = currentRoute != AppDestination.Login.route &&
            currentRoute != AppDestination.Register.route

    fun navigateFromDrawer(route: String) {
        scope.launch {
            drawerState.close()
            if (currentRoute != route) {
                navController.navigate(route) {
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
                    modifier = Modifier.padding(20.dp)
                )

                HorizontalDivider()

                NavigationDrawerItem(
                    label = { Text("Panel principal") },
                    selected = currentRoute == AppDestination.Dashboard.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Dashboard.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.Home, contentDescription = null) }
                )

                NavigationDrawerItem(
                    label = { Text("Historial de datos") },
                    selected = currentRoute == AppDestination.History.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.History.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.History, contentDescription = null) }
                )

                NavigationDrawerItem(
                    label = { Text("Conexiones") },
                    selected = currentRoute == AppDestination.Connections.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Connections.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.Bluetooth, contentDescription = null) }
                )

                NavigationDrawerItem(
                    label = { Text("Modo manual") },
                    selected = currentRoute == AppDestination.Manual.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Manual.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.Tune, contentDescription = null) }
                )

                NavigationDrawerItem(
                    label = { Text("Modo de pruebas") },
                    selected = currentRoute == AppDestination.Test.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Test.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.Science, contentDescription = null) }
                )

                NavigationDrawerItem(
                    label = { Text("Simulador IoT") },
                    selected = currentRoute == AppDestination.Simulator.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Simulator.route)
                    },
                    icon = {
                        androidx.compose.material3.Icon(
                            Icons.Default.Science,
                            contentDescription = null
                        )
                    }
                )

                NavigationDrawerItem(
                    label = { Text("Configuración") },
                    selected = currentRoute == AppDestination.Settings.route,
                    onClick = {
                        navigateFromDrawer(AppDestination.Settings.route)
                    },
                    icon = { androidx.compose.material3.Icon(Icons.Default.Settings, contentDescription = null) }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                NavigationDrawerItem(
                    label = { Text("Cerrar sesión") },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            authViewModel.logout()
                            navController.navigate(AppDestination.Login.route) {
                                popUpTo(navController.graph.id) {
                                    inclusive = true
                                }
                            }
                        }
                    },
                    icon = { androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) }
                )
            }
        }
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
                    onLoginClick = {},
                    onRegisterClick = {
                        navController.navigate(AppDestination.Register.route)
                    },
                    onGuestClick = {}
                )

                LaunchedEffect(authState.isLoggedIn) {
                    if (authState.isLoggedIn) {
                        navController.navigate(AppDestination.Dashboard.route) {
                            popUpTo(AppDestination.Login.route) {
                                inclusive = true
                            }
                        }
                    }
                }
            }

            composable(AppDestination.Register.route) {
                val registerViewModel: RegisterViewModel = viewModel()
                val registerState by registerViewModel.uiState.collectAsState()

                RegisterScreen(
                    onBackClick = { navController.popBackStack() },
                    onLoginClick = { navController.popBackStack() },
                    registerViewModel = registerViewModel
                )

                LaunchedEffect(registerState.isRegistered) {
                    if (registerState.isRegistered) {
                        navController.navigate(AppDestination.Dashboard.route) {
                            popUpTo(AppDestination.Login.route) {
                                inclusive = true
                            }
                        }
                    }
                }
            }

            composable(AppDestination.Dashboard.route) {
                DashboardScreen(
                    onLogoutClick = {
                        authViewModel.logout()
                        navController.navigate(AppDestination.Login.route) {
                            popUpTo(AppDestination.Dashboard.route) {
                                inclusive = true
                            }
                        }
                    },
                    onMenuClick = {
                        scope.launch {
                            drawerState.open()
                        }
                    },
                    iotViewModel = iotViewModel,
                    onManualClick = {
                        navController.navigate(AppDestination.Manual.route)
                    },
                    onTestClick = {
                        navController.navigate(AppDestination.Test.route)
                    },
                    onSettingsClick = {
                        navController.navigate(AppDestination.Settings.route)
                    },
                    onConnectionsClick = {
                        navController.navigate(AppDestination.Connections.route)
                    },
                    onHistoryClick = {
                        navController.navigate(AppDestination.History.route)
                    }
                )
            }

            composable(AppDestination.Connections.route) {
                ConnectionsScreen(
                    onBackClick = { navController.popBackStack() },
                    iotViewModel = iotViewModel
                )
            }

            composable(AppDestination.Manual.route) {
                ManualModeScreen(
                    onBackClick = { navController.popBackStack() },
                    iotViewModel = iotViewModel
                )
            }

            composable(AppDestination.Test.route) {
                TestModeScreen(
                    onBackClick = { navController.popBackStack() },
                    iotViewModel = iotViewModel
                )
            }

            composable(AppDestination.Settings.route) {
                SettingsScreen(
                    onBackClick = { navController.popBackStack() },
                    iotViewModel = iotViewModel
                )
            }


            composable(AppDestination.History.route) {
                HistoryScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable(AppDestination.Simulator.route) {
                SimulatorScreen(
                    iotViewModel = iotViewModel
                )
            }
        }
    }
}

