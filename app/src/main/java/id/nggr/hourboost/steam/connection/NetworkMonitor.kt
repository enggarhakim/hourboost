package id.nggr.hourboost.steam.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn

/** Follows the default network without polling. */
class NetworkMonitor(context: Context, scope: CoroutineScope) {

    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    private val changes = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(network.networkHandle)
            }

            override fun onLost(network: Network) {
                trySend(null)
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }

    /** A number for the current network, or null while offline. */
    @OptIn(FlowPreview::class)
    val network: StateFlow<Long?> = changes
        .debounce(SETTLE_MILLIS) // A switch from Wi-Fi to mobile data reports a short gap.
        .stateIn(scope, SharingStarted.Eagerly, connectivity.activeNetwork?.networkHandle)

    private companion object {
        const val SETTLE_MILLIS = 1_500L
    }
}
