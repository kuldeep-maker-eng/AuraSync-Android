package com.klabs.aurasync

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

// 🧠 THE SMARTWATCH ENGINE CACHE (Upgraded for Remote Text Input)
data class CachedAction(
    val intent: PendingIntent,
    val remoteInputKey: String? // Holds the secret key to inject text into WhatsApp/Messages
)

object KLabsActionCache {
    private val actionMap = mutableMapOf<String, CachedAction>()
    private const val MAX_CACHE_SIZE = 20 // Prevents unbounded RAM usage

    fun saveAction(intent: PendingIntent, remoteInputKey: String?): String {
        if (actionMap.size >= MAX_CACHE_SIZE) {
            actionMap.keys.firstOrNull()?.let { actionMap.remove(it) }
        }
        val uniqueId = "ACTION_${UUID.randomUUID().toString().substring(0, 8)}"
        actionMap[uniqueId] = CachedAction(intent, remoteInputKey)
        return uniqueId
    }

    fun executeAction(context: Context, id: String, replyText: String?) {
        val cached = actionMap[id]
        if (cached == null) {
            Log.e("KLabsAction", "❌ Action ID $id expired or not found.")
            return
        }

        try {
            if (!replyText.isNullOrEmpty() && cached.remoteInputKey != null) {
                // 📝 TEXT INJECTION LOGIC: Pack the text into the RemoteInput bundle
                val fillInIntent = Intent()
                val bundle = Bundle()
                bundle.putCharSequence(cached.remoteInputKey, replyText)

                val remoteInput = android.app.RemoteInput.Builder(cached.remoteInputKey).build()
                android.app.RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, bundle)

                cached.intent.send(context, 0, fillInIntent)
                Log.d("KLabsAction", "🚀 Successfully triggered Reply Action with text!")
            } else {
                // 📞 STANDARD CLICK LOGIC: (Decline Call, Mark as Read, etc.)
                cached.intent.send()
                Log.d("KLabsAction", "🚀 Successfully triggered Standard Action: $id")
            }
        } catch (e: Exception) {
            Log.e("KLabsAction", "❌ Failed to trigger action: ${e.localizedMessage}")
        }
    }
}

@Suppress("SpellCheckingInspection")
class KLabsNotificationService : NotificationListenerService() {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .build()

    // 🛑 THE SMART FILTER
    private val blockedPackages = listOf(
        "android",
        "com.android.systemui",
        "com.google.android.inputmethod.latin",
        "com.android.providers.downloads",
        "com.android.vending",
        "com.klabs.aurasync"
    )

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d("KLabsNotify", "🛡️ KLabs Omni-Catcher (Ultimate Interactive) is ACTIVE!")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return

        val packageName = sbn.packageName
        val notification = sbn.notification

        if (blockedPackages.contains(packageName)) return

        val extras = notification.extras
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        var text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()

        if (text.isNullOrEmpty()) {
            text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            if (text.isNullOrEmpty()) {
                text = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim()
            }
        }

        // 📞 CALL DETECTION ENGINE
        val isIncomingCall = notification.category == Notification.CATEGORY_CALL ||
                (title?.contains("Incoming", ignoreCase = true) == true) ||
                (text?.contains("Incoming call", ignoreCase = true) == true) ||
                (text?.contains("Ringing", ignoreCase = true) == true) ||
                packageName.contains("dialer", ignoreCase = true)

        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 && !isIncomingCall) return

        val prefs = getSharedPreferences("AuraSyncPrefs", MODE_PRIVATE)
        val isAllowed = prefs.getBoolean("NOTIFY_SYNC_$packageName", true)
        if (!isAllowed) return

        if (extras.containsKey(Notification.EXTRA_MESSAGES)) {
            val messages = extras.getParcelableArrayCompat<Bundle>(Notification.EXTRA_MESSAGES)
            if (!messages.isNullOrEmpty()) {
                val lastMessage = messages.lastOrNull()
                val msgText = lastMessage?.getCharSequence("text")?.toString()?.trim()
                val senderPerson = lastMessage?.getParcelableCompat<android.app.Person>("sender_person")
                val senderName = senderPerson?.name?.toString()

                if (!msgText.isNullOrEmpty()) text = msgText
                if (!senderName.isNullOrEmpty()) title = senderName
            }
        }

        if (title.isNullOrEmpty() && text.isNullOrEmpty()) return

        val appName = try {
            val pm = applicationContext.packageManager
            val ai = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            packageName
        }

        // 🕹️ THE ACTION CACHER: Extract Reply/Decline Buttons & RemoteInput Keys
        val actionsArray = JSONArray()
        notification.actions?.forEach { action ->
            val actionTitle = action.title?.toString() ?: return@forEach
            val intent = action.actionIntent ?: return@forEach

            // Extract the RemoteInput key if this is a text reply button
            var remoteInputKey: String? = null
            action.remoteInputs?.firstOrNull()?.let { remoteInputKey = it.resultKey }

            val actionId = KLabsActionCache.saveAction(intent, remoteInputKey)

            val actionJson = JSONObject().apply {
                put("id", actionId)
                put("title", actionTitle)
            }
            actionsArray.put(actionJson)
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                var extractedBitmap: Bitmap? = null

                if (extras.containsKey(Notification.EXTRA_PICTURE)) {
                    val pic = extras.getParcelableCompat<Parcelable>(Notification.EXTRA_PICTURE)
                    if (pic is Bitmap) extractedBitmap = pic
                    else if (pic is android.graphics.drawable.Icon) extractedBitmap = drawableToBitmap(pic.loadDrawable(this@KLabsNotificationService))
                }

                if (extractedBitmap == null && extras.containsKey(Notification.EXTRA_MESSAGES)) {
                    val messages = extras.getParcelableArrayCompat<Bundle>(Notification.EXTRA_MESSAGES)
                    if (!messages.isNullOrEmpty()) {
                        val lastMessage = messages.lastOrNull()
                        val senderPerson = lastMessage?.getParcelableCompat<android.app.Person>("sender_person")
                        val icon = senderPerson?.icon
                        if (icon != null) {
                            extractedBitmap = drawableToBitmap(icon.loadDrawable(this@KLabsNotificationService))
                        }
                    }
                }

                if (extractedBitmap == null) {
                    val largeIcon = notification.getLargeIcon()
                    if (largeIcon != null) {
                        extractedBitmap = drawableToBitmap(largeIcon.loadDrawable(this@KLabsNotificationService))
                    } else {
                        @Suppress("DEPRECATION")
                        val legacyLargeIcon = extras.getParcelableCompat<Bitmap>(Notification.EXTRA_LARGE_ICON)
                        if (legacyLargeIcon != null) extractedBitmap = legacyLargeIcon
                    }
                }

                if (extractedBitmap == null) {
                    try {
                        val appIcon = packageManager.getApplicationIcon(packageName)
                        extractedBitmap = drawableToBitmap(appIcon)
                    } catch (e: Exception) {
                        Log.e("KLabsNotify", "Fallback App Icon extraction failed: ${e.message}")
                    }
                }

                var base64Image = ""
                if (extractedBitmap != null) {
                    try {
                        val scaledBitmap = extractedBitmap.scale(128, 128)
                        val outputStream = ByteArrayOutputStream()
                        scaledBitmap.compress(Bitmap.CompressFormat.PNG, 80, outputStream)
                        base64Image = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
                    } catch (e: Exception) {
                        Log.e("KLabsNotify", "Image compression failed: ${e.message}")
                    }
                }

                val actionUrl = resolveActionUrl(packageName, appName)

                // 🧠 ASSEMBLE JSON PAYLOAD
                val payload = JSONObject().apply {
                    put("appName", appName)
                    put("packageName", packageName)
                    put("title", title ?: appName)
                    put("body", text ?: "")
                    put("timestamp", sbn.postTime)
                    put("base64Image", base64Image)
                    put("actionUrl", actionUrl)
                    put("isCall", isIncomingCall) // 🚀 Explicit flag for Mac to handle Calls properly
                    put("interactiveActions", actionsArray)
                }

                Log.d("KLabsNotify", "📤 Intercepted: $appName -> $title | Actions: ${actionsArray.length()}")

                blastNotificationToMacBrain(payload.toString(), prefs.getString("targetMacIP", null), prefs.getInt("targetBrainPort", 0))

            } catch (e: Exception) {
                Log.e("KLabsNotify", "Background processing failed: ${e.localizedMessage}")
            }
        }
    }

    private fun blastNotificationToMacBrain(jsonPayload: String, macIp: String?, brainPort: Int) {
        if (macIp == null || brainPort == 0) return

        try {
            val url = "http://$macIp:$brainPort/notification"
            val body = jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(url)
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Log.d("KLabsNotify", "✅ Interactive Payload blasted successfully!")
                }
            }
        } catch (e: Exception) {
            Log.e("KLabsNotify", "❌ Failed to blast notification: ${e.localizedMessage}")
        }
    }

    private fun drawableToBitmap(drawable: Drawable?): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable) return drawable.bitmap

        return try {
            val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 1
            val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 1
            val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveActionUrl(packageName: String, appName: String): String {
        return when (packageName) {
            "com.whatsapp", "com.whatsapp.w4b" -> "whatsapp://"
            "com.linkedin.android" -> "https://www.linkedin.com/feed/"
            "org.telegram.messenger" -> "tg://"
            "com.google.android.gm" -> "https://mail.google.com"
            "com.slack" -> "slack://"
            "com.discord" -> "discord://"
            "com.instagram.android" -> "https://www.instagram.com/"
            "com.twitter.android", "com.twitter.android.lite" -> "https://twitter.com/"
            "com.facebook.katana" -> "https://www.facebook.com/"
            "com.google.android.apps.messaging" -> "https://messages.google.com/web/"
            "com.snapchat.android" -> "snapchat://"
            "com.netflix.mediaclient" -> "https://www.netflix.com/"
            "com.spotify.music" -> "spotify://"
            else -> {
                val safeAppName = appName.replace(" ", "+")
                "https://www.google.com/search?q=$safeAppName+web"
            }
        }
    }
}

// ==========================================
// 🛡️ FAANG UPGRADE: Modern API 33+ Extractor Engine
// ==========================================
private inline fun <reified T : Parcelable> Bundle.getParcelableCompat(key: String): T? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelable(key, T::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelable(key) as? T
    }
}

private inline fun <reified T : Parcelable> Bundle.getParcelableArrayCompat(key: String): Array<T>? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableArray(key, T::class.java)?.filterIsInstance<T>()?.toTypedArray()
    } else {
        @Suppress("DEPRECATION")
        getParcelableArray(key)?.filterIsInstance<T>()?.toTypedArray()
    }
}