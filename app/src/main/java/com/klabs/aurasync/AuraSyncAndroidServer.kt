@file:Suppress("SpellCheckingInspection", "unused") // 🚀 FAANG UPGRADE: Silences Hinglish typos & unused warnings
package com.klabs.aurasync

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

// 🔥 THE ENTERPRISE ROUTER
// FIX: Changed default port from 8766 to 0 for True Dynamic Allocation
class AuraSyncAndroidServer(private val context: Context, port: Int = 0) : NanoHTTPD(port) {

    // UI ko update karne ke liye callback
    var onClipboardReceived: ((String) -> Unit)? = null

    // 🚀 FAANG UPGRADE: Stores the Muscle Port to share with Mac
    var companionMusclePort: Int = 0

    override fun serve(session: IHTTPSession): Response {
        // 📋 ROUTE 1: CLIPBOARD SYNC
        if (session.uri == "/clipboard" && session.method == Method.POST) {
            try {
                val map = HashMap<String, String>()
                session.parseBody(map)
                val receivedText = map["postData"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Payload Empty")

                // 🔥 ANDROID CLIPBOARD INJECTION
                CoroutineScope(Dispatchers.Main).launch {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("AuraSync Mac", receivedText)
                    clipboard.setPrimaryClip(clip)
                    onClipboardReceived?.invoke(receivedText)
                }
                return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Android Clipboard Updated!")

            } catch (e: Exception) {
                e.printStackTrace()
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
            }
        }

        // 🕹️ ROUTE 2: REVERSE TRIGGER (Interactive Notifications - Decline / Reply)
        else if (session.uri == "/trigger_action" && session.method == Method.POST) {
            try {
                val map = HashMap<String, String>()
                session.parseBody(map)
                val jsonString = map["postData"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Payload Empty")

                val json = JSONObject(jsonString)
                val actionId = json.optString("actionId", "")
                val replyText = json.optString("replyText", "") // Optional text

                if (actionId.isNotEmpty()) {
                    Log.d("KLabsServer", "⚡ Received Reverse Trigger from Mac: $actionId | Text: $replyText")

                    // 🚀 FAANG UPGRADE: Modern Kotlin 'ifEmpty' syntax
                    KLabsActionCache.executeAction(context, actionId, replyText.ifEmpty { null })

                    return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "Action Fired Successfully!")
                } else {
                    return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Missing Action ID")
                }

            } catch (e: Exception) {
                Log.e("KLabsServer", "❌ Trigger Action Failed: ${e.message}")
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error: ${e.message}")
            }
        }

        // 🌐 ROUTE 3: TITANIUM FALLBACK (Muscle Port Fetcher)
        else if (session.uri == "/get_muscle" && session.method == Method.GET) {
            val json = JSONObject()
            json.put("musclePort", companionMusclePort)
            // Respond with application/json so Mac parses it perfectly
            return newFixedLengthResponse(Response.Status.OK, "application/json", json.toString())
        }

        // If unknown route, return 404
        return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "AuraSync Android Node Ready")
    }

    // 🚀 DYNAMIC PORT FETCHER
    fun getAssignedPort(): Int {
        return this.listeningPort
    }
}