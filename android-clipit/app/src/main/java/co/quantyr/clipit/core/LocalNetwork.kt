package co.quantyr.clipit.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Android 17 (API 37) puts local network access (mDNS, LAN sockets, and accepting
 * incoming TCP connections) behind the runtime permission ACCESS_LOCAL_NETWORK,
 * in the "Nearby devices" group, for apps that target API 37 or higher. Apps that
 * target 36 or lower keep implicit access through INTERNET.
 *
 * In practice some devices already enforce it for apps that target 35 (NsdManager
 * throws "SecurityException: Missing local network permission"), so we ask on
 * every device on API 37+, and also on any device where the platform has
 * actually refused us (see [markBlocked]).
 * https://developer.android.com/privacy-and-security/local-network-permission
 */
object LocalNetwork {
    /** Manifest.permission.ACCESS_LOCAL_NETWORK, spelled out until compileSdk is 37. */
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val API_37 = 37

    private val _blocked = MutableStateFlow(false)

    /** True once the platform has refused local network access with a SecurityException. */
    val blocked: StateFlow<Boolean> = _blocked

    /** Called when mDNS or a LAN socket failed with a SecurityException. */
    fun markBlocked() { _blocked.value = true }

    /** True when this device requires the runtime permission. */
    @Suppress("UNUSED_PARAMETER")
    fun isRequired(context: Context): Boolean =
        Build.VERSION.SDK_INT >= API_37 || _blocked.value

    fun isGranted(context: Context): Boolean =
        !isRequired(context) || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}
