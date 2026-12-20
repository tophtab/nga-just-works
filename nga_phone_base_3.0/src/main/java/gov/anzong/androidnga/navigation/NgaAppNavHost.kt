package gov.anzong.androidnga.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute

@Composable
fun NgaAppNavHost(
    navController: NavHostController = rememberNavController(),
    startDestination: NgaRoute = NgaRoute.Home,
    onOpenExternalRoute: (NgaRoute) -> Unit,
    homeContent: @Composable (onNavigate: (NgaRoute) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        composable<NgaRoute.Home> {
            homeContent { destination ->
                if (destination == NgaRoute.Home) {
                    navController.navigate(NgaRoute.Home) {
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate(destination)
                }
            }
        }

            externalRoute<NgaRoute.TopicList>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.ArticleReader>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.PostEditor>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.Profile>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.AvatarChange>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.SignPost>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.Settings>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.SettingsSize>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.SettingsAi>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.SettingsLab>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.Search>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.FilterWords>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.RecentNotifications>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.ImageZoom>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.TopicCache>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.ArticleCache>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.MessageList>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.MessageDetail>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.MessagePost>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.UserManager>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.Login>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.About>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.Debug>(navController, onOpenExternalRoute)
            externalRoute<NgaRoute.WebBrowser>(navController, onOpenExternalRoute)
    }
}

private inline fun <reified T : NgaRoute> NavGraphBuilder.externalRoute(
    navController: NavHostController,
    noinline onOpenExternalRoute: (NgaRoute) -> Unit,
) {
    composable<T> { backStackEntry ->
        val route = backStackEntry.toRoute<T>()
        LaunchedEffect(route) {
            onOpenExternalRoute(route)
            navController.popBackStack()
        }
    }
}
