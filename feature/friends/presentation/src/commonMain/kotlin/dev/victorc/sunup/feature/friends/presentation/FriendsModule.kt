package dev.victorc.sunup.feature.friends.presentation

import kotlinx.datetime.TimeZone
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Needs FriendsRepository, SunriseSharing and AccountRepository (syncModule), and Clock (dataModule). */
val friendsModule = module {
    single { FriendRequestsSeen() }
    viewModel {
        FriendsViewModel(
            friends = get(),
            account = get(),
            seen = get(),
            clock = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
    viewModel { AddFriendViewModel(friends = get(), seen = get()) }
    viewModel { params -> InviteViewModel(code = params.get(), friends = get(), account = get(), seen = get()) }
    viewModel { SunriseGateViewModel(sharing = get()) }
    viewModel {
        FriendsDotViewModel(
            friends = get(),
            account = get(),
            seen = get(),
            clock = get(),
            timeZone = { TimeZone.currentSystemDefault() },
        )
    }
}
