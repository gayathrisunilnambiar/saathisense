package com.saathisense.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.saathisense.app.auth.ElderJoinScreen
import com.saathisense.app.auth.OnboardingScreen
import com.saathisense.app.core.models.AuthState
import com.saathisense.app.elder.ElderHomeScreen
import com.saathisense.app.family.FamilyHomeScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val ELDER_JOIN = "elder_join"
    const val ELDER_HOME = "elder_home"
    const val FAMILY_HOME = "family_home"
    const val PERMISSION_SETUP = "permission_setup"
    const val COORDINATION = "coordination/{alertId}"
}

@Composable
fun SaathiSenseNavGraph(
    navController: NavHostController,
    authState: AuthState
) {
    val startDestination = when (authState) {
        is AuthState.Authenticated -> {
            if (authState.role == "ELDER") Routes.ELDER_HOME else Routes.FAMILY_HOME
        }
        else -> Routes.ONBOARDING
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFamilyOnboarded = {
                    navController.navigate(Routes.FAMILY_HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
                onGoToElderJoin = {
                    navController.navigate(Routes.ELDER_JOIN)
                }
            )
        }
        composable(Routes.ELDER_JOIN) {
            ElderJoinScreen(
                onJoined = {
                    navController.navigate(Routes.ELDER_HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.ELDER_HOME) {
            ElderHomeScreen()
        }
        composable(Routes.FAMILY_HOME) {
            FamilyHomeScreen(
                onNavigateToCoordination = { alertId ->
                    navController.navigate("coordination/$alertId")
                }
            )
        }
        composable(Routes.COORDINATION) { backStackEntry ->
            val alertId = backStackEntry.arguments?.getString("alertId") ?: ""
            com.saathisense.app.family.CoordinationScreen(
                alertId = alertId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
