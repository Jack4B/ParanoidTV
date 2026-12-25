package com.paranoidtv.app

import com.paranoidtv.app.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun semverComparisonHandlesPatchMinorMajorAndPrefix() {
        assertTrue(AppUpdater.isNewerSemver("0.5.3", "0.5.2"))
        assertTrue(AppUpdater.isNewerSemver("v0.5.3", "v0.5.1"))
        assertTrue(AppUpdater.isNewerSemver("0.10.0", "0.5.3"))
        assertTrue(AppUpdater.isNewerSemver("1.0.0", "0.9.9"))
        assertFalse(AppUpdater.isNewerSemver("0.5.3", "0.5.3"))
        assertFalse(AppUpdater.isNewerSemver("0.5.2", "0.5.3"))
    }

    @Test
    fun parsesReleaseTagFromRedirectAndBuildsApkAssetUrl() {
        assertEquals(
            "v0.7.0",
            AppUpdater.parseTagFromRedirectLocation("https://github.com/Jack4B/ParanoidTV/releases/tag/v0.7.0"),
        )
        assertNull(AppUpdater.parseTagFromRedirectLocation("https://github.com/Jack4B/ParanoidTV/releases"))

        val (mobName, mobUrl) = AppUpdater.buildDirectApkAsset("v0.7.0", isMobile = true)
        assertEquals("ParanoidVPN-v0.7.0-mobile.apk", mobName)
        assertEquals(
            "https://github.com/Jack4B/ParanoidTV/releases/download/v0.7.0/ParanoidVPN-v0.7.0-mobile.apk",
            mobUrl,
        )

        val (tvName, tvUrl) = AppUpdater.buildDirectApkAsset("v0.7.0", isMobile = false)
        assertEquals("ParanoidTV-v0.7.0-tv.apk", tvName)
        assertEquals(
            "https://github.com/Jack4B/ParanoidTV/releases/download/v0.7.0/ParanoidTV-v0.7.0-tv.apk",
            tvUrl,
        )
    }

    @Test
    fun buildConfigMatchesRelease071Metadata() {
        assertEquals("0.7.1", BuildConfig.VERSION_NAME)
        assertEquals(710, BuildConfig.VERSION_CODE)
        assertTrue(AppUpdater.isNewerSemver(BuildConfig.VERSION_NAME, "0.7.0"))
    }
}
