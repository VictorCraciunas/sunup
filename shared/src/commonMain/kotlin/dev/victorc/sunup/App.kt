package dev.victorc.sunup

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.victorc.sunup.core.designsystem.components.NavBarItem
import dev.victorc.sunup.core.designsystem.components.NavIcon
import dev.victorc.sunup.core.designsystem.components.SunupNavBar
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.PendingInvite
import dev.victorc.sunup.core.domain.learning.Game
import dev.victorc.sunup.feature.account.presentation.BackupChoiceAfterSignIn
import dev.victorc.sunup.feature.account.presentation.BackupWhenOpenedOrLeft
import dev.victorc.sunup.feature.account.presentation.PrivacyRoot
import dev.victorc.sunup.feature.account.presentation.ProfileSetupRoot
import dev.victorc.sunup.feature.account.presentation.SignInRoot
import dev.victorc.sunup.feature.account.presentation.YouRoot
import dev.victorc.sunup.feature.account.presentation.rememberBackupChoicePending
import dev.victorc.sunup.feature.alarms.presentation.AlarmEditorRoot
import dev.victorc.sunup.feature.alarms.presentation.AlarmListRoot
import dev.victorc.sunup.feature.alarms.presentation.HomeRoot
import dev.victorc.sunup.feature.decks.presentation.CardEditorRoot
import dev.victorc.sunup.feature.decks.presentation.DeckDetailRoot
import dev.victorc.sunup.feature.decks.presentation.DeckListRoot
import dev.victorc.sunup.feature.decks.presentation.GamePickerScreen
import dev.victorc.sunup.feature.decks.presentation.ImportRoot
import dev.victorc.sunup.feature.decks.presentation.NewDeckRoot
import dev.victorc.sunup.feature.friends.presentation.AddFriendRoot
import dev.victorc.sunup.feature.friends.presentation.ChallengeRoot
import dev.victorc.sunup.feature.friends.presentation.DuelResultRoot
import dev.victorc.sunup.feature.friends.presentation.FriendsWhenOpened
import dev.victorc.sunup.feature.friends.presentation.IncomingDuelRoot
import dev.victorc.sunup.feature.friends.presentation.FriendsRoot
import dev.victorc.sunup.feature.friends.presentation.InviteRoot
import dev.victorc.sunup.feature.friends.presentation.rememberFriendsDot
import dev.victorc.sunup.feature.onboarding.presentation.BackupChoiceRoute
import dev.victorc.sunup.feature.onboarding.presentation.OnboardingRoute
import dev.victorc.sunup.feature.onboarding.presentation.RestoreRoute
import dev.victorc.sunup.feature.onboarding.presentation.backupChoiceScreen
import dev.victorc.sunup.feature.onboarding.presentation.continueOnboarding
import dev.victorc.sunup.feature.onboarding.presentation.onboardingGraph
import dev.victorc.sunup.feature.onboarding.presentation.rememberOnboardingDone
import dev.victorc.sunup.feature.onboarding.presentation.restoreScreen
import dev.victorc.sunup.feature.progress.presentation.ProgressRoot
import kotlinx.serialization.Serializable

// Tabs (with the bottom bar)

/** The Alarm tab: Home. */
@Serializable
private data object HomeRoute

@Serializable
private data object DeckListRoute

@Serializable
private data object ProgressRoute

@Serializable
private data object FriendsRoute

// Inner screens

@Serializable
private data object AlarmListRoute

/** Null [alarmId]: a new alarm. */
@Serializable
private data class AlarmEditorRoute(val alarmId: String? = null)

@Serializable
private data object NewDeckRoute

@Serializable
private data object ImportRoute

@Serializable
private data class DeckRoute(val deckId: String)

@Serializable
private data class GamePickerRoute(val deckId: String)

/** [game] is a Game name; null [cardId] makes a new card. */
@Serializable
private data class CardRoute(val deckId: String, val game: String, val cardId: String? = null)

@Serializable
private data object TestBenchRoute

/** The optional Sunup account: sign in (M2, K3, K4), the profile (M3), You (M4), privacy (M6). */
@Serializable
private data object AccountRoute

/** Sign-in from the welcome screen's "I already have an account", before restore. */
@Serializable
private data object RestoreSignInRoute

@Serializable
private data object ProfileSetupRoute

@Serializable
private data object YouRoute

@Serializable
private data object PrivacyRoute

@Serializable
private data object AddFriendRoute

/** A friend's invite: from a link that opened the app, or a code typed in Add a friend. */
@Serializable
private data class InviteRoute(val code: String)

/** Challenge a friend for tomorrow; [deckName]: Rematch's deck. */
@Serializable
private data class ChallengeRoute(val friendId: String, val name: String, val deckName: String? = null)

@Serializable
private data class IncomingDuelRoute(val duelId: String)

@Serializable
private data class DuelResultRoute(val duelId: String)

/**
 * Root of the app: onboarding the first time, then the four tabs (Alarm, Decks, Progress,
 * Friends), their inner screens, and (Android debug) the test bench.
 *
 * @param testBench the debug test bench; when set, the alarm list links to it.
 * @param onPreviewMorning plays an alarm's morning as practice (Android: the ringing screen); null hides Home's preview button
 */
@Composable
fun App(
    testBench: (@Composable () -> Unit)? = null,
    onPreviewMorning: ((alarmId: String) -> Unit)? = null,
) {
    SunupTheme {
        // Until the settings file is read (a moment), just the background, so neither the
        // onboarding nor the alarm list flashes up by mistake.
        when (val onboardingDone = rememberOnboardingDone()) {
            null -> Box(Modifier.fillMaxSize().background(SunupTheme.colors.background))
            else -> {
                // Decided once: finishing onboarding navigates away by itself.
                val start: Any = remember { if (onboardingDone) HomeRoute else OnboardingRoute }
                SunupRoot(start, testBench, onPreviewMorning)
            }
        }
    }
}

@Composable
private fun SunupRoot(start: Any, testBench: (@Composable () -> Unit)?, onPreviewMorning: ((String) -> Unit)?) {
    // Signed in: what changed is sent to the account when the app is opened and when it is left.
    BackupWhenOpenedOrLeft()
    // This morning's wake-up note and duel play, if they didn't go out when the morning ended;
    // accepted duels come onto the phone.
    FriendsWhenOpened()
    val friendsDot = rememberFriendsDot()

    val navController = rememberNavController()

    // Signed in later (not on a new phone): if the account's backup came from another phone,
    // "Which one do you want to keep?" opens once the first backup check says so.
    var askAfterSignIn by remember { mutableStateOf(false) }
    BackupChoiceAfterSignIn(
        watching = askAfterSignIn,
        onWatched = { askAfterSignIn = false },
        onChoose = { navController.navigate(BackupChoiceRoute) { launchSingleTop = true } },
    )

    // An invite link opened the app: show that invite over whatever is open.
    val invite by PendingInvite.code.collectAsState()
    LaunchedEffect(invite) {
        val code = invite ?: return@LaunchedEffect
        PendingInvite.handled()
        navController.navigate(InviteRoute(code)) { launchSingleTop = true }
    }

    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onHome = destination?.hasRoute<HomeRoute>() == true
    val onDecks = destination?.hasRoute<DeckListRoute>() == true
    val onProgress = destination?.hasRoute<ProgressRoute>() == true
    val onFriends = destination?.hasRoute<FriendsRoute>() == true
    val showBar = onHome || onDecks || onProgress || onFriends

    Column(Modifier.fillMaxSize().background(SunupTheme.colors.background)) {
        Box(
            Modifier
                .weight(1f)
                // The bar takes the system navigation area; screens above it mustn't pad for it again.
                .then(if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) {
            SunupNavHost(navController, start, testBench, onPreviewMorning, onSignedIn = { askAfterSignIn = true })
        }
        if (showBar) {
            SunupNavBar(
                items = listOf(
                    NavBarItem("Alarm", NavIcon.ALARM, selected = onHome, onClick = { navController.switchTab(HomeRoute) }),
                    NavBarItem("Decks", NavIcon.DECKS, selected = onDecks, onClick = { navController.switchTab(DeckListRoute) }),
                    NavBarItem("Progress", NavIcon.PROGRESS, selected = onProgress, onClick = { navController.switchTab(ProgressRoute) }),
                    NavBarItem(
                        "Friends",
                        NavIcon.FRIENDS,
                        selected = onFriends,
                        onClick = { navController.switchTab(FriendsRoute) },
                        dot = friendsDot,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun SunupNavHost(
    navController: NavHostController,
    start: Any,
    testBench: (@Composable () -> Unit)?,
    onPreviewMorning: ((String) -> Unit)?,
    onSignedIn: () -> Unit,
) {
    // The account button opens the choice while the backup waits for it.
    val backupChoicePending = rememberBackupChoicePending()
    NavHost(navController = navController, startDestination = start) {
        onboardingGraph(
            navController,
            onHaveAccount = { navController.navigate(RestoreSignInRoute) },
        ) { openDecks ->
            // Onboarding is gone from the back stack: Back from Home leaves the app.
            navController.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
            if (openDecks) navController.switchTab(DeckListRoute)
        }

        // A new phone: sign in, then the backup comes back (welcome → sign-in → restore → Home).
        composable<RestoreSignInRoute> { entry ->
            SignInRoot(
                onDone = { navController.from(entry) { navigate(RestoreRoute) { popUpTo<RestoreSignInRoute> { inclusive = true } } } },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        restoreScreen(
            onFinished = { navController.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } } },
            onStartFresh = {
                // Back to the welcome screen, then on to the first run's questions.
                navController.popBackStack<RestoreRoute>(inclusive = true)
                navController.continueOnboarding()
            },
            onSignInAgain = { navController.navigate(RestoreSignInRoute) { popUpTo<RestoreRoute> { inclusive = true } } },
            onLeft = { navController.popBackStack<RestoreRoute>(inclusive = true) },
        )
        // Signed in later on a phone already set up: the account's backup or this phone's.
        backupChoiceScreen(onDone = { navController.popBackStack<BackupChoiceRoute>(inclusive = true) })

        composable<HomeRoute>(
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit,
        ) { entry ->
            HomeRoot(
                onOpenAlarms = { navController.from(entry) { navigate(AlarmListRoute) } },
                onNewAlarm = { navController.from(entry) { navigate(AlarmEditorRoute()) } },
                onOpenDeck = { id -> navController.from(entry) { navigate(DeckRoute(id)) } },
                onOpenDecks = { navController.switchTab(DeckListRoute) },
                onPreview = onPreviewMorning,
                onOpenAccount = { account -> navController.from(entry) { openAccount(account, backupChoicePending()) } },
                onOpenDuel = { duelId, incoming ->
                    navController.from(entry) { navigate(if (incoming) IncomingDuelRoute(duelId) else DuelResultRoute(duelId)) }
                },
            )
        }

        composable<AccountRoute> { entry ->
            SignInRoot(
                // Signed in: this screen is replaced, so Back from the next one goes Home. Opened
                // from an invite: back to the invite, which then shows the person.
                onDone = { needsProfile ->
                    navController.from(entry) {
                        onSignedIn()
                        if (needsProfile) {
                            navigate(ProfileSetupRoute) { popUpTo<AccountRoute> { inclusive = true } }
                        } else if (!popBackStack<InviteRoute>(inclusive = false)) {
                            navigate(YouRoute) { popUpTo<AccountRoute> { inclusive = true } }
                        }
                    }
                },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<ProfileSetupRoute> { entry ->
            ProfileSetupRoot(
                // An edit goes back to You; the first profile opens You in its place.
                onDone = { wasEdit ->
                    navController.from(entry) {
                        if (wasEdit) {
                            popBackStack()
                        } else if (!popBackStack<InviteRoute>(inclusive = false)) {
                            navigate(YouRoute) { popUpTo<ProfileSetupRoute> { inclusive = true } }
                        }
                    }
                },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<YouRoute> { entry ->
            YouRoot(
                onEditProfile = { navController.from(entry) { navigate(ProfileSetupRoute) } },
                onOpenPrivacy = { navController.from(entry) { navigate(PrivacyRoute) } },
                onClose = { navController.from(entry) { popBackStack() } },
                onChooseBackup = { navController.from(entry) { navigate(BackupChoiceRoute) } },
            )
        }
        composable<PrivacyRoute> { entry ->
            PrivacyRoot(onBack = { navController.from(entry) { popBackStack() } })
        }
        composable<AlarmListRoute> { entry ->
            AlarmListRoot(
                onOpenEditor = { id -> navController.from(entry) { navigate(AlarmEditorRoute(id)) } },
                onBack = { navController.from(entry) { popBackStack() } },
                onOpenTestBench = testBench?.let { { navController.from(entry) { navigate(TestBenchRoute) } } },
            )
        }
        composable<AlarmEditorRoute> { entry ->
            val route = entry.toRoute<AlarmEditorRoute>()
            AlarmEditorRoot(alarmId = route.alarmId, onClose = { navController.from(entry) { popBackStack() } })
        }

        composable<ProgressRoute>(
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit,
        ) {
            ProgressRoot()
        }

        composable<FriendsRoute>(
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit,
        ) { entry ->
            FriendsRoot(
                onAddFriend = { navController.from(entry) { navigate(AddFriendRoute) } },
                onOpenAccount = { account -> navController.from(entry) { openAccount(account, backupChoicePending()) } },
                onOpenIncoming = { duelId -> navController.from(entry) { navigate(IncomingDuelRoute(duelId)) } },
                onOpenChallenge = { friendId, name -> navController.from(entry) { navigate(ChallengeRoute(friendId, name)) } },
                onOpenResult = { duelId -> navController.from(entry) { navigate(DuelResultRoute(duelId)) } },
            )
        }
        composable<ChallengeRoute> { entry ->
            val route = entry.toRoute<ChallengeRoute>()
            ChallengeRoot(
                friendId = route.friendId,
                friendName = route.name,
                deckName = route.deckName,
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<IncomingDuelRoute> { entry ->
            val route = entry.toRoute<IncomingDuelRoute>()
            IncomingDuelRoot(duelId = route.duelId, onClose = { navController.from(entry) { popBackStack() } })
        }
        composable<DuelResultRoute> { entry ->
            val route = entry.toRoute<DuelResultRoute>()
            DuelResultRoot(
                duelId = route.duelId,
                // Rematch replaces the result: Back from the challenge goes where the result came from.
                onRematch = { friendId, name, deckName ->
                    navController.from(entry) {
                        navigate(ChallengeRoute(friendId, name, deckName)) { popUpTo<DuelResultRoute> { inclusive = true } }
                    }
                },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<AddFriendRoute> { entry ->
            AddFriendRoot(
                onOpenInvite = { code -> navController.from(entry) { navigate(InviteRoute(code)) } },
                onBack = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<InviteRoute> { entry ->
            val route = entry.toRoute<InviteRoute>()
            InviteRoot(
                code = route.code,
                onClose = { navController.from(entry) { popBackStack() } },
                onOpenAccount = { account -> navController.from(entry) { openAccount(account, backupChoicePending()) } },
            )
        }

        composable<DeckListRoute>(
            enterTransition = tabEnter,
            exitTransition = tabExit,
            popEnterTransition = tabEnter,
            popExitTransition = tabExit,
        ) { entry ->
            DeckListRoot(
                onOpenDeck = { id -> navController.from(entry) { navigate(DeckRoute(id)) } },
                onNewDeck = { navController.from(entry) { navigate(NewDeckRoute) } },
                onImport = { navController.from(entry) { navigate(ImportRoute) } },
            )
        }
        composable<ImportRoute> { entry ->
            ImportRoot(
                // The new deck replaces this screen, so Back goes to the deck list.
                onCreated = { id ->
                    navController.from(entry) { navigate(DeckRoute(id)) { popUpTo<ImportRoute> { inclusive = true } } }
                },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<NewDeckRoute> { entry ->
            NewDeckRoot(
                // The new deck replaces this screen, so Back goes to the deck list.
                onCreated = { id ->
                    navController.from(entry) { navigate(DeckRoute(id)) { popUpTo<NewDeckRoute> { inclusive = true } } }
                },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<DeckRoute> { entry ->
            val route = entry.toRoute<DeckRoute>()
            DeckDetailRoot(
                deckId = route.deckId,
                onAddCard = { id -> navController.from(entry) { navigate(GamePickerRoute(id)) } },
                onOpenCard = { id, game, cardId -> navController.from(entry) { navigate(CardRoute(id, game.name, cardId)) } },
                onClose = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<GamePickerRoute> { entry ->
            val route = entry.toRoute<GamePickerRoute>()
            GamePickerScreen(
                onPick = { game -> navController.from(entry) { navigate(CardRoute(route.deckId, game.name)) } },
                onBack = { navController.from(entry) { popBackStack() } },
            )
        }
        composable<CardRoute> { entry ->
            val route = entry.toRoute<CardRoute>()
            val game = Game.entries.firstOrNull { it.name == route.game } ?: Game.PICK_MEANING
            CardEditorRoot(
                deckId = route.deckId,
                game = game,
                cardId = route.cardId,
                // Back to the game picker, which is right behind a new card.
                onChangeGame = { navController.from(entry) { popBackStack() } },
                // Done: back to the deck, past the game picker.
                onClose = {
                    navController.from(entry) { if (!popBackStack<DeckRoute>(inclusive = false)) popBackStack() }
                },
            )
        }

        composable<TestBenchRoute> { entry ->
            TestBenchScreen(onBack = { navController.from(entry) { popBackStack() } }) { testBench?.invoke() }
        }
    }
}

/**
 * Runs [action] only while [entry]'s screen is still the one in front. Once the first tap has
 * started opening another screen (or going back), it no longer is, so a fast second tap on the
 * screen that's sliding away can't open a screen twice or go back two screens.
 */
private inline fun NavHostController.from(entry: NavBackStackEntry, action: NavHostController.() -> Unit) {
    if (currentBackStackEntry?.id == entry.id) action()
}

/**
 * Bottom bar tabs: one copy of each tab, and the tab keeps its place when you come back.
 * Home is always the bottom of the stack (the graph's start can be onboarding).
 */
private fun NavBackStackEntry.isTab(): Boolean =
    destination.hasRoute<HomeRoute>() ||
        destination.hasRoute<DeckListRoute>() ||
        destination.hasRoute<ProgressRoute>() ||
        destination.hasRoute<FriendsRoute>()

/**
 * The account screens, from wherever the account is offered (Home's avatar, Friends, an invite).
 * While the backup waits for "Which one do you want to keep?" ([choicePending]), that opens.
 */
private fun NavHostController.openAccount(account: AccountState, choicePending: Boolean) {
    when (account) {
        is AccountState.SignedIn -> navigate(if (choicePending) BackupChoiceRoute else YouRoute)
        // Signed in, but the profile was never finished.
        is AccountState.NeedsProfile -> navigate(ProfileSetupRoute)
        AccountState.SignedOut -> navigate(AccountRoute)
        AccountState.Unavailable -> Unit
    }
}

/**
 * Tab to tab is a quick fade, like a tab bar. Without this, iOS slides the new tab in like a
 * new page (half a second, the old one darkening), and Android fades slowly. Opening a screen
 * from a tab returns null here, so it keeps the platform's own page transition.
 */
private val tabEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition? =
    { if (initialState.isTab()) fadeIn(tween(TAB_FADE_MILLIS)) else null }

private val tabExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition? =
    { if (targetState.isTab()) fadeOut(tween(TAB_FADE_MILLIS)) else null }

private const val TAB_FADE_MILLIS = 120

private fun NavHostController.switchTab(route: Any) {
    navigate(route) {
        popUpTo<HomeRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

// Debug only: MainActivity passes the test bench. TODO: drop it before the first release.
@Composable
private fun TestBenchScreen(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SunupTheme.colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(SunupTheme.spacing.screen),
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        TextButton(onClick = onBack) { Text("‹ Back", color = SunupTheme.colors.indigo) }
        content()
    }
}
