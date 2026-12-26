package com.promagh.parent.ui

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Startup internet gate and automatic recovery while the gate screen is visible. */
internal class ParentConnectionGate(
    private val activity: Activity,
    private val onShowConnectionScreen: (Boolean) -> Unit,
    private val onConnectionReady: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var attempt = 0
    private var checking = false
    var isScreenVisible: Boolean = false
        private set
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        registerNetworkRecovery()
        runConnectionCheck()
    }

    private fun hasValidatedInternet(): Boolean {
        val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun registerNetworkRecovery() {
        if (networkCallback != null) return
        val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun scheduleRecoveryCheck() {
                if (!isScreenVisible || checking || !hasValidatedInternet()) return
                handler.removeCallbacks(recoveryRunnable)
                handler.postDelayed(recoveryRunnable, 650L)
            }
            override fun onAvailable(network: Network) = scheduleRecoveryCheck()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = scheduleRecoveryCheck()
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (_: Exception) {
            // Manual retry remains available if the platform cannot register the callback.
        }
    }

    private val recoveryRunnable = Runnable {
        if (isScreenVisible && !checking && hasValidatedInternet() &&
            !activity.isFinishing && !activity.isDestroyed
        ) {
            runConnectionCheck()
        }
    }

    private fun unregisterNetworkRecovery() {
        handler.removeCallbacks(recoveryRunnable)
        val callback = networkCallback ?: return
        try {
            (activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                ?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {}
        networkCallback = null
    }

    fun runConnectionCheck() {
        if (checking || activity.isFinishing || activity.isDestroyed) return
        checking = true
        val currentAttempt = ++attempt
        val startedAt = SystemClock.elapsedRealtime()
        isScreenVisible = true
        onShowConnectionScreen(true)
        handler.postDelayed({
            if (currentAttempt != attempt || activity.isFinishing || activity.isDestroyed) return@postDelayed
            checking = false
            if (hasValidatedInternet()) {
                isScreenVisible = false
                unregisterNetworkRecovery()
                onConnectionReady()
            } else {
                onShowConnectionScreen(false)
            }
        }, (3_000L - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0L))
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        unregisterNetworkRecovery()
        attempt++
    }
}
