package com.AnimoonRoot

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.animoon.app.data.DeepLink
import com.animoon.app.data.Session
import com.animoon.app.data.Sync
import com.animoon.app.ui.*

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Session.init(this)
        Sync.pushAsync(this)
        Sync.pullAsync(this)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { AnimoonTheme { AnimoonRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getIntExtra("anime_id", 0) ?: 0
        if (id > 0) DeepLink.animeId.value = id
    }
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", R.string.nav_home, Icons.Filled.Home),
    Tab("library", R.string.nav_library, Icons.Filled.VideoLibrary),
    Tab("calendar", R.string.nav_calendar, Icons.Filled.CalendarMonth),
    Tab("profile", R.string.nav_profile, Icons.Filled.Person),
    Tab("settings", R.string.nav_settings, Icons.Filled.Settings),
)

@Composable
fun AnimoonRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val deep by DeepLink.animeId.collectAsStateWithLifecycle()
    LaunchedEffect(deep) {
        deep?.let { nav.navigate("anime/$it"); DeepLink.animeId.value = null }
    }
    fun goTab(r: String) = nav.navigate(r) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = Ink,
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, null) },
                            label = { Text(stringResource(t.label)) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") {
                HomeScreen(
                    onAnime = { nav.navigate("anime/$it") },
                    onEpisode = { nav.navigate("player/$it") },
                    onNotifications = { nav.navigate("notifications") },
                )
            }
            composable("library") { LibraryScreen(onAnime = { nav.navigate("anime/$it") }) }
            composable("calendar") { CalendarScreen(onAnime = { nav.navigate("anime/$it") }) }
            composable("notifications") {
                NotificationsScreen(onBack = { nav.popBackStack() }, onAnime = { nav.navigate("anime/$it") })
            }
            composable("downloads") {
                DownloadsScreen(onBack = { nav.popBackStack() }, onEpisode = { nav.navigate("player/$it") })
            }
            composable("profile") {
                ProfileScreen(
                    onAnime = { nav.navigate("anime/$it") },
                    onEpisode = { nav.navigate("player/$it") },
                    onDownloads = { nav.navigate("downloads") },
                )
            }
            composable("settings") { SettingsScreen() }
            composable("anime/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) {
                DetailScreen(
                    id = it.arguments!!.getInt("id"),
                    onBack = { nav.popBackStack() },
                    onEpisode = { ep -> nav.navigate("player/$ep") },
                    onLogin = { goTab("profile") },
                )
            }
            composable("player/{id}", arguments = listOf(navArgument("id") { type = NavType.IntType })) {
                PlayerScreen(
                    episodeId = it.arguments!!.getInt("id"),
                    onBack = { nav.popBackStack() },
                    onEpisode = { next -> nav.navigate("player/$next") { popUpTo("player/{id}") { inclusive = true } } },
                )
            }
        }
    }
}
