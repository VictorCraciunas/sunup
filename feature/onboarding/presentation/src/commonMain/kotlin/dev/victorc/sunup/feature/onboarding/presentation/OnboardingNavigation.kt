package dev.victorc.sunup.feature.onboarding.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

/** The whole first-run flow, as one nested graph. App navigates here when onboarding isn't done. */
@Serializable
data object OnboardingRoute

@Serializable
private data object WelcomeStep

@Serializable
private data object GoalStep

@Serializable
private data object TimeStep

@Serializable
private data object PromiseStep

@Serializable
private data object PermissionsStep

@Serializable
private data object ModeStep

@Serializable
private data object AllSetStep

/** "I already have an account", after sign-in: find the backup and restore it. */
@Serializable
data object RestoreRoute

/** "Which one do you want to keep?", after signing in later on a phone already set up. */
@Serializable
data object BackupChoiceRoute

/**
 * Welcome → what to learn → rise time → promise → permissions → wake-up mode → all set. Back
 * goes one screen back (on all set it ends onboarding: the alarm is saved). All screens share
 * one [OnboardingViewModel], kept for as long as the flow is open.
 *
 * @param onHaveAccount "I already have an account": App opens sign-in, then [RestoreRoute]
 * @param onFinished the first alarm is saved; [openDecks] when the user wants to make cards first
 */
fun NavGraphBuilder.onboardingGraph(
    navController: NavHostController,
    onHaveAccount: () -> Unit,
    onFinished: (openDecks: Boolean) -> Unit,
) {
    navigation<OnboardingRoute>(startDestination = WelcomeStep) {
        composable<WelcomeStep> { entry ->
            WelcomeScreen(
                onStart = { navController.from(entry) { navigate(GoalStep) } },
                onHaveAccount = { navController.from(entry) { onHaveAccount() } },
            )
        }
        composable<GoalStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            GoalScreen(
                state,
                viewModel::onAction,
                onBack = { navController.from(entry) { popBackStack() } },
                onContinue = { navController.from(entry) { navigate(TimeStep) } },
            )
        }
        composable<TimeStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            TimeScreen(
                state,
                viewModel::onAction,
                onBack = { navController.from(entry) { popBackStack() } },
                onContinue = { navController.from(entry) { navigate(PromiseStep) } },
            )
        }
        composable<PromiseStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            PromiseScreen(
                state,
                viewModel::onAction,
                onBack = { navController.from(entry) { popBackStack() } },
                onContinue = { navController.from(entry) { navigate(PermissionsStep) } },
            )
        }
        composable<PermissionsStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            PermissionsScreen(
                state,
                viewModel::onAction,
                onBack = { navController.from(entry) { popBackStack() } },
                onContinue = { navController.from(entry) { navigate(ModeStep) } },
            )
        }
        composable<ModeStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(viewModel) {
                viewModel.events.collect { event ->
                    if (event is OnboardingEvent.Saved) {
                        // The alarm is saved: the earlier steps can't be revisited.
                        navController.from(entry) { navigate(AllSetStep) { popUpTo<WelcomeStep>() } }
                    }
                }
            }
            ModeScreen(state, viewModel::onAction, onBack = { navController.from(entry) { popBackStack() } })
        }
        composable<AllSetStep> { entry ->
            val viewModel = entry.onboardingViewModel(navController)
            val state by viewModel.state.collectAsStateWithLifecycle()
            val finished by rememberUpdatedState(onFinished)
            LaunchedEffect(viewModel) {
                viewModel.events.collect { event ->
                    if (event is OnboardingEvent.Finished) finished(event.openDecks)
                }
            }
            AllSetScreen(state, viewModel::onAction)
        }
    }
}

/**
 * Restore's screens (mockups L2, L3), with the permission checklist.
 *
 * @param onFinished restored, alarms set, the first run done: on to Home
 * @param onStartFresh on with the first run's own questions ([continueOnboarding])
 * @param onSignInAgain signed out: back to sign-in, for another email
 * @param onLeft Back before restoring: signed out, back to the welcome screen
 */
fun NavGraphBuilder.restoreScreen(onFinished: () -> Unit, onStartFresh: () -> Unit, onSignInAgain: () -> Unit, onLeft: () -> Unit) {
    composable<RestoreRoute> {
        RestoreRoot(onFinished = onFinished, onStartFresh = onStartFresh, onSignInAgain = onSignInAgain, onLeft = onLeft)
    }
}

/**
 * "Which one do you want to keep?" (Restore in [RestoreMode.REPLACE]). [onDone] when it's left
 * by any way: chosen, signed out, or left for later.
 */
fun NavGraphBuilder.backupChoiceScreen(onDone: () -> Unit) {
    composable<BackupChoiceRoute> {
        RestoreRoot(
            mode = RestoreMode.REPLACE,
            onFinished = onDone,
            onStartFresh = onDone,
            onSignInAgain = onDone,
            onLeft = onDone,
            onKept = onDone,
            onLater = onDone,
        )
    }
}

/** After "Start fresh": the first run's questions, from the welcome screen (which must be on the back stack). */
fun NavHostController.continueOnboarding() {
    navigate(GoalStep)
}

/**
 * Runs [action] only while [entry]'s screen is still the one in front. Once the first tap has
 * started opening another screen (or going back), it no longer is, so a fast second tap on the
 * screen that's sliding away can't open a screen twice or go back two screens.
 */
private inline fun NavHostController.from(entry: NavBackStackEntry, action: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) action()
}

/** The ViewModel lives on the graph's own back stack entry, so every step gets the same one. */
@Composable
private fun NavBackStackEntry.onboardingViewModel(navController: NavHostController): OnboardingViewModel {
    val graphEntry = remember(this) { navController.getBackStackEntry<OnboardingRoute>() }
    return koinViewModel(viewModelStoreOwner = graphEntry)
}
