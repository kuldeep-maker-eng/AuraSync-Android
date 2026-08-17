package com.klabs.aurasync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Patterns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Socket
import java.util.concurrent.TimeUnit

class AuraSyncShareActivity : ComponentActivity() {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .build()

    private var macIp: String? = null
    private var brainPort: Int = 0
    private var musclePort: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())

        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        val prefs = getSharedPreferences("AuraSyncPrefs", MODE_PRIVATE)
        macIp = prefs.getString("targetMacIP", null)
        brainPort = prefs.getInt("targetBrainPort", 0)
        musclePort = prefs.getInt("targetMusclePort", 0)

        if (macIp == null || brainPort == 0 || musclePort == 0) {
            showError("AuraSync is not connected to Mac! Please open the app and scan first.")
            closeSeamlessly()
            return
        }

        val action = intent?.action
        val type = intent?.type

        if (action == Intent.ACTION_SEND) {
            if (type == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (sharedText != null) {
                    showSuccess("Blasting Text to Mac... 🚀")
                    blastTextToBrain(sharedText, macIp!!, brainPort)
                } else {
                    closeSeamlessly()
                }
            } else {
                val fileUri = intent?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
                if (fileUri != null) {
                    renderIntentSelectorUI(listOf(fileUri))
                } else {
                    showError("KLabs Error: Unsupported File Format!")
                    closeSeamlessly()
                }
            }
        } else if (action == Intent.ACTION_SEND_MULTIPLE) {
            val fileUris = intent?.let { IntentCompat.getParcelableArrayListExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
            if (!fileUris.isNullOrEmpty()) {
                renderIntentSelectorUI(fileUris)
            } else {
                closeSeamlessly()
            }
        } else {
            closeSeamlessly()
        }
    }

    private fun closeSeamlessly() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun renderIntentSelectorUI(fileUris: List<Uri>) {
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent
                ) {
                    var showSheet by remember { mutableStateOf(true) }
                    var isTransferring by remember { mutableStateOf(false) }
                    var progressText by remember { mutableStateOf("Preparing pipeline...") }

                    if (showSheet) {
                        ModalBottomSheet(
                            onDismissRequest = {
                                if (!isTransferring) {
                                    showSheet = false
                                    closeSeamlessly()
                                }
                            },
                            containerColor = Color(0xD9121212),
                            scrimColor = Color(0x66000000),
                            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("AuraSync Transfer", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("What do you want the Mac to do with ${if (fileUris.size > 1) "these files" else "this file"}?", fontSize = 15.sp, color = Color(0xFFAAAAAA))
                                Spacer(modifier = Modifier.height(32.dp))

                                if (isTransferring) {
                                    CircularProgressIndicator(color = Color(0xFFFF8C00), strokeWidth = 3.dp)
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(progressText, color = Color.White, fontWeight = FontWeight.Medium)
                                    Spacer(modifier = Modifier.height(24.dp))
                                } else {
                                    Button(
                                        onClick = {
                                            isTransferring = true
                                            progressText = "Blasting to Mac... 🚀"
                                            startTransferProcess(fileUris, "AUTO")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF8C00)),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().height(58.dp)
                                    ) {
                                        Text("Auto-Open 🚀", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    Button(
                                        onClick = {
                                            isTransferring = true
                                            progressText = "Saving to Mac... 📥"
                                            startTransferProcess(fileUris, "SAVE")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C2C2E)),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().height(58.dp)
                                    ) {
                                        Text("Just Save 📥", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.height(48.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startTransferProcess(fileUris: List<Uri>, intentTag: String) {
        CoroutineScope(Dispatchers.IO).launch {
            for (uri in fileUris) {
                blastFileToMacPipeline(uri, macIp!!, musclePort, intentTag)
            }
            showSuccess("✅ All Files Pipeline Complete!")
            withContext(Dispatchers.Main) { closeSeamlessly() }
        }
    }

    private fun extractUrl(text: String): String? {
        val matcher = Patterns.WEB_URL.matcher(text)
        if (matcher.find()) {
            val url = matcher.group()
            return if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        }
        return null
    }

    private fun blastTextToBrain(text: String, macIp: String, brainPort: Int) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val extractedUrl = extractUrl(text)
                val endpoint = if (extractedUrl != null) "/handoff_url" else "/clipboard"
                val payload = extractedUrl ?: text

                val url = "http://$macIp:$brainPort$endpoint"
                val requestBody = payload.toRequestBody("text/plain; charset=utf-8".toMediaType())
                val request = Request.Builder().url(url).post(requestBody).build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        showSuccess(if (extractedUrl != null) "🔗 Link Opened on Mac!" else "✅ Text Copied to Mac!")
                    }
                }
            } catch (_: Exception) {
                showError("KLabs Error: Mac offline or unreachable.")
            } finally {
                withContext(Dispatchers.Main) { closeSeamlessly() }
            }
        }
    }

    // =========================================================================
    // 💪 THE ARCHITECT'S UPGRADE: ASYNCHRONOUS PRODUCER-CONSUMER TCP PIPELINE
    // =========================================================================
    private suspend fun blastFileToMacPipeline(uri: Uri, macIp: String, musclePort: Int, intentTag: String) {
        try {
            val fileDetails = getFileDetails(uri)
            val originalFileName = fileDetails.first?.replace("\n", "")?.replace("\r", "") ?: ("AuraSync_File_${System.currentTimeMillis()}.dat")
            val fileSize = fileDetails.second
            val commandFileName = "${intentTag}_${originalFileName}"

            // 🔥 TCP Optimized Chunk: 256KB is the sweet spot for avoiding Router Buffer Bloat
            val chunkSize = 256 * 1024

            // 🧠 The "Pipe" connecting Disk IO and Network IO
            val channel = Channel<ByteArray>(capacity = 16) // Holds up to 4MB in RAM while waiting for network

            coroutineScope {
                Socket(macIp, musclePort).use { socket ->
                    socket.tcpNoDelay = true
                    socket.sendBufferSize = 2 * 1024 * 1024 // Network Card OS Buffer

                    val outputStream = socket.getOutputStream()

                    // 1. Send KLabs Header
                    val headerString = "$commandFileName|||$fileSize\n"
                    outputStream.write(headerString.toByteArray(Charsets.UTF_8))
                    outputStream.flush()

                    // 2. ⚡ DISK READER WORKER (Producer) -> Reads from SSD and throws into the Channel
                    val readerJob = launch(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use { rawInput ->
                            val buffer = ByteArray(chunkSize)
                            var bytesRead: Int
                            while (rawInput.read(buffer).also { bytesRead = it } != -1) {
                                // .copyOf() prevents data corruption due to reference overwriting
                                channel.send(buffer.copyOf(bytesRead))
                            }
                        }
                        channel.close() // Signal that reading is done
                    }

                    // 3. ⚡ NETWORK WRITER WORKER (Consumer) -> Picks from Channel and Blasts to Wi-Fi
                    val writerJob = launch(Dispatchers.IO) {
                        for (chunk in channel) {
                            outputStream.write(chunk)
                        }
                        outputStream.flush()
                    }

                    // Wait for both threads to finish their pipeline jobs
                    joinAll(readerJob, writerJob)
                }
            }
        } catch (e: Exception) {
            showError("Pipeline Broken: ${e.localizedMessage}")
        }
    }

    private fun getFileDetails(uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = 0L
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex != -1) name = cursor.getString(nameIndex)
                if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
            }
        }
        return Pair(name, size)
    }

    private fun showSuccess(msg: String) {
        CoroutineScope(Dispatchers.Main).launch { Toast.makeText(this@AuraSyncShareActivity, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun showError(msg: String) {
        CoroutineScope(Dispatchers.Main).launch { Toast.makeText(this@AuraSyncShareActivity, "❌ $msg", Toast.LENGTH_LONG).show() }
    }
}