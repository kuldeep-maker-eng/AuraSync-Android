package com.klabs.aurasync

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.net.toUri

class AuraSyncTrampolineActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            val actionType = intent.getStringExtra("ACTION_TYPE")

            // 🎬 LOGIC 1: Agar Mac se File (Photo/Video/PDF) aayi hai
            if (actionType == "OPEN_FILE") {
                val fileUriString = intent.getStringExtra("FILE_URI")
                val mimeType = intent.getStringExtra("MIME_TYPE") ?: "*/*"

                if (fileUriString != null) {
                    val fileUri = fileUriString.toUri()
                    val viewIntent = Intent(Intent.ACTION_VIEW)
                    viewIntent.setDataAndType(fileUri, mimeType)
                    viewIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION

                    try {
                        // Fire the Native Android App (VLC, Gallery, etc.)
                        startActivity(viewIntent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(this, "⚠️ No app installed to open this file type.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            // 🔗 LOGIC 2: Agar Mac se URL (YouTube/Safari Link) aaya hai
            else if (actionType == "OPEN_URL") {
                val urlString = intent.getStringExtra("URL_STRING")

                if (urlString != null) {
                    val browserIntent = Intent(Intent.ACTION_VIEW, urlString.toUri())
                    browserIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK

                    try {
                        // Fire Native Chrome / YouTube App
                        startActivity(browserIntent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(this, "⚠️ No browser found to open this link.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            // 💣 THE MAGIC: Instantly kill this transparent screen so the user never sees it!
            finish()
        }
    }
}