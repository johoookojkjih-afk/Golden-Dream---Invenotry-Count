package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkMonitorTest {

    private fun createTracker(
        initialSignal: NetworkSignal?,
        activeSignalProvider: () -> NetworkSignal? = { initialSignal },
    ): Triple<ConnectivityStateTracker, MutableList<Runnable>, IntArray> {
        val scheduled = mutableListOf<Runnable>()
        val cancelCounts = IntArray(1)
        val tracker = ConnectivityStateTracker(
            initialSignal = initialSignal,
            scheduleGraceDrop = { runnable -> scheduled += runnable },
            cancelGraceDrop = { runnable ->
                scheduled.remove(runnable)
                cancelCounts[0]++
            },
        )
        tracker.bindActiveSignalProvider(activeSignalProvider)
        return Triple(tracker, scheduled, cancelCounts)
    }

    @Test
    fun `initial state is offline when airplane mode or no active network`() {
        val (tracker, _, _) = createTracker(initialSignal = null)
        assertFalse(tracker.isOnline.value)
    }

    @Test
    fun `initial state is offline when active network has INTERNET without VALIDATED`() {
        val (tracker, _, _) = createTracker(
            initialSignal = NetworkSignal(hasInternet = true, isValidated = false),
        )
        assertFalse(tracker.isOnline.value)
    }

    @Test
    fun `initial state is online when active network has INTERNET and VALIDATED`() {
        val (tracker, _, _) = createTracker(
            initialSignal = NetworkSignal(hasInternet = true, isValidated = true),
        )
        assertTrue(tracker.isOnline.value)
    }

    @Test
    fun `captive portal stays offline onAvailable and onCapabilitiesChanged without VALIDATED`() {
        var active: NetworkSignal? = null
        val (tracker, scheduled, _) = createTracker(initialSignal = null) { active }
        assertFalse(tracker.isOnline.value)

        val portal = NetworkSignal(hasInternet = true, isValidated = false)
        active = portal
        tracker.onAvailable("wifi-portal", portal)
        tracker.onCapabilitiesChanged("wifi-portal", portal)

        assertFalse(tracker.isOnline.value)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `normal wifi transitions cleanly from offline to online when VALIDATED arrives`() {
        var active: NetworkSignal? = null
        val (tracker, _, _) = createTracker(initialSignal = null) { active }
        assertFalse(tracker.isOnline.value)

        val unvalidated = NetworkSignal(hasInternet = true, isValidated = false)
        active = unvalidated
        tracker.onAvailable("wifi-1", unvalidated)
        assertFalse(tracker.isOnline.value)

        val validated = NetworkSignal(hasInternet = true, isValidated = true)
        active = validated
        tracker.onCapabilitiesChanged("wifi-1", validated)
        assertTrue(tracker.isOnline.value)
    }

    @Test
    fun `brief validation lag on working wifi does not flash offline`() {
        var active: NetworkSignal? = NetworkSignal(hasInternet = true, isValidated = true)
        val (tracker, scheduled, cancels) = createTracker(initialSignal = active) { active }
        assertTrue(tracker.isOnline.value)

        // VALIDATED lags briefly after connecting/switching to working Wi-Fi
        val unvalidated = NetworkSignal(hasInternet = true, isValidated = false)
        active = unvalidated
        tracker.onCapabilitiesChanged("wifi-1", unvalidated)

        assertTrue("UI must not flash offline during brief VALIDATED lag", tracker.isOnline.value)
        assertEquals(1, scheduled.size)

        // VALIDATED arrives before grace timer expires
        val validated = NetworkSignal(hasInternet = true, isValidated = true)
        active = validated
        tracker.onCapabilitiesChanged("wifi-1", validated)

        assertTrue(tracker.isOnline.value)
        assertTrue(scheduled.isEmpty())
        assertEquals(1, cancels[0])
    }

    @Test
    fun `persistent unvalidated network drops to offline once grace window expires`() {
        var active: NetworkSignal? = NetworkSignal(hasInternet = true, isValidated = true)
        val (tracker, scheduled, _) = createTracker(initialSignal = active) { active }
        assertTrue(tracker.isOnline.value)

        val unvalidated = NetworkSignal(hasInternet = true, isValidated = false)
        active = unvalidated
        tracker.onCapabilitiesChanged("wifi-1", unvalidated)
        assertTrue(tracker.isOnline.value)
        assertEquals(1, scheduled.size)

        // Simulate grace timeout firing while network is still unvalidated
        scheduled.first().run()
        assertFalse(tracker.isOnline.value)
    }

    @Test
    fun `losing all networks in airplane mode marks offline immediately`() {
        var active: NetworkSignal? = NetworkSignal(hasInternet = true, isValidated = true)
        val (tracker, scheduled, _) = createTracker(initialSignal = active) { active }
        tracker.onAvailable("wifi-1", active)
        assertTrue(tracker.isOnline.value)

        active = null
        tracker.onLost("wifi-1")
        assertFalse(tracker.isOnline.value)
        assertTrue(scheduled.isEmpty())
    }
}
