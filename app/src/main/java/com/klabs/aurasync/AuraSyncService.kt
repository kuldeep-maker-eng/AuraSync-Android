package com.klabs.aurasync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.ServerSocket
import java.net.Socket

class AuraSyncService : Service() {

    companion object {
        private const val TAG = "AuraSyncCore"
        private const val ENGINE_NOTIF_ID = 1
        private const val CHANNEL_ID = "aurasync_engine_channel"
        private const val COMPLETION_CHANNEL_ID = "aurasync_transfer_complete"
    }

    private var isEngineRunning = false

    // 📡 THE RADAR BROADCASTER (NSD)
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundEngine()
        isEngineRunning = true

        Log.d(TAG, "🟢 [ENGINE] AuraSync Service Started!")

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val brainSocket = ServerSocket(0)
                val muscleSocket = ServerSocket(0)

                val actualBrainPort = brainSocket.localPort
                val actualMusclePort = muscleSocket.localPort

                Log.d(TAG, "🟢 [ENGINE] Dynamic Ports Secured -> Brain: $actualBrainPort | Muscle: $actualMusclePort")

                // 🚀 FAANG FIX: Brain ab Muscle ka port jaanta hai
                startBrainServer(brainSocket, actualMusclePort)
                startMuscleServer(muscleSocket)
                startNsdBroadcaster(actualBrainPort, actualMusclePort)
            } catch (e: Exception) {
                Log.e(TAG, "🔴 [ENGINE] Failed to bind dynamic sockets: ${e.message}")
            }
        }
    }

    // ==========================================
    // 📡 THE BEACON (NSD BROADCASTER)
    // ==========================================
    private fun startNsdBroadcaster(dynamicBrainPort: Int, dynamicMusclePort: Int) {
        nsdManager = getSystemService(NSD_SERVICE) as NsdManager

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "AuraSync_${Build.MODEL}"
            serviceType = "_aurasync._tcp"
            port = dynamicBrainPort

            setAttribute("device_name", Build.MODEL)
            setAttribute("brain_port", dynamicBrainPort.toString())
            setAttribute("muscle_port", dynamicMusclePort.toString())
        }

        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(registeredServiceInfo: NsdServiceInfo) {
                Log.d(TAG, "🟢 [NSD] Broadcasting AuraSync on ports (B:$dynamicBrainPort, M:$dynamicMusclePort) as ${registeredServiceInfo.serviceName}")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "🔴 [NSD] Broadcast Failed: Error Code $errorCode")
            }
            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                Log.d(TAG, "⚠️ [NSD] Service Unregistered.")
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "🔴 [NSD] Unregistration Failed: Error Code $errorCode")
            }
        }

        try {
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
        } catch (e: Exception) {
            Log.e(TAG, "🔴 [NSD] Setup Error: ${e.message}")
        }
    }

    // ==========================================
    // 🛡️ VIP FOREGROUND SERVICE
    // ==========================================
    @Suppress("LongLine")
    private fun startForegroundEngine() {
        val notificationManager = getSystemService(NotificationManager::class.java)

        val engineChannel = NotificationChannel(CHANNEL_ID, "AuraSync Mesh Engine", NotificationManager.IMPORTANCE_LOW)
        notificationManager?.createNotificationChannel(engineChannel)

        val completionChannel = NotificationChannel(COMPLETION_CHANNEL_ID, "AuraSync Transfers", NotificationManager.IMPORTANCE_HIGH)
        notificationManager?.createNotificationChannel(completionChannel)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AuraSync Core Active")
            .setContentText("Broadcasting Signal... 📡")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(ENGINE_NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ENGINE_NOTIF_ID, notification)
        }
    }

    private fun resetForegroundNotification() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AuraSync Core Active")
            .setContentText("Broadcasting Signal... 📡")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(ENGINE_NOTIF_ID, notification)
    }

    // ==========================================
    // 🧠 CHANNEL 1: THE BRAIN (Now handles Titanium Fallback)
    // ==========================================
    private fun startBrainServer(serverSocket: ServerSocket, musclePort: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Log.d(TAG, "📡 [BRAIN] Radar Active. Waiting on Port ${serverSocket.localPort}...")
                while (isEngineRunning) {
                    val client = serverSocket.accept()
                    handleBrainRequest(client, musclePort)
                }
            } catch (e: Exception) {
                Log.e(TAG, "🔴 [BRAIN] Server Error: ${e.message}")
            } finally {
                serverSocket.close()
            }
        }
    }

    private fun handleBrainRequest(socket: Socket, musclePort: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val inputStream = socket.getInputStream()
                val reader = inputStream.bufferedReader(Charsets.UTF_8)
                var line: String? = reader.readLine()
                var contentLength = 0
                val requestHeader = line ?: ""

                while (!line.isNullOrEmpty()) {
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                    }
                    line = reader.readLine()
                }

                // Only read body if contentLength > 0
                val bodyStr = if (contentLength > 0) {
                    val bodyChars = CharArray(contentLength)
                    reader.read(bodyChars, 0, contentLength)
                    String(bodyChars)
                } else {
                    ""
                }

                Log.d(TAG, "📥 [BRAIN] RAW REQUEST: $requestHeader")

                if (requestHeader.contains("POST /clipboard")) {
                    updateAndroidClipboard(bodyStr)
                    sendHttpResponse(socket, "200 OK", "Text Clipboard Synced!")
                }
                else if (requestHeader.contains("POST /handoff_url")) {
                    triggerDirectUrlOpen(bodyStr)
                    sendHttpResponse(socket, "200 OK", "Opening URL natively!")
                }
                else if (requestHeader.contains("POST /prepare")) {
                    sendHttpResponse(socket, "200 OK", "Legacy Prepare Ignored.")
                }
                // 🚀 TITANIUM FALLBACK API ROUTE
                else if (requestHeader.contains("GET /get_muscle")) {
                    val jsonResponse = "{\"musclePort\": $musclePort}"
                    sendHttpResponse(socket, "200 OK", jsonResponse, "application/json")
                    Log.d(TAG, "✅ [BRAIN] Sent Muscle Port ($musclePort) to Mac!")
                }
                else {
                    sendHttpResponse(socket, "404 Not Found", "AuraSync Android Router")
                }
            } catch (e: Exception) {
                Log.e(TAG, "🔴 [BRAIN] Request Error: ${e.message}")
            } finally {
                socket.close()
            }
        }
    }

    // 🚀 FAANG UPGRADE: Added dynamic Content-Type support for JSON replies
    private fun sendHttpResponse(socket: Socket, status: String, body: String, contentType: String = "text/plain") {
        val output = socket.getOutputStream()
        val response = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${body.length}\r\n\r\n$body"
        output.write(response.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun updateAndroidClipboard(text: String) {
        Handler(Looper.getMainLooper()).post {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("AuraSync Text", text)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(this, "📋 Mac Text Copied!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun triggerDirectUrlOpen(url: String) {
        Handler(Looper.getMainLooper()).post {
            try {
                val cleanUrl = url.replace(Regex("\\u0000"), "").trim()
                val intent = Intent(Intent.ACTION_VIEW, cleanUrl.toUri()).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "🔴 [ROUTER] Failed to open URL: ${e.message}")
            }
        }
    }

    // ==========================================
    // 💪 CHANNEL 2: THE UNIFIED MUSCLE STREAM (FAANG UPGRADE)
    // ==========================================
    private fun startMuscleServer(serverSocket: ServerSocket) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Log.d(TAG, "💪 [MUSCLE] Unified Catcher Ready on Port ${serverSocket.localPort}...")
                while (isEngineRunning) {
                    val client = serverSocket.accept()
                    receiveFileStream(client)
                }
            } catch (e: Exception) {
                Log.e(TAG, "🔴 [MUSCLE] Server Error: ${e.message}")
            } finally {
                serverSocket.close()
            }
        }
    }

    private fun receiveFileStream(socket: Socket) {
        CoroutineScope(Dispatchers.IO).launch {
            val notificationManager = getSystemService(NotificationManager::class.java)
            var outputStream: java.io.OutputStream? = null
            var fileUri: Uri? = null

            var isHeaderParsed = false
            var finalFileName = "unknown.data"
            var intentTag = "SAVE"
            var expectedFileSize = 0L

            try {
                val inputStream = socket.getInputStream()
                val resolver = contentResolver
                val buffer = ByteArray(4 * 1024 * 1024)
                var bytesRead: Int
                var totalBytes = 0L
                var lastPercentage = -1

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    if (!isHeaderParsed) {
                        var newlineIndex = -1
                        for (i in 0 until bytesRead) {
                            if (buffer[i] == '\n'.code.toByte()) {
                                newlineIndex = i
                                break
                            }
                        }

                        if (newlineIndex != -1) {
                            val headerBytes = buffer.copyOfRange(0, newlineIndex)
                            val headerString = String(headerBytes, Charsets.UTF_8)
                            isHeaderParsed = true

                            val parts = headerString.split("|||")
                            val rawName = parts.getOrNull(0) ?: "unknown.data"
                            expectedFileSize = parts.getOrNull(1)?.toLongOrNull() ?: 0L

                            if (rawName == "AURASYNC_CLIPBOARD_IMAGE") {
                                intentTag = "CLIPBOARD"
                                finalFileName = "aurasync_mac_clipboard_${System.currentTimeMillis()}.png"
                            } else if (rawName.startsWith("AUTO_")) {
                                intentTag = "AUTO"
                                finalFileName = rawName.removePrefix("AUTO_")
                            } else if (rawName.startsWith("SAVE_")) {
                                intentTag = "SAVE"
                                finalFileName = rawName.removePrefix("SAVE_")
                            } else {
                                intentTag = "SAVE"
                                finalFileName = rawName
                            }

                            Log.d(TAG, "🚀 [MUSCLE] Stream Matched: $finalFileName | Intent: $intentTag")

                            val contentValues = ContentValues().apply {
                                put(MediaStore.MediaColumns.DISPLAY_NAME, finalFileName)
                                put(MediaStore.MediaColumns.MIME_TYPE, getMimeType(finalFileName))
                                val folder = if (intentTag == "CLIPBOARD") Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
                                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/AuraSync")
                            }

                            fileUri = if (intentTag == "CLIPBOARD") {
                                resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                            } else {
                                resolver.insert(MediaStore.Files.getContentUri("external"), contentValues)
                            }

                            outputStream = fileUri?.let { resolver.openOutputStream(it) }

                            val dataLength = bytesRead - (newlineIndex + 1)
                            if (dataLength > 0) {
                                outputStream?.write(buffer, newlineIndex + 1, dataLength)
                                totalBytes += dataLength
                            }
                        } else {
                            Log.e(TAG, "🔴 [MUSCLE] Stream Corrupted! No Header Found.")
                            break
                        }
                    } else {
                        outputStream?.write(buffer, 0, bytesRead)
                        totalBytes += bytesRead

                        if (expectedFileSize > (100 * 1024 * 1024)) {
                            val percentage = ((totalBytes.toDouble() / expectedFileSize.toDouble()) * 100).toInt()
                            if (percentage > lastPercentage) {
                                lastPercentage = percentage
                                Log.d(TAG, "⚡ [MUSCLE PROGRESS] $percentage% Received...")
                                val progressNotification = Notification.Builder(this@AuraSyncService, CHANNEL_ID)
                                    .setContentTitle("AuraSync: Receiving File...")
                                    .setContentText("$finalFileName ($percentage%)")
                                    .setSmallIcon(android.R.drawable.stat_sys_download)
                                    .setProgress(100, percentage, false)
                                    .setOnlyAlertOnce(true)
                                    .build()
                                notificationManager?.notify(ENGINE_NOTIF_ID, progressNotification)
                            }
                        }
                    }
                }

                outputStream?.flush()
                Log.d(TAG, "✅ [MUSCLE] Download Complete! Total Size: $totalBytes bytes.")

            } catch (e: Exception) {
                Log.e(TAG, "🔴 [MUSCLE] Transfer Failed: ${e.message}")
            } finally {
                outputStream?.close()
                socket.close()
                resetForegroundNotification()

                if (fileUri != null && isHeaderParsed) {
                    if (intentTag == "CLIPBOARD") {
                        Handler(Looper.getMainLooper()).post {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newUri(contentResolver, "AuraSync Image", fileUri)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(this@AuraSyncService, "🖼️ Image from Mac Copied!", Toast.LENGTH_SHORT).show()
                        }
                    } else if (intentTag == "AUTO") {
                        Handler(Looper.getMainLooper()).post {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(fileUri, getMimeType(finalFileName))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                }
                                startActivity(intent)
                            } catch (e: Exception) {
                                Log.e(TAG, "🔴 [ACTION] Error: ${e.message}")
                            }
                        }
                    } else {
                        Handler(Looper.getMainLooper()).post {
                            try {
                                val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(fileUri, getMimeType(finalFileName))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                val notifId = System.currentTimeMillis().toInt()
                                val pendingIntent = PendingIntent.getActivity(
                                    this@AuraSyncService, notifId, openIntent,
                                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                                )
                                val completionNotif = Notification.Builder(this@AuraSyncService, COMPLETION_CHANNEL_ID)
                                    .setContentTitle("AuraSync Transfer 📥")
                                    .setContentText("Received: $finalFileName. Tap to open.")
                                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                                    .setAutoCancel(true)
                                    .setContentIntent(pendingIntent)
                                    .build()
                                notificationManager?.notify(notifId, completionNotif)
                            } catch (e: Exception) {
                                Log.e(TAG, "🔴 [NOTIF] Failed to push notification: ${e.message}")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun getMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "mp4" -> "video/mp4"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            else -> "*/*"
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isEngineRunning = false
        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (e: Exception) {
            Log.e(TAG, "🔴 [NSD] Teardown Error: ${e.message}")
        }
    }
}