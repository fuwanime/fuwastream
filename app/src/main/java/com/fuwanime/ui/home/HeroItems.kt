package com.fuwanime.ui.home

import com.fuwanime.data.Anime
import com.fuwanime.data.local.WatchHistoryEntity

sealed interface HeroPage {
    /** Resume the most recent unfinished episode. */
    data class Continue(val entry: WatchHistoryEntity) : HeroPage
    /** A trending title; a tap opens its detail. */
    data class Spotlight(val anime: Anime) : HeroPage
}

/** [pages] for the hero carousel; [continueRemainder] is what the Continue row still shows (each item once). */
data class HeroItems(val pages: List<HeroPage>, val continueRemainder: List<HomeContinue>)

/**
 * Hero = the latest unfinished anime (if any) followed by up to [max] trending titles, skipping the one
 * already shown as the Continue page.
 */
fun heroItems(continueItems: List<HomeContinue>, trending: List<Anime>, max: Int = 5): HeroItems {
    val lead = continueItems.firstOrNull { it is HomeContinue.Anime && !it.entry.isFinished } as HomeContinue.Anime?
    val spotlight = trending.filter { it.id != lead?.entry?.animeId }.take(max).map { HeroPage.Spotlight(it) }
    return HeroItems(
        pages = listOfNotNull(lead?.let { HeroPage.Continue(it.entry) }) + spotlight,
        continueRemainder = continueItems.filter { it !== lead },
    )
}
