package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

internal data class NetworkSignal(
    val hasInternet: Boolean,
    val isValidated: Boolean,
)

internal class ConnectivityStateTracker(
    initialSignal: NetworkSignal?,
    private val scheduleGraceDrop: (Runnable) -> Unit,
    private val cancelGraceDrop: (Runnable) -> Unit,
) {
    private val lock = Any()
    private val trackedSignals = ConcurrentHashMap<Any, NetworkSignal>()
    private var pendingDropScheduled = false

    private val _isOnline = MutableStateFlow(initialSignal?.let { it.hasInternet && it.isValidated } == true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    val graceDropRunnable: Runnable = Runnable {
        synchronized(lock) {
            pendingDropScheduled = false
            if (!hasAnyValidatedLocked(activeSignalProvider())) {
                _isOnline.value = false
            }
        }
    }

    private var activeSignalProvider: () -> NetworkSignal? = { initialSignal }

    fun bindActiveSignalProvider(provider: () -> NetworkSignal?) {
        synchronized(lock) {
            activeSignalProvider = provider
        }
    }

    fun onAvailable(networkKey: Any, signal: NetworkSignal?) {
        synchronized(lock) {
            if (signal != null) {
                trackedSignals[networkKey] = signal
            }
            evaluateLocked(activeSignalProvider())
        }
    }

    fun onCapabilitiesChanged(networkKey: Any, signal: NetworkSignal) {
        synchronized(lock) {
            trackedSignals[networkKey] = signal
            evaluateLocked(activeSignalProvider())
        }
    }

    fun onLost(networkKey: Any) {
        synchronized(lock) {
            trackedSignals.remove(networkKey)
            evaluateLocked(activeSignalProvider())
        }
    }

    fun clear() {
        synchronized(lock) {
            cancelGraceDropLocked()
            trackedSignals.clear()
        }
    }

    private fun evaluateLocked(activeSignal: NetworkSignal?) {
        if (hasAnyValidatedLocked(activeSignal)) {
            cancelGraceDropLocked()
            _isOnline.value = true
        } else if (_isOnline.value && hasAnyInternetCandidateLocked(activeSignal)) {
            // While already online, brief loss of VALIDATED during network handoffs or probe lag
            // should not flash "Offline" immediately; drop only if validation stays absent.
            if (!pendingDropScheduled) {
                pendingDropScheduled = true
                scheduleGraceDrop(graceDropRunnable)
            }
        } else {
            cancelGraceDropLocked()
            _isOnline.value = false
        }
    }

    private fun cancelGraceDropLocked() {
        if (pendingDropScheduled) {
            cancelGraceDrop(graceDropRunnable)
            pendingDropScheduled = false
        }
    }

    private fun hasAnyValidatedLocked(activeSignal: NetworkSignal?): Boolean {
        if (activeSignal != null && activeSignal.hasInternet && activeSignal.isValidated) return true
        return trackedSignals.values.any { it.hasInternet && it.isValidated }
    }

    private fun hasAnyInternetCandidateLocked(activeSignal: NetworkSignal?): Boolean {
        if (activeSignal != null && activeSignal.hasInternet) return true
        return trackedSignals.values.any { it.hasInternet }
    }
}

class NetworkMonitor(
    context: Context,
    private val validationGraceMs: Long = DEFAULT_VALIDATION_GRACE_MS,
) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private val tracker = ConnectivityStateTracker(
        initialSignal = readActiveNetworkSignal(),
        scheduleGraceDrop = { runnable -> mainHandler.postDelayed(runnable, validationGraceMs) },
        cancelGraceDrop = { runnable -> mainHandler.removeCallbacks(runnable) },
    ).apply {
        bindActiveSignalProvider { readActiveNetworkSignal() }
    }

    val isOnline: StateFlow<Boolean> = tracker.isOnline

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val caps = try {
                connectivityManager.getNetworkCapabilities(network)
            } catch (_: Exception) {
                null
            }
            tracker.onAvailable(network, caps?.toNetworkSignal())
        }

        override fun onLost(network: Network) {
            tracker.onLost(network)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            tracker.onCapabilitiesChanged(network, networkCapabilities.toNetworkSignal())
        }
    }

    init {
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            // Retain evaluated active network state on registration errors
        }
    }

    private fun readActiveNetworkSignal(): NetworkSignal? {
        val active = try {
            connectivityManager.activeNetwork
        } catch (_: Exception) {
            null
        } ?: return null
        val caps = try {
            connectivityManager.getNetworkCapabilities(active)
        } catch (_: Exception) {
            null
        } ?: return null
        return caps.toNetworkSignal()
    }

    fun unregister() {
        tracker.clear()
        try {
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
            // Already unregistered
        }
    }

    companion object {
        const val DEFAULT_VALIDATION_GRACE_MS = 2_500L

        internal fun hasInternetCapability(capabilities: NetworkCapabilities?): Boolean =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        internal fun isValidatedInternet(capabilities: NetworkCapabilities?): Boolean =
            hasInternetCapability(capabilities) &&
                capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        private fun NetworkCapabilities.toNetworkSignal(): NetworkSignal = NetworkSignal(
            hasInternet = hasInternetCapability(this),
            isValidated = isValidatedInternet(this),
        )
    }
}
