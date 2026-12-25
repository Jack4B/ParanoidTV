package com.paranoidtv.app.storage

import com.paranoidtv.app.model.WireGuardProfile
import com.paranoidtv.app.vpn.TunnelState
import com.paranoidtv.app.vpn.TunnelStateHolder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AtomicStateConcurrencyTest {

    @Test
    fun tunnelStateHolderUpdateIsAtomicAcrossThreads() {
        TunnelStateHolder.update { TunnelState(uplinkBytes = 0L) }
        val threads = 8
        val iterationsPerThread = 500
        val pool = Executors.newFixedThreadPool(threads)
        val startGate = CountDownLatch(1)
        val done = CountDownLatch(threads)

        repeat(threads) {
            pool.execute {
                startGate.await()
                repeat(iterationsPerThread) {
                    TunnelStateHolder.update { prev -> prev.copy(uplinkBytes = prev.uplinkBytes + 1L) }
                }
                done.countDown()
            }
        }
        startGate.countDown()
        done.await(15, TimeUnit.SECONDS)
        pool.shutdownNow()

        assertEquals((threads * iterationsPerThread).toLong(), TunnelStateHolder.current.uplinkBytes)
    }

    @Test
    fun secureStorageAddProfileIsAtomicAndDiskMatchesFinalStateOrder() {
        val backing = InMemorySharedPreferences()
        SecureStorage.initForTest(backing)

        val threads = 8
        val perThread = 20
        val pool = Executors.newFixedThreadPool(threads)
        val startGate = CountDownLatch(1)
        val done = CountDownLatch(threads)

        for (t in 0 until threads) {
            pool.execute {
                startGate.await()
                for (i in 0 until perThread) {
                    val idx = t * perThread + i
                    val profile = WireGuardProfile(
                        id = "id-$idx",
                        name = "Server-$idx",
                        privateKey = "priv-$idx",
                        addresses = listOf("10.2.0.2/32"),
                        publicKey = "pub-$idx",
                        endpointHost = "198.51.100.${(idx % 200) + 1}",
                        endpointPort = 51820,
                    )
                    SecureStorage.addProfile(profile, select = false)
                    SecureStorage.setMtu(1200 + (idx % 250))
                }
                done.countDown()
            }
        }
        startGate.countDown()
        done.await(15, TimeUnit.SECONDS)
        pool.shutdownNow()
        SecureStorage.flushDiskWritesForTest()

        val expectedCount = threads * perThread
        assertEquals(expectedCount, SecureStorage.current.profiles.size)

        // Odczyt z magazynu na dysku musi dokładnie odpowiadać końcowemu stanowi w pamięci
        val finalStateMtu = SecureStorage.current.mtu
        val finalStateIds = SecureStorage.current.profiles.map { it.id }.toSet()

        SecureStorage.initForTest(backing)
        assertEquals(expectedCount, SecureStorage.current.profiles.size)
        assertEquals(finalStateIds, SecureStorage.current.profiles.map { it.id }.toSet())
        assertEquals(finalStateMtu, SecureStorage.current.mtu)
    }
}
