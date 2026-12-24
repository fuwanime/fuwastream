package com.fuwanime

import com.fuwanime.data.DEFAULT_SOURCE_ORDER
import com.fuwanime.data.byOrder
import com.fuwanime.data.sourceOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceOrderTest {
    @Test fun defaultPutsBestResolutionFirst() = assertEquals(listOf("opl", "od", "kr", "ak", "ab"), DEFAULT_SOURCE_ORDER)

    @Test fun nullOrBlankFallsBackToDefault() {
        assertEquals(DEFAULT_SOURCE_ORDER, sourceOrder(null))
        assertEquals(DEFAULT_SOURCE_ORDER, sourceOrder(""))
        assertEquals(DEFAULT_SOURCE_ORDER, sourceOrder(" , "))
    }

    @Test fun customOrderIsKept() = assertEquals(listOf("ak", "od", "kr", "opl", "ab"), sourceOrder("ak,od,kr"))

    @Test fun unknownAndDuplicateIdsAreDropped() = assertEquals(listOf("ak", "opl", "od", "kr", "ab"), sourceOrder("ak, xx ,ak"))

    @Test fun missingIdsAreAppendedInDefaultOrder() = assertEquals(listOf("kr", "opl", "od", "ak", "ab"), sourceOrder("kr"))

    @Test fun branchesFollowTheOrder() {
        val branches = listOf("od:" to 1, "kr:" to 2, "ak:" to 3)
        assertEquals(listOf(3, 1, 2), branches.byOrder(listOf("ak", "od", "kr")).map { it.second })
    }

    @Test fun missingBranchKeepsTheRestOrdered() {
        // A source the maintainer disabled has no branch at all; the others keep the user's order.
        val branches = listOf("od:" to 1, "ak:" to 3)
        assertEquals(listOf(3, 1), branches.byOrder(listOf("ak", "kr", "od")).map { it.second })
    }
}
