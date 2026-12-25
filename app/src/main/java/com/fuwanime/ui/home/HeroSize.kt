package com.fuwanime.ui.home

/** Whether the hero shelf may auto-advance now: never under TalkBack/touch exploration, reduced motion, a drag, or with one item. */
fun heroAutoAdvance(itemCount: Int, userScrolling: Boolean, talkBackOn: Boolean, reduceMotion: Boolean): Boolean =
    itemCount > 1 && !userScrolling && !talkBackOn && !reduceMotion
