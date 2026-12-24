package com.fuwanime.ui.schedule

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.fuwanime.ui.library.LibraryBody
import com.fuwanime.ui.library.sinkIntoList
import com.fuwanime.ui.theme.LocalAmoledBlack
import com.fuwanime.ui.theme.LocalMurasaki

/** Whether the purple at the top runs down into Library's darker one, which then holds the list: the app's own dark palette. */
@Composable
private fun scheduleSinks(): Boolean = LocalMurasaki.current && !LocalAmoledBlack.current

/** One gradient over the title ([from] 0) and the days ([to] 1), so the page has no edge where the list begins. */
@Composable
internal fun Modifier.scheduleSink(from: Float, to: Float): Modifier = if (scheduleSinks()) sinkIntoList(from, to) else this

@Composable
internal fun scheduleTabColor(): Color = if (scheduleSinks()) Color.Transparent else TabRowDefaults.primaryContainerColor

/** The line under the days would cut the gradient in two; the bar under the open day stays. */
@Composable
internal fun ScheduleTabDivider() {
    if (!scheduleSinks()) HorizontalDivider()
}

@Composable
internal fun SchedulePages(state: PagerState, page: @Composable PagerScope.(Int) -> Unit) {
    if (scheduleSinks()) {
        LibraryBody { HorizontalPager(state, Modifier.fillMaxSize(), pageContent = page) }
    } else {
        HorizontalPager(state, Modifier.fillMaxSize(), pageContent = page)
    }
}
