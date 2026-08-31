package com.example.blindassistcompanion.presentation.device

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.blindassistcompanion.presentation.dashboard.DashboardViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceStatusScreen(
    onNavigateBack: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val telemetry = uiState.telemetry

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Device Status", color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0B0B0F))
            )
        },
        containerColor = Color(0xFF0B0B0F)
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // General Info Card
            Card(
                modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFF1E1E2F), RoundedCornerShape(24.dp)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF13131D))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Hardware Specs", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Device model: Raspberry Pi Zero 2 W", color = Color(0xFF7E8494), fontSize = 14.sp)
                    Text("Firmware Version: ${telemetry?.firmwareVersion ?: "1.0"}", color = Color(0xFF7E8494), fontSize = 14.sp)
                    Text("Uptime: ${telemetry?.uptimeSeconds ?: 0}s", color = Color(0xFF7E8494), fontSize = 14.sp)
                }
            }

            // Diagnostics Cards
            Card(
                modifier = Modifier.fillMaxWidth().border(1.dp, Color(0xFF1E1E2F), RoundedCornerShape(24.dp)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF13131D))
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Components Health", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    
                    StatusRow("Camera", telemetry?.cameraStatus?.name ?: "UNKNOWN")
                    StatusRow("TOF Sensor", telemetry?.tofStatus?.name ?: "UNKNOWN")
                    StatusRow("Earbuds", telemetry?.earbudStatus?.name ?: "UNKNOWN")
                    StatusRow("AI Engine", telemetry?.aiEngineStatus?.name ?: "UNKNOWN")
                }
            }
        }
    }
}

@Composable
fun StatusRow(name: String, status: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, color = Color(0xFF7E8494), fontSize = 14.sp)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (status == "ACTIVE") Color(0xFF4CAF50).copy(alpha = 0.2f) else Color(0xFFEF5350).copy(alpha = 0.2f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(status, color = if (status == "ACTIVE") Color(0xFF4CAF50) else Color(0xFFEF5350), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
