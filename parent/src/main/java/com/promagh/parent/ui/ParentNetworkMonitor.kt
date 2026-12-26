package com.promagh.parent.ui

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.promagh.parent.camera.CameraDiagnostics

/** Observes Parent network changes and records them during a Live Camera session. */
internal class ParentNetworkMonitor(
    private val activity: Activity,
    private val isCameraSessionActive: () -> Boolean,
    private val describeNetwork: (NetworkCapabilities?) -> String
) {
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var observedNetwork: Network? = null
    private var networkDescription: String? = null

    fun register() {
        if (callback != null) return
        val manager = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = observedNetwork
                observedNetwork = network
                val description = describeNetwork(manager.getNetworkCapabilities(network))
                networkDescription = description
                if (isCameraSessionActive()) {
                    val event = if (previous != null && previous != network) "PARENT_NETWORK_CHANGED" else "PARENT_NETWORK_AVAILABLE"
                    CameraDiagnostics.record(activity, event, description)
                }
            }

            override fun onLost(network: Network) {
                if (observedNetwork == network) {
                    if (isCameraSessionActive()) {
                        CameraDiagnostics.record(activity, "PARENT_NETWORK_LOST", networkDescription ?: "jaringan default terputus")
                    }
                    observedNetwork = null
                    networkDescription = null
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (observedNetwork == network) {
                    val description = describeNetwork(capabilities)
                    if (description != networkDescription) {
                        networkDescription = description
                        if (isCameraSessionActive()) {
                            CameraDiagnostics.record(activity, "PARENT_NETWORK_CAPABILITIES", description)
                        }
                    }
                }
            }
        }
        try {
            manager.registerDefaultNetworkCallback(networkCallback)
            callback = networkCallback
        } catch (error: Exception) {
            CameraDiagnostics.record(activity, "PARENT_NETWORK_MONITOR_FAILED", error.localizedMessage ?: error.javaClass.simpleName)
        }
    }

    fun unregister() {
        val activeCallback = callback ?: return
        try {
            (activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                ?.unregisterNetworkCallback(activeCallback)
        } catch (_: Exception) {
        }
        callback = null
        observedNetwork = null
        networkDescription = null
    }
}
