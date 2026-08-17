package com.klabs.aurasync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

// 🔥 Singleton Object matching our Mac Architecture
object KLabsDiscoveryEngine {

    private const val TAG = "KLabsRadar"
    private const val SERVICE_TYPE = "_aurasync._tcp." // Strictly WITH dot for Android OS

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var appContext: Context? = null

    // Kept generically as Any? to prevent ClassNotFoundException on older Androids
    private var serviceInfoCallbackObj: Any? = null

    // 🔥 PURE LIVE STATES (Zero-Cache Policy Active for UI)
    private val _discoveredMacIp = MutableStateFlow<String?>(null)
    val discoveredMacIp: StateFlow<String?> = _discoveredMacIp.asStateFlow()

    private val _radarStatus = MutableStateFlow("Ready to connect...")
    val radarStatus: StateFlow<String> = _radarStatus.asStateFlow()

    // Live Dynamic Ports (Ready for Phase 2 UI Integration)
    @Suppress("unused")
    private val _macBrainPort = MutableStateFlow<Int?>(null)
    @Suppress("unused")
    val macBrainPort: StateFlow<Int?> = _macBrainPort.asStateFlow()

    @Suppress("unused")
    private val _macMusclePort = MutableStateFlow<Int?>(null)
    @Suppress("unused")
    val macMusclePort: StateFlow<Int?> = _macMusclePort.asStateFlow()

    // ==========================================
    // 📡 1. START THE ANDROID LIVE RADAR
    // ==========================================
    fun startRadar(context: Context) {
        if (discoveryListener != null) {
            Log.d(TAG, "⚠️ [RADAR] Already scanning. Ignoring duplicate request.")
            return
        }

        appContext = context.applicationContext
        _radarStatus.value = "Scanning for Mac... 📡"

        // 🧹 FLUSH UI CACHE
        _discoveredMacIp.value = null
        _macBrainPort.value = null
        _macMusclePort.value = null

        appContext?.getSharedPreferences("AuraSyncPrefs", Context.MODE_PRIVATE)?.edit { clear() }

        nsdManager = appContext?.getSystemService(Context.NSD_SERVICE) as NsdManager

        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "📡 [RADAR] Wi-Fi Scanner Active. Live Monitoring ON...")
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                Log.d(TAG, "🎯 [RADAR] Signal Detected: ${service.serviceName}")

                if (service.serviceName.contains("AuraSync") && !service.serviceName.contains(Build.MODEL)) {
                    Log.d(TAG, "✅ [RADAR] Mac Verified. Requesting exact IP and TXT Records...")
                    resolveMacIp(service)
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                Log.e(TAG, "⚠️ [RADAR] Signal Lost: ${service.serviceName}")
                if (!service.serviceName.contains(Build.MODEL)) {
                    _radarStatus.value = "Mac disconnected."
                    _discoveredMacIp.value = null
                    _macBrainPort.value = null
                    _macMusclePort.value = null

                    appContext?.getSharedPreferences("AuraSyncPrefs", Context.MODE_PRIVATE)?.edit { clear() }
                    Log.d(TAG, "🧹 [RADAR] Routing Table flushed. Waiting for Mac to reconnect...")
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                Log.d(TAG, "🛑 [RADAR] Scanner Offline.")
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(TAG, "🔴 [RADAR] Start Failed: $errorCode")
                stopRadar()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e(TAG, "🔴 [RADAR] Stop Failed: $errorCode")
            }
        }

        nsdManager?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
    }

    // ==========================================
    // 🔐 2. THE FAANG API 34 ROUTER (Zero Warnings)
    // ==========================================
    private fun resolveMacIp(service: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // 🔥 MODERN ANDROID 14+ : Continuous Service Callback
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    Log.e(TAG, "🔴 [RADAR] Info Callback Failed: $errorCode")
                }

                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    processResolvedService(serviceInfo)
                }

                override fun onServiceLost() {}
                override fun onServiceInfoCallbackUnregistered() {}
            }
            serviceInfoCallbackObj = callback
            nsdManager?.registerServiceInfoCallback(service, Executors.newSingleThreadExecutor(), callback)
        } else {
            // 🧱 LEGACY ANDROID (<14) : One-time Resolver
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.e(TAG, "🔴 [RADAR] Failed to translate Mac IP. Error: $errorCode")
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    processResolvedService(serviceInfo)
                }
            }
            @Suppress("DEPRECATION")
            nsdManager?.resolveService(service, resolveListener)
        }
    }

    // ==========================================
    // 🧠 3. EXTRACT TXT RECORDS & UPDATE UI
    // ==========================================
    private fun processResolvedService(serviceInfo: NsdServiceInfo) {
        // 🔥 FIX: serviceInfo.host is also deprecated in API 34. Using hostAddresses!
        val ip: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            serviceInfo.hostAddresses.firstOrNull { it.hostAddress?.contains(".") == true }?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            serviceInfo.host?.hostAddress
        }

        if (ip != null && ip.contains(".") && ip != "127.0.0.1") {
            var brainPort = 0
            var musclePort = 0
            var deviceName = "Mac"

            serviceInfo.attributes?.let { attributes ->
                attributes["brain_port"]?.let { bytes ->
                    String(bytes, Charsets.UTF_8).toIntOrNull()?.let { brainPort = it }
                }
                attributes["muscle_port"]?.let { bytes ->
                    String(bytes, Charsets.UTF_8).toIntOrNull()?.let { musclePort = it }
                }
                attributes["device_name"]?.let { bytes ->
                    deviceName = String(bytes, Charsets.UTF_8)
                }
            }

            if (brainPort > 0 && musclePort > 0) {
                Log.d(TAG, "🟢 [RADAR] LIVE LOCK ON: $deviceName | IP: $ip | Brain: $brainPort | Muscle: $musclePort")

                _discoveredMacIp.value = ip
                _macBrainPort.value = brainPort
                _macMusclePort.value = musclePort
                _radarStatus.value = "Connected"

                appContext?.getSharedPreferences("AuraSyncPrefs", Context.MODE_PRIVATE)?.edit {
                    putString("targetMacIP", ip)
                    putInt("targetBrainPort", brainPort)
                    putInt("targetMusclePort", musclePort)
                }
            } else {
                Log.e(TAG, "⚠️ [RADAR] Mac IP found, but TXT dynamic ports are missing!")
            }
        }
    }

    // ==========================================
    // 🛑 4. CLEANUP
    // ==========================================
    fun stopRadar() {
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                serviceInfoCallbackObj?.let {
                    nsdManager?.unregisterServiceInfoCallback(it as NsdManager.ServiceInfoCallback)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "⚠️ [RADAR] Cleanup Error: ${e.message}")
        } finally {
            discoveryListener = null
            serviceInfoCallbackObj = null
        }
    }
}