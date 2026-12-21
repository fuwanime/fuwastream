package com.fuwanime

import com.fuwanime.data.account.USERNAME_COOLDOWN_MS
import com.fuwanime.data.account.UsernameIssue
import com.fuwanime.data.account.usernameCooldownRemainingMs
import com.fuwanime.data.account.usernameIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Client-side pre-check and cooldown math for the username change dialog. */
class UsernameRulesTest {
    @Test fun lengthAndCharacterIssues() {
        assertEquals(UsernameIssue.LENGTH, usernameIssue("ab", "old"))
        assertEquals(UsernameIssue.LENGTH, usernameIssue("   ", "old"))
        assertEquals(UsernameIssue.LENGTH, usernameIssue("x".repeat(33), "old"))
        assertEquals(UsernameIssue.CHARS, usernameIssue("bad name", "old"))
        assertEquals(UsernameIssue.CHARS, usernameIssue("emoji😀", "old"))
        assertEquals(UsernameIssue.CHARS, usernameIssue("semua_ok!", "old"))
    }

    @Test fun validNamesPassAndSameNameIsFlagged() {
        assertNull(usernameIssue("new_name", "old"))
        assertNull(usernameIssue("  New.Name-1  ", "old"))
        assertNull(usernameIssue("abc", "old"))
        assertEquals(UsernameIssue.SAME, usernameIssue("old_name", "old_name"))
        assertEquals(UsernameIssue.SAME, usernameIssue("  old_name  ", "old_name"))
        // Case differences are a real change (the server treats them as one).
        assertNull(usernameIssue("Old_name", "old_name"))
    }

    @Test fun cooldownIsSevenDaysAndClampsAtZero() {
        assertEquals(604_800_000L, USERNAME_COOLDOWN_MS)
        assertEquals(0L, usernameCooldownRemainingMs(null, 5_000L))
        assertEquals(9_000_000L, usernameCooldownRemainingMs(10_000_000L, 1_000_000L))
        assertEquals(0L, usernameCooldownRemainingMs(10_000_000L, 10_000_000L))
        assertEquals(0L, usernameCooldownRemainingMs(10_000_000L, 20_000_000L))
    }
}
