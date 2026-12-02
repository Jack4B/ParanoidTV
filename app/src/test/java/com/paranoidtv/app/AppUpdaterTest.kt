package com.paranoidtv.app

import com.paranoidtv.app.update.AppUpdater
import org.junit.Assert.assertFalse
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
}
