package com.deathscoffer.szozsak.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Credential Manager calls both a player backing out and a refused app a cancellation; only the first is quiet. */
class GoogleSignInTest {
    @Test
    fun aPlayerBackingOutIsACancellation() {
        assertTrue(cancelledByPlayer("activity is cancelled by the user."))
        assertTrue(cancelledByPlayer("User canceled the selector"))
    }

    @Test
    fun aRefusedAppIsAFailure() {
        assertFalse(cancelledByPlayer("[16] Account reauth failed."))
        assertFalse(cancelledByPlayer(null))
    }
}
