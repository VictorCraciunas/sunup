package dev.victorc.sunup.feature.friends.presentation

import kotlinx.datetime.TimeZone
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Needs FriendsRepository, SunriseSharing, AccountRepository, DuelRepository and DuelSync (syncModule);
 * Clock, DeckRepository, WakeAlarmRepository and LocalDuelRepository (dataModule); DuelCardSource (wakeUpModule).
 */
val friendsModule = module {
    single { FriendRequestsSeen() }
    viewModel {
        FriendsViewModel(
            friends = get(),
            account = get(),
            seen = get(),
            clock = get(),
            duels = get(),
            local = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
    viewModel { AddFriendViewModel(friends = get(), seen = get()) }
    viewModel { params -> InviteViewModel(code = params.get(), friends = get(), account = get(), seen = get()) }
    viewModel { FriendsGateViewModel(sharing = get(), duels = get()) }
    viewModel { params ->
        DuelResultViewModel(duelId = params.get(), duels = get(), clock = get(), timeZone = { TimeZone.currentSystemDefault() })
    }
    viewModel { params ->
        IncomingDuelViewModel(
            duelId = params.get(),
            duels = get(),
            local = get(),
            friends = get(),
            alarms = get(),
            seen = get(),
            clock = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
    viewModel { params ->
        ChallengeViewModel(
            friendId = params.get(0),
            friendName = params.get(1),
            // Positional: all three are strings, and the deck (Rematch) can be null.
            deckName = params.values.getOrNull(2) as String?,
            decks = get(),
            // The morning planner picks the cards (wakeUpModule).
            cards = get(),
            alarms = get(),
            duels = get(),
            local = get(),
            seen = get(),
            clock = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
    viewModel {
        FriendsDotViewModel(
            friends = get(),
            account = get(),
            seen = get(),
            clock = get(),
            duels = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
}
