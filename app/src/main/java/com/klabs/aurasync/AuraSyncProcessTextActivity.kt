package com.klabs.aurasync

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class AuraSyncProcessTextActivity : ComponentActivity() {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .build()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Get the highlighted text from the OS
        val textToBlast = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()

        // 2. 🧠 Bulletproof Fetch: Get Mac's IP & Brain Port directly from SharedPreferences
        val prefs = getSharedPreferences("AuraSyncPrefs", Context.MODE_PRIVATE)
        val macIp = prefs.getString("targetMacIP", null)
        val targetBrainPort = prefs.getInt("targetBrainPort", 8766) // Default fallback if not found

        if (!textToBlast.isNullOrEmpty() && macIp != null) {
            Toast.makeText(this, "Blasting to Mac... 🚀", Toast.LENGTH_SHORT).show()

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    // Striking exactly on the dynamic Brain Port
                    val url = "http://$macIp:$targetBrainPort/clipboard"
                    val mediaType = "text/plain; charset=utf-8".toMediaType()
                    val requestBody = textToBlast.toRequestBody(mediaType)

                    val request = Request.Builder().url(url).post(requestBody).build()

                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            CoroutineScope(Dispatchers.Main).launch {
                                Toast.makeText(this@AuraSyncProcessTextActivity, "✅ Sent to Mac Clipboard!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } catch (e: Exception) {
                    CoroutineScope(Dispatchers.Main).launch {
                        Toast.makeText(this@AuraSyncProcessTextActivity, "❌ Mac offline or unreachable", Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    // Close this invisible activity immediately so user stays in their current app
                    finish()
                }
            }
        } else {
            Toast.makeText(this, "⚠️ AuraSync is not connected to Mac! Please open app to scan.", Toast.LENGTH_LONG).show()
            finish()
        }
    }
}