package com.nestfinder.voice.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.scale
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nestfinder.voice.Interaction
import com.nestfinder.voice.VoiceApp
import com.nestfinder.voice.ui.screens.AssistantScreen
import com.nestfinder.voice.ui.screens.HistoryScreen
import com.nestfinder.voice.ui.screens.SettingsScreen

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Assistant("assistant", "Assistant", Icons.Filled.Mic),
    History("history", "History", Icons.Filled.History),
    Settings("settings", "Settings", Icons.Filled.Settings),
}

@Composable
fun AppRoot(app: VoiceApp) {
    val nav = rememberNavController()
    val state by app.engine.state.collectAsStateWithLifecycle()
    PermissionHost(app.engine, state.interaction as? Interaction.Permission)

    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(Tab.Assistant.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            val pop by animateFloatAsState(
                                if (current == tab.route) 1.3f else 1f,
                                spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "navPop",
                            )
                            Icon(tab.icon, contentDescription = null, modifier = Modifier.scale(pop))
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            nav, startDestination = Tab.Assistant.route, modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 20 } },
            exitTransition = { fadeOut(tween(150)) },
        ) {
            composable(Tab.Assistant.route) { AssistantScreen(app) }
            composable(Tab.History.route) { HistoryScreen(app) }
            composable(Tab.Settings.route) { SettingsScreen(app) }
        }
    }
}
