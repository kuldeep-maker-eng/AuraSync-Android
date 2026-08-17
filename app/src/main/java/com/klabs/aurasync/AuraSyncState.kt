package com.klabs.aurasync

// Ye ek Singleton Object hai. Pura phone (UI, Background, Popups)
// Note: Asli bulletproof source of truth ab 'SharedPreferences' hai.
// Ye sirf fast UI updates aur temporary caching ke liye use hoga.
object AuraSyncState {

    var targetMacIP: String? = null

    var targetDeviceName: String? = null

    // 0 means dynamic/unassigned.
    // Purana hardcoded 8765 hata diya gaya hai taaki port conflicts na ho.
    var targetPort: Int = 0 // Brain Port

    var targetMusclePort: Int = 0 // Raw TCP Gigabit Port
}