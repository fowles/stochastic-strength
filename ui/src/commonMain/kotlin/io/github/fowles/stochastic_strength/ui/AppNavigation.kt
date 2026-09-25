package io.github.fowles.stochastic_strength.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.fowles.stochastic_strength.ui.about.AboutScreen
import io.github.fowles.stochastic_strength.ui.debug.ExerciseCoefficientDetailScreen
import io.github.fowles.stochastic_strength.ui.exercises.ExerciseDetailScreen
import io.github.fowles.stochastic_strength.ui.exercises.ExercisesScreen
import io.github.fowles.stochastic_strength.ui.history.HistoryScreen
import io.github.fowles.stochastic_strength.ui.home.HomeScreen
import io.github.fowles.stochastic_strength.ui.locations.LocationEditScreen
import io.github.fowles.stochastic_strength.ui.locations.LocationsScreen
import io.github.fowles.stochastic_strength.ui.savedworkouts.SavedWorkoutEditScreen
import io.github.fowles.stochastic_strength.ui.savedworkouts.SavedWorkoutsScreen
import io.github.fowles.stochastic_strength.ui.summary.SummaryScreen
import io.github.fowles.stochastic_strength.ui.workout.WorkoutScreen

private fun NavController.popBackStackIfResumed() {
    val entry = currentBackStackEntry ?: return
    if (entry.lifecycle.currentState != Lifecycle.State.RESUMED) return
    popBackStack()
}

private fun NavController.navigateIfResumed(route: Any) {
    val entry = currentBackStackEntry ?: return
    if (entry.lifecycle.currentState != Lifecycle.State.RESUMED) return
    navigate(route)
}

private fun NavController.navigateIfResumed(route: Any, builder: NavOptionsBuilder.() -> Unit) {
    val entry = currentBackStackEntry ?: return
    if (entry.lifecycle.currentState != Lifecycle.State.RESUMED) return
    navigate(route, builder)
}

@Composable
fun AppNavigation(startInWorkout: Boolean = false) {
    val navController = rememberNavController()
    // A workout killed mid-session reopens where it stopped: straight onto the workout screen, once,
    // with Home underneath so finishing it lands where it always does. When the process was instead
    // killed while merely backgrounded (LMK, not a swipe-away), returning from recents recreates this
    // composable with its saved back stack already restored to home -> workout: navigating again would
    // stack a duplicate workout entry, so only navigate when the restored graph isn't already there.
    var resumeHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (startInWorkout && !resumeHandled) {
            resumeHandled = true
            if (navController.currentDestination?.hasRoute<Route.Workout>() != true) {
                navController.navigate(Route.Workout)
            }
        }
    }

    NavHost(navController = navController, startDestination = Route.Home) {
        composable<Route.Home> {
            HomeScreen(
                onStartWorkout = { navController.navigateIfResumed(Route.Workout) },
                onHistory = { navController.navigateIfResumed(Route.History) },
                onExercises = { navController.navigateIfResumed(Route.Exercises) },
                onWorkouts = { navController.navigateIfResumed(Route.Workouts) },
                onLocations = { navController.navigateIfResumed(Route.Locations) },
                onAbout = { navController.navigateIfResumed(Route.About) },
            )
        }
        composable<Route.About> {
            AboutScreen(
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.DebugCoefficient> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.DebugCoefficient>()
            ExerciseCoefficientDetailScreen(
                exerciseId = route.exerciseId,
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.History> {
            HistoryScreen(
                onSessionTap = { sessionId -> navController.navigateIfResumed(Route.Summary(sessionId)) },
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.Workouts> {
            SavedWorkoutsScreen(
                onWorkoutTap = { id -> navController.navigateIfResumed(Route.WorkoutEdit(id)) },
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.WorkoutEdit> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.WorkoutEdit>()
            SavedWorkoutEditScreen(
                workoutId = route.id,
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.Locations> {
            LocationsScreen(
                onLocationTap = { locationId -> navController.navigateIfResumed(Route.Location(locationId)) },
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.Location> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.Location>()
            LocationEditScreen(
                locationId = route.id,
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.Exercises> {
            ExercisesScreen(
                onExerciseTap = { exerciseId -> navController.navigateIfResumed(Route.Exercise(exerciseId)) },
                onBack = { navController.popBackStackIfResumed() },
            )
        }
        composable<Route.Exercise> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.Exercise>()
            ExerciseDetailScreen(
                exerciseId = route.id,
                onBack = { navController.popBackStackIfResumed() },
                onDebugStats = { navController.navigateIfResumed(Route.DebugCoefficient(route.id)) },
            )
        }
        composable<Route.Workout> {
            WorkoutScreen(
                onWorkoutDone = {
                    // Plain navigate: this arrives on a channel once the replay finishes, not from
                    // a tap, so a backgrounded app must still leave the finished workout behind.
                    navController.navigate(Route.Home) {
                        popUpTo<Route.Home> { inclusive = true }
                    }
                },
                onEditLocation = { locationId -> navController.navigateIfResumed(Route.Location(locationId)) },
                onExerciseTap = { exerciseId -> navController.navigateIfResumed(Route.Exercise(exerciseId)) },
            )
        }
        composable<Route.Summary> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.Summary>()
            SummaryScreen(
                sessionId = route.sessionId,
                onDone = {
                    navController.navigateIfResumed(Route.Home) {
                        popUpTo<Route.Home> { inclusive = true }
                    }
                },
                onBack = { navController.popBackStackIfResumed() },
                onExerciseTap = { exerciseId -> navController.navigateIfResumed(Route.Exercise(exerciseId)) },
            )
        }
    }
}
