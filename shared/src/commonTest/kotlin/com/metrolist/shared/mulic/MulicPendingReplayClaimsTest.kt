package com.metrolist.shared.mulic

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MulicPendingReplayClaimsTest {
    @Test
    fun reportHasOneOwnerUntilItMovesOnOrReleases() {
        val reporter = Any()
        val bridge = Any()
        try {
            assertTrue(MulicPendingReplayClaims.claim(reporter, "a"))
            assertFalse(MulicPendingReplayClaims.claim(bridge, "a"))
            assertTrue(MulicPendingReplayClaims.claim(bridge, "b"))

            assertTrue(MulicPendingReplayClaims.claim(reporter, "c"))
            assertTrue(MulicPendingReplayClaims.claim(bridge, "a"))

            MulicPendingReplayClaims.release(bridge)
            assertTrue(MulicPendingReplayClaims.claim(reporter, "a"))
        } finally {
            MulicPendingReplayClaims.release(reporter)
            MulicPendingReplayClaims.release(bridge)
        }
    }
}
