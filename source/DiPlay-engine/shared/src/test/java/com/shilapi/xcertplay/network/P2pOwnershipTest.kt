package com.shilapi.xcertplay.network

import android.net.wifi.p2p.WifiP2pManager
import org.junit.Assert.*
import org.junit.Test

class P2pOwnershipTest {
    @Test fun reinstallWithoutPreferencesCanReclaimOnlyItsOwnNamespace() {
        val prefix = P2pOwnership.prefix("com.shihab.diplay", "device-user-signing-key-id")
        val ssid = prefix + "aB23"
        assertTrue(P2pOwnership.canReclaim(true, ssid, null, prefix))
        assertFalse(P2pOwnership.canReclaim(false, ssid, null, prefix))
        assertFalse(P2pOwnership.canReclaim(true, ssid, null, P2pOwnership.prefix("other.app", "device-user-signing-key-id")))
        assertFalse(P2pOwnership.canReclaim(true, ssid, null, P2pOwnership.prefix("com.shihab.diplay", "other-device")))
        assertTrue(ssid.length <= 32)
    }

    @Test fun legacyGroupNeedsExactRecordAndUnknownGroupsNeedExplicitReset() {
        val prefix = P2pOwnership.prefix("app", "id")
        assertTrue(P2pOwnership.canReclaim(true, "DIRECT-xcaB23", "DIRECT-xcaB23", prefix))
        assertFalse(P2pOwnership.canReclaim(true, "DIRECT-xcaB23", null, prefix))
        assertFalse(P2pOwnership.canReclaim(true, null, null, prefix))
        assertFalse(P2pOwnership.canReclaim(true, prefix + "", null, prefix))
        assertFalse(P2pOwnership.canReclaim(true, prefix + "aB23-extra", null, prefix))
    }

    @Test fun transientRemovalRejectionRechecksTheOwnerAndRetriesOnlyOnce() {
        for (reason in listOf(WifiP2pManager.BUSY, WifiP2pManager.ERROR)) {
            val calls = mutableListOf<String>()
            P2pOwnership.removeMatching("DIRECT-legacy", allowRetry = true, timeoutMillis = 2000,
                query = { reply -> calls += "query"; reply(true, "DIRECT-legacy") },
                remove = { reply -> calls += "remove"; reply(reason) })
            assertEquals(listOf("query", "remove", "query", "remove"), calls)
        }
    }

    @Test fun retryDoesNotRemoveReplacementOrClientEvenInTheSameNamespace() {
        val prefix = P2pOwnership.prefix("app", "id")
        val name = prefix + "aB23"
        for ((owner, current) in listOf(true to prefix + "cD45", false to name, true to null)) {
            var queries = 0
            var removals = 0
            P2pOwnership.removeMatching(name, allowRetry = true, timeoutMillis = 2000,
                query = { reply -> if (++queries == 1) reply(true, name) else reply(owner, current) },
                remove = { reply -> removals++; reply(WifiP2pManager.BUSY) })
            assertEquals(2, queries)
            assertEquals(1, removals)
        }
    }

    @Test fun successPermanentRefusalAndRetainedGroupHaveNoRetry() {
        for (reason in listOf(null, WifiP2pManager.P2P_UNSUPPORTED, WifiP2pManager.NO_PERMISSION,
            WifiP2pManager.ERROR)) {
            var queries = 0
            var removals = 0
            P2pOwnership.removeMatching("old", allowRetry = reason != WifiP2pManager.ERROR, timeoutMillis = 2000,
                query = { reply -> queries++; reply(true, "old") },
                remove = { reply -> removals++; reply(reason); reply(WifiP2pManager.BUSY) })
            assertEquals(1, queries)
            assertEquals(1, removals)
        }
    }

    @Test fun cancellationAndLateCallbacksCannotIssueRemovalOrRetry() {
        var removals = 0
        var lateInfo: ((Boolean, String?) -> Unit)? = null
        P2pOwnership.removeMatching("old", allowRetry = true, timeoutMillis = 50,
            query = { lateInfo = it }, remove = { removals++ })
        requireNotNull(lateInfo)(true, "old")
        var cancelled = false
        P2pOwnership.removeMatching("old", allowRetry = true, timeoutMillis = 2000,
            query = { reply -> cancelled = true; reply(true, "old") }, remove = { removals++ },
            cancelled = { cancelled })
        assertEquals(0, removals)

        var lateFailure: ((Int?) -> Unit)? = null
        P2pOwnership.removeMatching("old", allowRetry = true, timeoutMillis = 50,
            query = { reply -> reply(true, "old") }, remove = { removals++; lateFailure = it })
        requireNotNull(lateFailure)(WifiP2pManager.BUSY)
        assertEquals(1, removals)
    }

    @Test fun unknownIdentityAndFrameworkExceptionsNeverTriggerAnExtraRemoval() {
        var removals = 0
        for (name in listOf(null, "", "  ", "old")) {
            P2pOwnership.removeMatching(name, allowRetry = true, timeoutMillis = 2000,
                query = { reply -> reply(true, name) },
                remove = { removals++; throw IllegalStateException("channel closed") })
        }
        assertEquals(1, removals)
    }

    @Test fun interruptionStopsTheRetryAndPreservesTheInterruptFlag() {
        var queries = 0
        try {
            P2pOwnership.removeMatching("old", allowRetry = true, timeoutMillis = 2000,
                query = { reply -> queries++; reply(true, "old") },
                remove = { reply ->
                    reply(WifiP2pManager.ERROR)
                    Thread.currentThread().interrupt()
                })
            assertTrue(Thread.currentThread().isInterrupted)
            assertEquals(1, queries)
        } finally {
            Thread.interrupted()
        }
    }
}
