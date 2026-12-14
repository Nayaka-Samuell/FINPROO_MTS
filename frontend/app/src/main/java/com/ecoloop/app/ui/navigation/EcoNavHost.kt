package com.ecoloop.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ecoloop.app.feature.cart.CartScreen
import com.ecoloop.app.feature.checkout.CheckoutScreen
import com.ecoloop.app.feature.detail.DetailScreen
import com.ecoloop.app.feature.home.HomeScreen
import com.ecoloop.app.feature.balance.BalanceScreen
import com.ecoloop.app.feature.impact.ImpactScreen
import com.ecoloop.app.feature.listing.AddListingScreen
import com.ecoloop.app.feature.orders.OrderDetailScreen
import com.ecoloop.app.feature.orders.OrdersScreen
import com.ecoloop.app.feature.payment.PaymentScreen
import com.ecoloop.app.feature.profile.ProfileScreen

/** Shell aplikasi setelah login: bottom bar, FAB, snackbar, dan NavHost. */
@Composable
fun EcoLoopApp(snackbarHostState: SnackbarHostState) {
    val navController = rememberNavController()
    // currentBackStackEntryAsState() memicu recomposition setiap kali tujuan berubah.
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val showBottomBar = TopLevelDestination.entries.any { it.route == currentRoute }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navController.navigateToTopLevel(destination.route) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenListing = { id -> navController.navigate(Routes.detail(id)) },
                    onShareMaterial = { navController.navigate(Routes.ADD_LISTING) },
                    onOpenCart = { navController.navigate(Routes.CART) },
                )
            }
            composable(Routes.CART) {
                CartScreen(
                    onBack = { navController.popBackStack() },
                    onBrowse = { navController.popBackStack(Routes.HOME, inclusive = false) },
                    onCheckout = { navController.navigate(Routes.CHECKOUT) },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument(Routes.DETAIL_ARG_ID) { type = NavType.StringType }),
            ) {
                DetailScreen(
                    onBack = { navController.popBackStack() },
                    onCheckout = { navController.navigate(Routes.CHECKOUT) },
                )
            }
            composable(Routes.CHECKOUT) {
                CheckoutScreen(
                    onBack = { navController.popBackStack() },
                    onPayNow = { checkoutId ->
                        navController.navigate(Routes.payment(checkoutId)) { popUpTo(Routes.HOME) }
                    },
                    onLater = { navController.finishFlowAt(Routes.ORDERS) },
                )
            }
            composable(Routes.ADD_LISTING) {
                AddListingScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { navController.popBackStack(Routes.HOME, inclusive = false) },
                )
            }
            composable(Routes.ORDERS) {
                OrdersScreen(onOpenOrder = { id -> navController.navigate(Routes.orderDetail(id)) })
            }
            composable(
                route = Routes.ORDER_DETAIL,
                arguments = listOf(navArgument(Routes.ORDER_ARG_ID) { type = NavType.StringType }),
            ) {
                OrderDetailScreen(
                    onBack = { navController.popBackStack() },
                    onPay = { checkoutId -> navController.navigate(Routes.payment(checkoutId)) },
                )
            }
            composable(
                route = Routes.PAYMENT,
                arguments = listOf(navArgument(Routes.PAYMENT_ARG_ID) { type = NavType.StringType }),
            ) {
                PaymentScreen(
                    onBack = { navController.popBackStack() },
                    onDone = { navController.finishFlowAt(Routes.ORDERS) },
                )
            }
            composable(Routes.IMPACT) { ImpactScreen(onOpenOrder = { id -> navController.navigate(Routes.orderDetail(id)) }) }
            composable(Routes.PROFILE) { ProfileScreen(onOpenBalance = { navController.navigate(Routes.BALANCE) }) }
            composable(Routes.BALANCE) {
                BalanceScreen(
                    onBack = { navController.popBackStack() },
                    onOpenOrder = { id -> navController.navigate(Routes.orderDetail(id)) },
                )
            }
        }
    }
}

/**
 * Leaves a finished flow (checkout, payment) for a top-level tab. The flow's screens are dropped
 * first (not saved), then the tab is opened exactly like a bottom-bar tap. Navigating straight to
 * the tab instead lets the next Beranda tap save that tab under Beranda and restore it right back.
 */
private fun NavHostController.finishFlowAt(route: String) {
    popBackStack(graph.findStartDestination().id, inclusive = false, saveState = false)
    navigateToTopLevel(route)
}

private fun NavHostController.navigateToTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
