package com.paranoidtv.app

import com.paranoidtv.app.transfer.AccessStatusChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessStatusCheckerTest {

    @Test
    fun derivesStatusUrlFromBundleSlotUrl() {
        assertEquals(
            "http://203.0.113.10:8443/status/5c6102bdf386477a.json",
            AccessStatusChecker.statusUrlFromBundleUrl("http://203.0.113.10:8443/5c6102bdf386477a.pconf"),
        )
        assertNull(AccessStatusChecker.statusUrlFromBundleUrl("http://203.0.113.10:8443/invalid.txt"))
    }

    @Test
    fun parsesActiveExpiredQuotaAndBlockedStatuses() {
        val active = AccessStatusChecker.parseJson(
            """{"status":"active","expires_at":"2027-01-02T08:20:49Z","traffic_used_gb":12.4,"traffic_limit_gb":500.0,"reason":null}""",
        )!!
        assertFalse(active.isBlockedOrExpired)
        assertEquals("Ważny do 02.01.2027 • 12.4 / 500 GB", active.activeSummaryOrNull())

        val expired = AccessStatusChecker.parseJson(
            """{"status":"expired","expires_at":"2026-01-01T00:00:00Z","traffic_used_gb":1.0,"traffic_limit_gb":0,"reason":"Okres testowy wygasł."}""",
        )!!
        assertTrue(expired.isBlockedOrExpired)
        assertEquals(AccessStatusChecker.State.EXPIRED, expired.state)
        assertEquals("Okres testowy wygasł.", expired.displayReason)

        val quota = AccessStatusChecker.parseJson(
            """{"status":"quota","expires_at":null,"traffic_used_gb":500.2,"traffic_limit_gb":500.0,"reason":null}""",
        )!!
        assertTrue(quota.isBlockedOrExpired)
        assertEquals(AccessStatusChecker.State.QUOTA, quota.state)
    }
}
