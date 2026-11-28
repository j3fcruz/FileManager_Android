package com.patronhubdevs.filemanager

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import com.patronhubdevs.filemanager.core.designsystem.isWideLayout
import com.patronhubdevs.filemanager.feature.home.BrowseScreen
import com.patronhubdevs.filemanager.feature.home.RecentScreen
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.feature.archive.ArchiveScreen
import com.patronhubdevs.filemanager.feature.browser.BrowserScreen
import com.patronhubdevs.filemanager.feature.browser.preview.PreviewScreen
import com.patronhubdevs.filemanager.feature.home.AllFilesOnboardingScreen
import com.patronhubdevs.filemanager.feature.home.StorageAccessScreen
import com.patronhubdevs.filemanager.feature.home.FavoritesScreen
import com.patronhubdevs.filemanager.feature.home.HomeActions
import com.patronhubdevs.filemanager.feature.home.HomeScreen
import com.patronhubdevs.filemanager.feature.home.TrashScreen
import com.patronhubdevs.filemanager.feature.network.NetworkScreen
import com.patronhubdevs.filemanager.feature.search.SearchScreen
import com.patronhubdevs.filemanager.feature.settings.AboutScreen
import com.patronhubdevs.filemanager.feature.settings.HowToScreen
import com.patronhubdevs.filemanager.feature.settings.SettingsScreen
import com.patronhubdevs.filemanager.feature.settings.VaultScreen

private object Routes {
    const val HOME = "home"
    const val BROWSE = "browse"
    const val RECENT = "recent"
    const val BROWSER = "browser/{ref}/{label}"
    const val PREVIEW = "preview/{ref}"
    const val ARCHIVE = "archive/{ref}/{dest}"
    const val SEARCH = "search/{ref}"
    const val TRASH = "trash"
    const val FAVORITES = "favorites"
    const val NETWORK = "network"
    const val VAULT = "vault"
    const val SETTINGS = "settings"
    const val STORAGE_ACCESS = "storage_access"
    const val ABOUT = "about"
    const val HOWTO = "how_to_use"
    const val ONBOARDING = "storage_onboarding"

    // All dynamic segments are Base64url (see NavArg) so any path/URI is route-safe.
    fun browser(ref: String, label: String) = "browser/${NavArg.encode(ref)}/${NavArg.encode(label)}"
    fun preview(ref: String) = "preview/${NavArg.encode(ref)}"
    fun archive(ref: String, dest: String) = "archive/${NavArg.encode(ref)}/${NavArg.encode(dest)}"
    fun search(ref: String) = "search/${NavArg.encode(ref)}"
}

private val str = NavType.StringType

private class TopLevel(val route: String, val label: String, val icon: ImageVector)

private val topLevelDestinations = listOf(
    TopLevel(Routes.HOME, "Home", Icons.Outlined.Home),
    TopLevel(Routes.BROWSE, "Browse", Icons.Outlined.Folder),
    TopLevel(Routes.RECENT, "Recent", Icons.Outlined.History),
    TopLevel(Routes.FAVORITES, "Favorites", Icons.Outlined.Star),
    TopLevel(Routes.SETTINGS, "Settings", Icons.Outlined.Settings),
)

/**
 * App shell: bottom navigation on compact windows, navigation rail on wide ones (tablet, landscape,
 * large multi-window). Only the five top-level destinations show it; detail screens are full-screen.
 */
@Composable
fun AppNavHost(nav: NavHostController = rememberNavController()) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showNav = topLevelDestinations.any { it.route == route }
    val wide = isWideLayout()

    fun goTop(target: String) {
        nav.navigate(target) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val actions = remember(nav) {
        HomeActions(
            openBrowser = { ref, label -> nav.navigate(Routes.browser(ref, label)) },
            openPreview = { nav.navigate(Routes.preview(it)) },
            openTrash = { nav.navigate(Routes.TRASH) },
            openNetwork = { nav.navigate(Routes.NETWORK) },
            openVault = { nav.navigate(Routes.VAULT) },
            openFavorites = { goTop(Routes.FAVORITES) },
            openSearch = { nav.navigate(Routes.search(it)) },
            openRecent = { goTop(Routes.RECENT) },
            openStorageAccess = { nav.navigate(Routes.STORAGE_ACCESS) { launchSingleTop = true } },
            openOnboarding = { nav.navigate(Routes.ONBOARDING) { launchSingleTop = true } },
            openHowTo = { nav.navigate(Routes.HOWTO) { launchSingleTop = true } },
        )
    }

    Row(Modifier.fillMaxSize()) {
        if (showNav && wide) {
            NavigationRail {
                topLevelDestinations.forEach { d ->
                    NavigationRailItem(
                        selected = route == d.route, onClick = { goTop(d.route) },
                        icon = { Icon(d.icon, null) }, label = { Text(d.label) },
                    )
                }
            }
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            // Screens inside own their insets; the shell only contributes the bar.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showNav && !wide) {
                    NavigationBar {
                        topLevelDestinations.forEach { d ->
                            NavigationBarItem(
                                selected = route == d.route, onClick = { goTop(d.route) },
                                icon = { Icon(d.icon, null) }, label = { Text(d.label, maxLines = 1) },
                            )
                        }
                    }
                }
            },
        ) { inner ->
            AppNavGraph(nav, actions, Modifier.padding(inner).consumeWindowInsets(inner))
        }
    }
}

@Composable
private fun AppNavGraph(nav: NavHostController, actions: HomeActions, modifier: Modifier) {
    NavHost(nav, startDestination = Routes.HOME, modifier = modifier) {
        composable(Routes.HOME) { HomeScreen(actions) }
        composable(Routes.BROWSE) { BrowseScreen(actions) }
        composable(Routes.RECENT) { RecentScreen(onOpen = { nav.navigate(Routes.preview(it.uri)) }) }

        composable(Routes.BROWSER, listOf(navArgument("ref") { type = str }, navArgument("label") { type = str })) {
            BrowserScreen(
                onExit = { nav.popBackStack() },
                onOpenFile = { nav.navigate(Routes.preview(it.ref.value)) },
                onOpenArchive = { archive, dest -> nav.navigate(Routes.archive(archive.ref.value, dest.value)) },
                onSearch = { nav.navigate(Routes.search(it.value)) },
            )
        }
        composable(Routes.PREVIEW, listOf(navArgument("ref") { type = str })) { PreviewScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ARCHIVE, listOf(navArgument("ref") { type = str }, navArgument("dest") { type = str })) {
            ArchiveScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.SEARCH, listOf(navArgument("ref") { type = str })) {
            SearchScreen(
                onBack = { nav.popBackStack() },
                onOpen = { f -> nav.navigate(if (f.isDirectory) Routes.browser(f.ref.value, f.name) else Routes.preview(f.ref.value)) },
            )
        }
        composable(Routes.TRASH) { TrashScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FAVORITES) {
            FavoritesScreen(
                onBack = null,
                onOpen = { f -> nav.navigate(if (f.isDirectory) Routes.browser(f.uri, f.name) else Routes.preview(f.uri)) },
            )
        }
        composable(Routes.NETWORK) { NetworkScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.VAULT) { VaultScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = null,
                onOpenNetwork = { nav.navigate(Routes.NETWORK) },
                onOpenVault = { nav.navigate(Routes.VAULT) },
                onOpenStorageAccess = { nav.navigate(Routes.STORAGE_ACCESS) { launchSingleTop = true } },
                onOpenAbout = { nav.navigate(Routes.ABOUT) { launchSingleTop = true } },
                onOpenHowTo = { nav.navigate(Routes.HOWTO) { launchSingleTop = true } },
                supportUrl = AppAbout.PRODUCT_WEBSITE,
            )
        }
        composable(Routes.HOWTO) { HowToScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ABOUT) { AboutScreen(onBack = { nav.popBackStack() }, extras = AppAbout.extras()) }
        composable(Routes.STORAGE_ACCESS) { StorageAccessScreen(onBack = { nav.popBackStack() }, actions = actions) }
        composable(Routes.ONBOARDING) { AllFilesOnboardingScreen(onDone = { nav.popBackStack() }) }
    }
}
