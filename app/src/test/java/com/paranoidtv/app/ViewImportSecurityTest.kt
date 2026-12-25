package com.paranoidtv.app

import com.paranoidtv.app.transfer.AutoConfigBundle
import com.paranoidtv.app.ui.ViewImportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewImportSecurityTest {

    @Test
    fun decodeBundleRejectsUnencryptedPlaintextPayload() {
        val unencryptedJson = """
            {
              "paranoid_bundle": 1,
              "name": "Jawny Pakiet",
              "default_mode": "vless_reality",
              "vps_uri": "vless://11111111-2222-3333-4444-555555555555@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&sid=ab12cd34&fp=chrome#VPS"
            }
        """.trimIndent()

        val res = AutoConfigBundle.decodeBundle(unencryptedJson, passphrase = null)
        assertTrue("Unencrypted bundle must be rejected", res.isFailure)
        val resWithPass = AutoConfigBundle.decodeBundle(unencryptedJson, passphrase = "ANYPASSWORD12")
        assertTrue("Unencrypted bundle must be rejected even with passphrase", resWithPass.isFailure)
    }

    @Test
    fun describeUriShowsHostWithoutPassphraseForDeepLinksAndFilenameForFiles() {
        val link = ViewImportHelper.describeUri("paranoid://vpn.example.org:8443/abcd1234abcd1234.pconf#SECRET123456")
        assertEquals(ViewImportHelper.SourceKind.DEEP_LINK, link?.kind)
        assertEquals("vpn.example.org:8443", link?.displayTarget)
        assertFalse(link!!.displayTarget.contains("SECRET123456"))

        val httpsLink = ViewImportHelper.describeUri("paranoids://my.server.test/slot.pconf#TOPSECRET")
        assertEquals(ViewImportHelper.SourceKind.DEEP_LINK, httpsLink?.kind)
        assertEquals("my.server.test", httpsLink?.displayTarget)

        val file = ViewImportHelper.describeUri("content://com.android.providers/doc/123", displayName = "wg-PL-10.conf")
        assertEquals(ViewImportHelper.SourceKind.FILE_URI, file?.kind)
        assertEquals("wg-PL-10.conf", file?.displayTarget)

        assertNull(ViewImportHelper.describeUri("https://example.com/index.html"))
    }

    @Test
    fun shouldHandleViewIntentPreventsReplayOnRecreateOrHistoryLaunch() {
        val uri = "paranoid://203.0.113.10:8443/abcd.pconf#CODE12345678"
        val sig = ViewImportHelper.intentSignature("android.intent.action.VIEW", uri)

        assertTrue(
            ViewImportHelper.shouldHandleViewIntent(
                action = "android.intent.action.VIEW",
                dataString = uri,
                launchedFromHistory = false,
                alreadyMarkedHandled = false,
                lastHandledSignature = null,
            ),
        )
        assertFalse(
            ViewImportHelper.shouldHandleViewIntent(
                action = "android.intent.action.VIEW",
                dataString = uri,
                launchedFromHistory = true,
                alreadyMarkedHandled = false,
                lastHandledSignature = null,
            ),
        )
        assertFalse(
            ViewImportHelper.shouldHandleViewIntent(
                action = "android.intent.action.VIEW",
                dataString = uri,
                launchedFromHistory = false,
                alreadyMarkedHandled = true,
                lastHandledSignature = null,
            ),
        )
        assertFalse(
            ViewImportHelper.shouldHandleViewIntent(
                action = "android.intent.action.VIEW",
                dataString = uri,
                launchedFromHistory = false,
                alreadyMarkedHandled = false,
                lastHandledSignature = sig,
            ),
        )
        // Sygnatura zapisywana w savedInstanceState jest skrótem SHA-256 i NIGDY nie zawiera kodu dostępu!
        assertFalse(sig!!.contains("CODE12345678"))
        assertEquals(64, sig.length)
    }

    @Test
    fun pendingImportStoreSurvivesRotationAndConsumesExactlyOnceWithoutLeakingCodeInLogs() {
        val store = ViewImportHelper.PendingImportStore<String>()
        val secretLink = "paranoids://vpn.example.org:8443/e923dba6548665e5.pconf#TOPSECRET999"
        store.setPending(secretLink)

        // Symulacja obrotu ekranu: ViewModel utrzymuje stan, dialog nadal widoczny
        assertEquals(secretLink, store.pending.value)

        // Jednorazowe potwierdzenie konsumuje akcję dokładnie raz (brak ponownego importu)
        assertEquals(secretLink, store.consumeOnce())
        assertNull(store.pending.value)
        assertNull(store.consumeOnce())

        // LogPrivacy nigdy nie zapisze kodu dostępu w logach
        com.paranoidtv.app.privacy.MemoryLogStore.clear()
        com.paranoidtv.app.privacy.MemoryLogStore.warn("Import failed for $secretLink")
        val logged = com.paranoidtv.app.privacy.MemoryLogStore.lines.value.last().message
        assertFalse(logged.contains("TOPSECRET999"))
        assertTrue(logged.contains("paranoids://<redacted>"))
    }
}
