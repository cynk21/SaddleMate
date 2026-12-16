package com.example.saddlemate.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.saddlemate.aicompanion.FloatingCompanionOverlay
import com.example.saddlemate.sensors.VoicePinRecognizer
import com.example.saddlemate.ui.icons.HorseIcons
import com.example.saddlemate.ui.screens.CockpitScreen
import com.example.saddlemate.ui.screens.FeedbackScreen
import com.example.saddlemate.ui.screens.MapScreen
import com.example.saddlemate.ui.screens.MyRidesScreen
import com.example.saddlemate.ui.screens.PlannerScreen
import com.example.saddlemate.ui.screens.RideDetailScreen
import com.example.saddlemate.ui.screens.RideSummaryScreen
import com.example.saddlemate.ui.screens.WelfareScreen
import com.example.saddlemate.ui.screens.rideViewModelShared
import com.example.saddlemate.ui.viewmodels.RideViewModel

/** Bottom-bar tabs. Each has a Material icon and a German label. */
sealed class Tab(val route: String, val label: String, val icon: ImageVector) {
    data object Map : Tab("map", "Karte", Icons.Filled.Map)
    data object Planner : Tab("planner", "Planer", Icons.Filled.Route)
    data object Cockpit : Tab("cockpit", "Ritt", Icons.AutoMirrored.Filled.DirectionsRun)
    data object MyRides : Tab("my-rides", "Ritte", HorseIcons.HorseShoe)
    data object Welfare : Tab("welfare", "Pferd", HorseIcons.HorseHead)
    data object Feedback : Tab("feedback", "Feedback", Icons.Filled.Feedback)

    companion object {
        val all = listOf(Map, Planner, Cockpit, MyRides, Welfare, Feedback)
    }
}

@Composable
fun SaddleMateNavHost() {
    val navController = rememberNavController()
    // The same ride state the map, cockpit, and floating AI companion use.
    val rideViewModel: RideViewModel = rideViewModelShared()
    val rideState by rideViewModel.state.collectAsState()
    val context = LocalContext.current
    val backStack by navController.currentBackStackEntryAsState()
    val currentDest = backStack?.destination

    val voiceRecognizer = remember { VoicePinRecognizer(context) }
    DisposableEffect(Unit) {
        onDispose { voiceRecognizer.release() }
    }

    val startVoiceQuery: () -> Unit = {
        rideViewModel.setCompanionListening(true)
        voiceRecognizer.listenOnce(
            onResult = { spoken ->
                rideViewModel.setCompanionListening(false)
                rideViewModel.askAiCompanion(spoken)
            },
            onError = { err ->
                rideViewModel.setCompanionListening(false)
                rideViewModel.speakMark(err)
            },
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted: Boolean ->
        if (granted) startVoiceQuery()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Tab.all.forEach { tab ->
                        val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (currentDest?.route == Tab.Map.route && tab.route != Tab.Map.route) {
                                    rideViewModel.clearMapOverlaysOnTabSwitch()
                                }
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Tab.Map.route,
                modifier = Modifier.padding(padding),
            ) {
                composable(Tab.Map.route) { MapScreen() }
                composable(Tab.Planner.route) {
                    PlannerScreen(
                        onChooseRide = { rideId ->
                            rideViewModel.showStoredRide(rideId)
                            navController.navigate(Tab.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onChooseCatalogRoute = { routeId ->
                            rideViewModel.showCatalogRoute(routeId)
                            navController.navigate(Tab.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onChooseGeneratedRoute = { loop ->
                            rideViewModel.showGeneratedRoute(loop.id, loop.name, loop.points)
                            navController.navigate(Tab.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
                composable(Tab.Cockpit.route) { CockpitScreen() }
                composable(Tab.MyRides.route) {
                    MyRidesScreen(
                        onOpenRide = { rideId -> navController.navigate("ride-detail/$rideId") },
                        onShowOnMap = { rideId ->
                            rideViewModel.showStoredRide(rideId)
                            navController.navigate(Tab.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
                composable(Tab.Welfare.route) { WelfareScreen() }
                composable(Tab.Feedback.route) { FeedbackScreen() }
                composable(
                    route = "ride-summary/{rideId}",
                    arguments = listOf(navArgument("rideId") { type = NavType.StringType }),
                ) {
                    RideSummaryScreen(
                        onBackToMap = {
                            navController.navigate(Tab.Map.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
                composable(
                    route = "ride-detail/{rideId}",
                    arguments = listOf(navArgument("rideId") { type = NavType.StringType }),
                ) {
                    RideDetailScreen(onDeleted = { navController.popBackStack() })
                }
            }
        }

        // Draggable, round, translucent AI Riding Companion button floating above every screen
        FloatingCompanionOverlay(
            entitlement = rideViewModel.companionEntitlement,
            turns = rideState.companionTurns,
            pendingAction = rideState.companionPendingAction,
            attachedPhoto = rideState.companionAttachedPhoto,
            listening = rideState.companionListening,
            thinking = rideState.companionThinking,
            onStartVoiceInput = {
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    startVoiceQuery()
                } else {
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onSendText = rideViewModel::askAiCompanion,
            onAttachPhoto = rideViewModel::setCompanionPhoto,
            onConfirmAction = rideViewModel::confirmAiAction,
            onDismissAction = rideViewModel::dismissAiAction,
            onResetChat = rideViewModel::resetAiCompanionChat,
        )
    }
}
