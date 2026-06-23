package com.example.blindassistcompanion.presentation.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.blindassistcompanion.domain.model.ConnectionState
import com.example.blindassistcompanion.domain.model.DeviceCommand
import com.example.blindassistcompanion.domain.model.PiTelemetry

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    onNavigateToDeviceStatus: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAssistant: () -> Unit,
    onNavigateToFaces: () -> Unit,
    onNavigateToSos: (Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val sceneState by viewModel.sceneState.collectAsState()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.sosTriggerEvent.collect {
            onNavigateToSos(true)
        }
    }

    val permissionsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val recordAudioGranted = permissions[android.Manifest.permission.RECORD_AUDIO] ?: false
        if (recordAudioGranted) {
            viewModel.askAiAssistant()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF121212) // Dark theme background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                HeaderSection(uiState.connectionState)
                Spacer(modifier = Modifier.height(24.dp))

                if (uiState.connectionState is ConnectionState.Connected && uiState.telemetry != null) {
                    TelemetryGrid(uiState.telemetry!!)
                } else {
                    OfflineStateCard(uiState.connectionState)
                }

                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "QUICK ACTIONS",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                QuickActionsGrid(
                    onNavigateToDeviceStatus = onNavigateToDeviceStatus,
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToFaces = onNavigateToFaces,
                    onNavigateToSos = { onNavigateToSos(false) },
                    onTriggerAiAssistant = { 
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            permissionsLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.BLUETOOTH_CONNECT))
                        } else {
                            permissionsLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
                        }
                    },
                    onDescribeSurroundings = { viewModel.describeSurroundings() },
                    onRunDemo = { viewModel.runDemo() }
                )

                Spacer(modifier = Modifier.height(24.dp))
                if (uiState.telemetry?.lastAlert != null) {
                    Text(
                        text = "LAST ALERT",
                        color = Color.Gray,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LastAlertCard(alert = uiState.telemetry!!.lastAlert!!)
                }
            }

            if (sceneState !is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Idle) {
                SceneDescriptionOverlay(sceneState = sceneState) {
                    viewModel.resetSceneState()
                }
            }
        }
    }
}

@Composable
fun SceneDescriptionOverlay(
    sceneState: com.example.blindassistcompanion.domain.scene.SceneDescriptionState,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(enabled = sceneState is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Success || sceneState is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Error) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .padding(32.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2C)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (sceneState) {
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Listening -> {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = Color(0xFFE53935), modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Listening...", color = Color.White)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.ConnectingToCamera -> {
                        CircularProgressIndicator(color = Color(0xFF3F51B5))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Connecting to camera...", color = Color.White)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.FetchingImage -> {
                        CircularProgressIndicator(color = Color(0xFF3F51B5))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Capturing image...", color = Color.White)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.AnalyzingScene -> {
                        CircularProgressIndicator(color = Color(0xFF3F51B5))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Analyzing scene...", color = Color.White)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Speaking -> {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF4FC3F7), modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Speaking description...", color = Color.White)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Success -> {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.Green, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(sceneState.description, color = Color.White, fontSize = 16.sp)
                        Spacer(modifier = Modifier.height(24.dp))
                        Text("Tap to dismiss", color = Color.Gray, fontSize = 12.sp)
                    }
                    is com.example.blindassistcompanion.domain.scene.SceneDescriptionState.Error -> {
                        Icon(Icons.Default.Error, contentDescription = null, tint = Color(0xFFE57373), modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(sceneState.message, color = Color.White)
                        Spacer(modifier = Modifier.height(24.dp))
                        Text("Tap to dismiss", color = Color.Gray, fontSize = 12.sp)
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
fun HeaderSection(connectionState: ConnectionState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "Good morning \uD83D\uDC4B",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            val statusText = when (connectionState) {
                is ConnectionState.Connected -> "Device connected & ready"
                is ConnectionState.Connecting -> "Connecting to device..."
                is ConnectionState.Reconnecting -> "Reconnecting..."
                is ConnectionState.Scanning -> "Searching for device..."
                is ConnectionState.Disconnected -> "Device disconnected"
                is ConnectionState.Error -> "Connection error"
                else -> "Status unknown"
            }
            Text(
                text = statusText,
                color = Color.LightGray,
                fontSize = 14.sp
            )
        }
        Icon(
            imageVector = Icons.Default.Person,
            contentDescription = "Profile",
            tint = Color.White,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF3F51B5))
                .padding(8.dp)
        )
    }
}

@Composable
fun OfflineStateCard(state: ConnectionState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2C)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = Color(0xFFFFB74D),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            val message = when (state) {
                is ConnectionState.Error -> state.message
                else -> "Waiting for connection to Pi Zero 2W..."
            }
            Text(text = message, color = Color.White)
        }
    }
}

@Composable
fun TelemetryGrid(telemetry: PiTelemetry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2C)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.Green))
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Blind Assist Pi Zero", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(text = "✓ Connected", color = Color.Green, fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TelemetryItem(icon = Icons.Default.BatteryFull, value = "${telemetry.batteryPercent}%", label = "Battery")
                TelemetryItem(icon = Icons.Default.Videocam, value = telemetry.cameraStatus.name, label = "Camera")
                TelemetryItem(icon = Icons.Default.Sensors, value = telemetry.tofStatus.name, label = "ToF sensor")
                TelemetryItem(icon = Icons.Default.Bluetooth, value = telemetry.earbudStatus.name, label = "Bluetooth")
            }
        }
    }
}

@Composable
fun TelemetryItem(icon: ImageVector, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(imageVector = icon, contentDescription = label, tint = Color(0xFF4FC3F7))
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(text = label, color = Color.Gray, fontSize = 12.sp)
    }
}

@Composable
fun QuickActionsGrid(
    onNavigateToDeviceStatus: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onTriggerAiAssistant: () -> Unit,
    onNavigateToFaces: () -> Unit,
    onNavigateToSos: () -> Unit,
    onDescribeSurroundings: () -> Unit,
    onRunDemo: () -> Unit
) {
    val actions = listOf(
        QuickActionData("Add family member", "Face recognition", Icons.Default.GroupAdd, Color(0xFF7986CB), onNavigateToFaces),
        QuickActionData("Describe surroundings", "AI vision", Icons.Default.Visibility, Color(0xFF4DB6AC), onDescribeSurroundings),
        QuickActionData("Emergency SOS", "Alert contacts", Icons.Default.Warning, Color(0xFFE57373), onNavigateToSos),
        QuickActionData("Device status", "Pi diagnostics", Icons.Default.Memory, Color(0xFFFFB74D), onNavigateToDeviceStatus),
        QuickActionData("AI assistant", "Ask anything", Icons.Default.SmartToy, Color(0xFF64B5F6), onTriggerAiAssistant),
        QuickActionData("Settings", "Preferences", Icons.Default.Settings, Color(0xFF90A4AE), onNavigateToSettings),
        QuickActionData("Run Demo", "Evaluator mode", Icons.Default.PlayArrow, Color(0xFFBA68C8), onRunDemo)
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.height(350.dp)
    ) {
        items(actions) { action ->
            QuickActionCard(action)
        }
    }
}

data class QuickActionData(val title: String, val subtitle: String, val icon: ImageVector, val color: Color, val onClick: () -> Unit)

@Composable
fun QuickActionCard(data: QuickActionData) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp)
            .clickable { data.onClick() },
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2C)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = data.icon,
                contentDescription = data.title,
                tint = data.color,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(text = data.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(text = data.subtitle, color = Color.Gray, fontSize = 12.sp)
        }
    }
}

@Composable
fun LastAlertCard(alert: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2C2220)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Alert",
                tint = Color(0xFFFFB74D)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(text = alert, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(text = "Just now", color = Color.Gray, fontSize = 12.sp)
            }
        }
    }
}
