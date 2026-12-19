package com.cleanhome.tv.net

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class NetKind { WIFI, ETHERNET, OTHER, OFFLINE }

/** [ssid] needs the location permission (and location turned on); without it the pill just says "Wi-Fi". */
data class NetState(val kind: NetKind = NetKind.OFFLINE, val ssid: String? = null, val level: Int = 0)

class NetworkMonitor(private val context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val _state = MutableStateFlow(NetState())
    val state: StateFlow<NetState> = _state
    private var registered = false

    private fun onCaps(caps: NetworkCapabilities) {
        _state.value = safely("net caps", NetState(NetKind.OTHER)) { read(caps) }
    }

    private fun onLost() {
        _state.value = NetState(NetKind.OFFLINE)
    }

    /** Android 12+ needs FLAG_INCLUDE_LOCATION_INFO to see the SSID; that constructor doesn't exist before 12. */
    @RequiresApi(31)
    private inner class Callback31 : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onCaps(caps)
        override fun onLost(network: Network) = onLost()
    }

    private inner class CallbackLegacy : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onCaps(caps)
        override fun onLost(network: Network) = onLost()
    }

    private val callback: ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= 31) Callback31() else CallbackLegacy()

    fun start() {
        if (registered) return
        registered = safely("register network callback", false) { cm.registerDefaultNetworkCallback(callback); true }
        if (cm.activeNetwork == null) _state.value = NetState(NetKind.OFFLINE)
    }

    private fun read(caps: NetworkCapabilities): NetState = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetState(NetKind.ETHERNET)
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
            val info: WifiInfo? = if (Build.VERSION.SDK_INT >= 31) caps.transportInfo as? WifiInfo
            else @Suppress("DEPRECATION") wifi?.connectionInfo
            val rssi = info?.rssi ?: -127
            val level = safely("wifi level", 0) {
                if (Build.VERSION.SDK_INT >= 30) {
                    val max = wifi.maxSignalLevel.coerceAtLeast(1)
                    (wifi.calculateSignalLevel(rssi) * 4f / max).toInt()
                } else @Suppress("DEPRECATION") WifiManager.calculateSignalLevel(rssi, 5)
            }.coerceIn(0, 4)
            NetState(NetKind.WIFI, cleanSsid(info?.ssid), level)
        }
        else -> NetState(NetKind.OTHER)
    }

    fun hasLocationPermission() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locationEnabled() = safely("location enabled", false) {
        context.getSystemService(LocationManager::class.java).isLocationEnabled
    }

    companion object {
        fun cleanSsid(raw: String?): String? {
            val s = raw?.trim()?.removeSurrounding("\"") ?: return null
            return s.takeUnless { it.isEmpty() || it == "<unknown ssid>" }
        }
    }
}
