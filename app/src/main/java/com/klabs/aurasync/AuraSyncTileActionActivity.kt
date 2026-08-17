package com.klabs.aurasync

import android.app.ActivityManager
import android.content.ClipboardManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Socket
import java.util.concurrent.TimeUnit

class AuraSyncTileActionActivity : ComponentActivity() {

    private val httpClient = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).build()

    // Flag to prevent double execution
    private var isProcessed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // OS assigns window here. We wait for focus.
    }

    // 🔥 THIS REMAINS OUR ENTERPRISE FIX FOR ANDROID 10+ CLIPBOARD SECURITY
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isProcessed) {
            isProcessed = true
            processClipboard()
        }
    }

    private fun processClipboard() {
        // 🧠 Bulletproof Fetch: Get Mac's IP & Ports from SharedPreferences
        // FIX: Removed redundant Context. qualifier
        val prefs = getSharedPreferences("AuraSyncPrefs", MODE_PRIVATE)
        val macIp = prefs.getString("targetMacIP", null)
        val brainPort = prefs.getInt("targetBrainPort", 8766)
        val musclePort = prefs.getInt("targetMusclePort", 8768)

        if (macIp == null) {
            showToast("⚠️ AuraSync is not connected to Mac!")
            finish()
            return
        }

        // FIX: Removed redundant Context. qualifier
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        if (!clipboard.hasPrimaryClip() || clipboard.primaryClip == null) {
            showToast("⚠️ Clipboard is empty!")
            finish()
            return
        }

        val item = clipboard.primaryClip!!.getItemAt(0)
        val uri = item.uri
        val text = item.text?.toString()

        // 🕵️‍♂️ THE SMART ROUTER: Check if the clipboard contains an Image
        if (uri != null && contentResolver.getType(uri)?.startsWith("image/") == true) {
            showToast("Blasting Image to Mac... 🚀")
            blastClipboardImageToMacSync(uri, macIp, musclePort)
        }
        // If not an image, check if it's Text/URL
        else if (!text.isNullOrEmpty()) {
            showToast("Blasting Text to Mac... 🚀")
            blastClipboardTextToMac(text, macIp, brainPort)
        }
        else {
            showToast("⚠️ Unsupported clipboard content!")
            finish()
        }
    }

    // ==========================================
    // 📝 ACTION 1: SEND NORMAL TEXT (Brain Port)
    // ==========================================
    private fun blastClipboardTextToMac(textToBlast: String, macIp: String, brainPort: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Hitting the Dynamic Brain Port
                val url = "http://$macIp:$brainPort/clipboard"
                val mediaType = "text/plain; charset=utf-8".toMediaType()
                val requestBody = textToBlast.toRequestBody(mediaType)

                val request = Request.Builder().url(url).post(requestBody).build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) showToast("✅ Sent to Mac Clipboard!")
                }
            } catch (_: Exception) { // 🔥 FIX: Replaced unused parameter 'e' with '_'
                showToast("❌ Mac offline")
            } finally {
                finish() // Kill transparent UI
            }
        }
    }

    // ==========================================
    // 🖼️ ACTION 2: SEND IMAGE (UNIFIED TCP STREAM)
    // ==========================================
    private fun blastClipboardImageToMacSync(uri: Uri, macIp: String, musclePort: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            var socket: Socket? = null
            var bufferedInputStream: java.io.BufferedInputStream? = null
            var bufferedOutputStream: java.io.BufferedOutputStream? = null

            try {
                // 1. Calculate precise file size for the header
                val fileSize = getFileSize(uri)
                val headerString = "AURASYNC_CLIPBOARD_IMAGE|||$fileSize\n"

                // 2. Open Gigabit TCP Connection directly to Muscle Port
                socket = Socket(macIp, musclePort)
                socket.tcpNoDelay = true

                val rawOutput = socket.getOutputStream()
                bufferedOutputStream = java.io.BufferedOutputStream(rawOutput)

                // 3. Blast Header First
                val headerBytes = headerString.toByteArray(Charsets.UTF_8)
                bufferedOutputStream.write(headerBytes)

                // 4. Stream Raw Image Bytes directly after newline
                val rawInput = contentResolver.openInputStream(uri)
                if (rawInput != null) {
                    bufferedInputStream = java.io.BufferedInputStream(rawInput)
                    val smartBufferSize = calculateOptimalBufferSize()
                    val buffer = ByteArray(smartBufferSize)
                    var bytesRead: Int

                    while (bufferedInputStream.read(buffer).also { bytesRead = it } != -1) {
                        bufferedOutputStream.write(buffer, 0, bytesRead)
                    }
                    bufferedOutputStream.flush()
                    showToast("✅ Image is in Mac Clipboard!")
                }
            } catch (e: Exception) {
                showToast("❌ Transfer Failed: ${e.message}")
            } finally {
                bufferedInputStream?.close()
                bufferedOutputStream?.close()
                socket?.close()
                finish() // Kill transparent UI
            }
        }
    }

    // Helper to calculate exact file size for the Unified Stream Header
    private fun getFileSize(uri: Uri): Long {
        var size = 0L
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return size
    }

    // Smart Buffer logic to prevent RAM crash on older devices
    private fun calculateOptimalBufferSize(): Int {
        // FIX: Removed redundant Context. qualifier
        val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val totalRamGb = memoryInfo.totalMem / (1024 * 1024 * 1024.0)
        return when {
            totalRamGb < 3.0 -> 256 * 1024
            totalRamGb < 6.0 -> 1024 * 1024
            else -> 4 * 1024 * 1024
        }
    }

    private fun showToast(msg: String) {
        CoroutineScope(Dispatchers.Main).launch {
            Toast.makeText(this@AuraSyncTileActionActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }
}