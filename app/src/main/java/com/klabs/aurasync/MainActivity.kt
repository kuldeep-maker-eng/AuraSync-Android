package com.klabs.aurasync

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.klabs.aurasync.ui.theme.AuraSyncTheme
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            val serviceIntent = Intent(this, AuraSyncService::class.java)
            ContextCompat.startForegroundService(this, serviceIntent)
        } catch (e: Exception) {
            Log.e("AuraSyncUI", "Failed to start background engine: ${e.message}")
        }

        setContent {
            AuraSyncTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A0A0C)
                ) {
                    AuraSyncMasterUI()
                }
            }
        }
    }
}

// 🛡️ SECURITY HELPER: Check OS Level Notification Access
fun hasNotificationAccess(context: Context): Boolean {
    val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledPackages.contains(context.packageName)
}

@Composable
fun AuraSyncMasterUI() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val radarIp by KLabsDiscoveryEngine.discoveredMacIp.collectAsState()
    val radarStatus by KLabsDiscoveryEngine.radarStatus.collectAsState()

    val isConnected = radarIp != null
    var isEngineActive by remember { mutableStateOf(true) }

    var versionTapCount by remember { mutableIntStateOf(0) }
    var showEasterEgg by remember { mutableStateOf(false) }

    // 🚀 THE WATCHER: Automatically updates UI when returning from Settings
    var isNotificationAccessGranted by remember { mutableStateOf(hasNotificationAccess(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isNotificationAccessGranted = hasNotificationAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(versionTapCount) {
        if (versionTapCount >= 7) {
            showEasterEgg = true
            delay(4.seconds)
            showEasterEgg = false
            versionTapCount = 0
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "AuraSync",
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFB085),
                fontFamily = FontFamily.Cursive,
                letterSpacing = 2.sp,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color(0xFFFFB085).copy(alpha = 0.4f),
                        offset = Offset(0f, 8f),
                        blurRadius = 15f
                    )
                )
            )
            Text(
                text = "Universal Bridge Ecosystem",
                color = Color.Gray,
                fontSize = 14.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.weight(0.8f))

            // THE AUTHENTIC NATIVE RADAR
            RadarView(isActive = isEngineActive, isLocked = isConnected)

            Spacer(modifier = Modifier.weight(0.8f))

            // 🛡️ ZERO-TRUST EDUCATIONAL UI: Aura-Notify Permission Card
            AnimatedVisibility(
                visible = !isNotificationAccessGranted,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1E1E24))
                        .padding(16.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = "🔔", fontSize = 24.sp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Aura-Notify (Mac Sync)",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "To push WhatsApp texts, OTPs, and alerts directly to your Mac, AuraSync needs Notification Access. Data stays 100% offline and encrypted.",
                            color = Color(0xFFAAAAAA),
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB085)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Enable Mac Sync", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(20.dp, RoundedCornerShape(28.dp), spotColor = Color(0xFFFFB085).copy(alpha = 0.1f))
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF16161A).copy(alpha = 0.9f))
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Radar Engine",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            // AUTHENTIC BREATHING DOT
                            val infiniteTransition = rememberInfiniteTransition(label = "dot_pulse")
                            val dotAlpha by infiniteTransition.animateFloat(
                                initialValue = 0.4f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1000, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "dot_alpha"
                            )

                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            !isEngineActive -> Color(0xFFFF3B30)
                                            isConnected -> Color(0xFF34C759)
                                            else -> Color(0xFFFFCC00)
                                        }
                                    )
                                    // Hardware acceleration for zero battery drain
                                    .graphicsLayer { alpha = if (isEngineActive) dotAlpha else 1f }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (!isEngineActive) "System Offline" else radarStatus,
                                color = Color(0xFFA0A0A5),
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Switch(
                        checked = isEngineActive,
                        onCheckedChange = { active ->
                            isEngineActive = active
                            if (active) KLabsDiscoveryEngine.startRadar(context)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFFFFB085),
                            uncheckedThumbColor = Color.DarkGray,
                            uncheckedTrackColor = Color(0xFF2C2C34)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "Version 1.0 (Phase 2 - Face)",
                color = Color.DarkGray,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { versionTapCount++ }
                    .padding(8.dp)
            )
        }

        AnimatedVisibility(
            visible = showEasterEgg,
            enter = fadeIn(tween(500)) + scaleIn(initialScale = 0.8f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)),
            exit = fadeOut(tween(600)) + scaleOut(targetScale = 1.1f, animationSpec = tween(600)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0A0C).copy(alpha = 0.95f))
                    .pointerInput(Unit) {}
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "💎", fontSize = 50.sp, modifier = Modifier.padding(bottom = 16.dp))
                    Text(text = "Architected with ❤️", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                    Text(
                        text = "by Kuldeep Saini",
                        color = Color(0xFFFFB085),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Cursive,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                        style = TextStyle(shadow = Shadow(color = Color(0xFFFFB085).copy(alpha = 0.6f), offset = Offset(0f, 0f), blurRadius = 30f))
                    )
                    Text(text = "God Mode Unlocked", color = Color.Gray, fontSize = 14.sp, letterSpacing = 4.sp, modifier = Modifier.padding(top = 32.dp))
                }
            }
        }
    }
}

// 📡 COMPONENT: AUTHENTIC NATIVE RADAR
@Composable
fun RadarView(isActive: Boolean, isLocked: Boolean) {
    val radarColor = if (isLocked) Color(0xFF34C759) else Color(0xFFFFB085)

    val infiniteTransition = rememberInfiniteTransition(label = "radar_anim")

    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_scale"
    )

    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_alpha"
    )

    Box(
        modifier = Modifier.size(280.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    // Hardware acceleration for the pulse!
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(CircleShape)
                    .background(radarColor)
            )
        }

        Box(
            modifier = Modifier
                .size(80.dp)
                .shadow(15.dp, CircleShape, spotColor = radarColor.copy(alpha = 0.5f))
                .clip(CircleShape)
                .background(Color(0xFF16161A))
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isLocked) "💻" else "📱",
                fontSize = 32.sp
            )
        }
    }
}