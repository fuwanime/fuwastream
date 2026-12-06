package com.fuwanime.ui.detail

/** What the Detail main button says; the screen maps it to a string resource. */
sealed interface DetailActionLabel {
    data class Continue(val number: String) : DetailActionLabel
    data class Watch(val number: String) : DetailActionLabel
    data object Loading : DetailActionLabel
}

fun detailActionLabel(resumeNumber: String?, targetNumber: String?): DetailActionLabel = when {
    resumeNumber != null -> DetailActionLabel.Continue(resumeNumber)
    targetNumber != null -> DetailActionLabel.Watch(targetNumber)
    else -> DetailActionLabel.Loading
}

enum class SplitMenuItem { Download, Restart, MarkWatched, MarkUnwatched, DefaultQuality }

/** Trailing-menu entries. Per-stream quality and external player need a resolved stream, so they stay in the player. */
fun splitMenuItems(hasTarget: Boolean, hasDownload: Boolean, hasProgress: Boolean, finished: Boolean): List<SplitMenuItem> = buildList {
    if (hasTarget) {
        if (!hasDownload) add(SplitMenuItem.Download)
        if (hasProgress) add(SplitMenuItem.Restart)
        add(if (finished) SplitMenuItem.MarkUnwatched else SplitMenuItem.MarkWatched)
    }
    add(SplitMenuItem.DefaultQuality)
}
