package dev.victorc.sunup.feature.wakeup.presentation

import dev.victorc.sunup.core.domain.duel.DuelCardSource
import dev.victorc.sunup.core.domain.learning.CardBuilder
import dev.victorc.sunup.core.geo.BundledGeoAtlasSource
import dev.victorc.sunup.core.geo.GeoAtlasSource
import dev.victorc.sunup.feature.wakeup.domain.WakeSessionPlanner
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Needs the repositories and Clock from the data module. */
val wakeUpModule = module {
    single { CardBuilder() }
    // One copy of the map in memory, read on first use.
    single<GeoAtlasSource> { BundledGeoAtlasSource() }
    factory { WakeSessionPlanner(decks = get(), notes = get(), reviews = get(), cards = get(), clock = get(), duels = get()) }
    // A duel's 3 cards are picked like morning cards (the Friends tab's Challenge screen).
    factory<DuelCardSource> { get<WakeSessionPlanner>() }
    viewModel { params ->
        WakeUpViewModel(
            alarmId = params.get(),
            planner = get(),
            alarms = get(),
            reviews = get(),
            sessions = get(),
            settings = get(),
            weather = get(),
            calendar = get(),
            scheduler = get(),
            atlasSource = get(),
            clock = get(),
            // Resolved only once the morning ended with the person up (syncModule).
            sunrises = lazy { get() },
            duels = get(),
            // Like sunrises: only once the duel was played.
            duelSync = lazy { get() },
        )
    }
}
