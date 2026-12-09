package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.data.prefs.ThemeMode
import com.example.ui.CoiaViewModel
import com.example.ui.components.MandatoryUpdateDialog
import com.example.ui.components.ObdConnectionBottomSheet
import com.example.ui.screens.CopilotScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.TelemetryScreen
import com.example.ui.screens.VehicleScreen
import com.example.ui.theme.CoiaTheme
import com.example.update.AppUpdateUiState

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_COPILOT = "copilot"
const val ROUTE_TELEMETRY = "telemetry"
const val ROUTE_DIAGNOSTICS = "diagnostics"
const val ROUTE_VEHICLE = "vehicle"
const val ROUTE_HISTORY = "history"
const val ROUTE_PROFILE = "profile"

private data class CoiaNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PRIMARY_TABS = listOf(
    CoiaNavTab(ROUTE_DASHBOARD, "Início", Icons.Filled.Home, Icons.Outlined.Home),
    CoiaNavTab(ROUTE_COPILOT, "Copiloto", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    CoiaNavTab(ROUTE_TELEMETRY, "Telemetria", Icons.Filled.Speed, Icons.Outlined.Speed),
    CoiaNavTab(ROUTE_DIAGNOSTICS, "Diagnóstico", Icons.Filled.MedicalServices, Icons.Outlined.MedicalServices),
    CoiaNavTab(ROUTE_VEHICLE, "Veículo", Icons.Filled.DirectionsCar, Icons.Outlined.DirectionsCar)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // App Check deve ser configurado com o launch intent antes da UI ou ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val app = application as CoiaApplication

        setContent {
            val viewModel: CoiaViewModel = viewModel(factory = CoiaViewModel.Factory(app))
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            val useDarkTheme = when (uiState.preferences.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            CoiaTheme(darkTheme = useDarkTheme) {
                CoiaAppShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun CoiaAppShell(viewModel: CoiaViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    var showConnectionSheet by remember { mutableStateOf(false) }
    var copilotPrefill by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val activityContext = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val updateResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handlePlayUpdateActivityResult(result.resultCode)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeSyncUpdates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(uiState.appUpdateState) {
        val state = uiState.appUpdateState
        if (state is AppUpdateUiState.ReadyToInstall) {
            val res = snackbarHostState.showSnackbar(
                message = "Atualização ${state.info.availableVersionName} pronta para instalar.",
                actionLabel = "Reiniciar",
                duration = SnackbarDuration.Indefinite
            )
            if (res == SnackbarResult.ActionPerformed) {
                viewModel.completeFlexibleUpdateInstall()
            }
        }
    }

    val needsOnboarding = uiState.driverProfile?.onboardingCompleted != true || uiState.vehicles.isEmpty()

    if (needsOnboarding) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            BoxWithConstraints(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                OnboardingScreen(
                    onComplete = { name, level, purpose, freq, style, interests, nick, brand, model, year, engine, fuel, odo, sim ->
                        viewModel.completeOnboarding(
                            driverName = name,
                            knowledgeLevel = level,
                            usagePurpose = purpose,
                            drivingFrequency = freq,
                            explanationStyle = style,
                            interests = interests,
                            vehicleNickname = nick,
                            brand = brand,
                            model = model,
                            year = year,
                            engineSpec = engine,
                            fuelType = fuel,
                            odometerKm = odo,
                            startSimulatorImmediately = sim
                        )
                    }
                )
            }
        }
        return
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isPrimaryTab = PRIMARY_TABS.any { it.route == currentRoute }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail && isPrimaryTab) {
                    NavigationBar {
                        PRIMARY_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
            ) {
                if (useNavRail) {
                    NavigationRail {
                        PRIMARY_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_DASHBOARD,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_DASHBOARD) {
                        DashboardScreen(
                            uiState = uiState,
                            onOpenConnectionSheet = { showConnectionSheet = true },
                            onToggleAdvancedMode = viewModel::setAdvancedMode,
                            onNavigateToCopilot = { navigateToTab(ROUTE_COPILOT) },
                            onNavigateToTelemetry = { navigateToTab(ROUTE_TELEMETRY) },
                            onNavigateToDiagnostics = { navigateToTab(ROUTE_DIAGNOSTICS) },
                            onNavigateToHistory = { navController.navigate(ROUTE_HISTORY) },
                            onNavigateToProfile = { navController.navigate(ROUTE_PROFILE) },
                            onAcknowledgeAlert = viewModel::acknowledgeAlert,
                            onStartUpdate = { info ->
                                viewModel.startAppUpdate(info, updateResultLauncher, activityContext)
                            },
                            onCompleteFlexibleInstall = viewModel::completeFlexibleUpdateInstall,
                            onPostponeUpdate = viewModel::postponeFlexibleUpdate,
                            onRetryUpdate = { lastInfo ->
                                if (lastInfo != null) {
                                    viewModel.startAppUpdate(lastInfo, updateResultLauncher, activityContext)
                                } else {
                                    viewModel.checkForUpdatesManual()
                                }
                            },
                            onDismissUpdateError = viewModel::dismissUpdateError
                        )
                    }

                    composable(ROUTE_COPILOT) {
                        CopilotScreen(
                            uiState = uiState,
                            onSendMessage = viewModel::sendCopilotMessage,
                            onClearConversation = viewModel::clearCopilotConversation,
                            prefillPrompt = copilotPrefill,
                            onConsumePrefill = { copilotPrefill = null }
                        )
                    }

                    composable(ROUTE_TELEMETRY) {
                        TelemetryScreen(
                            uiState = uiState,
                            onOpenConnectionSheet = { showConnectionSheet = true },
                            onTogglePid = viewModel::toggleTelemetryPid,
                            onChangeSimulatorScenario = viewModel::changeSimulatorScenario,
                            onStartTrip = viewModel::startTripRecording,
                            onStopTrip = viewModel::stopAndSaveTrip
                        )
                    }

                    composable(ROUTE_DIAGNOSTICS) {
                        DiagnosticsScreen(
                            uiState = uiState,
                            onOpenConnectionSheet = { showConnectionSheet = true },
                            onScanDtcs = viewModel::scanDtcs,
                            onMarkResolved = viewModel::markDiagnosticResolved,
                            onAskCopilotAboutDtc = { dtc ->
                                copilotPrefill = "Explique o código ${dtc.dtcCode} (${dtc.title}) e quais próximos passos recomenda para o meu veículo."
                                navigateToTab(ROUTE_COPILOT)
                            }
                        )
                    }

                    composable(ROUTE_VEHICLE) {
                        VehicleScreen(
                            uiState = uiState,
                            onSelectVehicle = viewModel::selectActiveVehicle,
                            onSaveVehicle = viewModel::saveVehicle,
                            onAddMaintenance = viewModel::addMaintenance,
                            onNavigateToHistory = { navController.navigate(ROUTE_HISTORY) },
                            onNavigateToProfile = { navController.navigate(ROUTE_PROFILE) }
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        BackHandler { navController.popBackStack() }
                        HistoryScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_PROFILE) {
                        BackHandler { navController.popBackStack() }
                        ProfileSettingsScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onUpdateDriverProfile = viewModel::updateDriverProfile,
                            onDeleteDriverLearning = viewModel::deleteDriverLearningAndProfile,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetAdvancedMode = viewModel::setAdvancedMode,
                            onSetBtPreference = viewModel::setBtPreference,
                            onSetShareTelemetryWithAi = viewModel::setShareTelemetryWithAi,
                            onSetSaveTripHistory = viewModel::setSaveTripHistory,
                            onRequestOptionalCloudSync = viewModel::requestOptionalCloudSync,
                            onNavigateToVehicles = { navigateToTab(ROUTE_VEHICLE) },
                            onCheckUpdatesManual = viewModel::checkForUpdatesManual,
                            onStartUpdate = { info ->
                                viewModel.startAppUpdate(info, updateResultLauncher, activityContext)
                            },
                            onCompleteFlexibleInstall = viewModel::completeFlexibleUpdateInstall,
                            onRetryUpdate = { lastInfo ->
                                if (lastInfo != null) {
                                    viewModel.startAppUpdate(lastInfo, updateResultLauncher, activityContext)
                                } else {
                                    viewModel.checkForUpdatesManual()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showConnectionSheet) {
        ObdConnectionBottomSheet(
            connectionState = uiState.connectionState,
            discoveredDevices = uiState.discoveredDevices,
            selectedScenario = uiState.simulatorScenario,
            obd2Manager = viewModel.obd2Manager,
            onSelectScenario = viewModel::changeSimulatorScenario,
            onConnectSimulator = viewModel::startSimulator,
            onScanDevices = viewModel::scanBluetoothDevices,
            onConnectDevice = viewModel::connectToBluetoothDevice,
            onDisconnect = viewModel::disconnectObd2,
            onDismiss = { showConnectionSheet = false }
        )
    }

    MandatoryUpdateDialog(
        updateState = uiState.appUpdateState,
        onStartUpdate = { info ->
            viewModel.startAppUpdate(info, updateResultLauncher, activityContext)
        },
        onRetryUpdate = { info ->
            viewModel.startAppUpdate(info, updateResultLauncher, activityContext)
        }
    )
}
