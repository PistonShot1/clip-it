package co.quantyr.clipit.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 17 (API 37) puts local network access (mDNS, LAN sockets, and accepting
 * incoming TCP connections) behind the runtime permission ACCESS_LOCAL_NETWORK,
 * in the "Nearby devices" group, for apps that target API 37 or higher. Apps that
 * target 36 or lower keep implicit access through INTERNET.
 *
 * Everything is gated here so the app behaves the same today (targetSdk 35) and
 * keeps working once targetSdk is raised to 37.
 * https://developer.android.com/privacy-and-security/local-network-permission
 */
object LocalNetwork {
    /** Manifest.permission.ACCESS_LOCAL_NETWORK, spelled out until compileSdk is 37. */
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val API_37 = 37

    /** True when this device and this build require the runtime permission. */
    fun isRequired(context: Context): Boolean =
        Build.VERSION.SDK_INT >= API_37 && context.applicationInfo.targetSdkVersion >= API_37

    fun isGranted(context: Context): Boolean =
        !isRequired(context) || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
}
