package com.example.blindassistcompanion.presentation.faces

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class AddFamilyViewModel : ViewModel() {
    private val _name = MutableStateFlow("")
    val name = _name.asStateFlow()

    private val _relationship = MutableStateFlow("")
    val relationship = _relationship.asStateFlow()

    private val _phoneNumber = MutableStateFlow("")
    val phoneNumber = _phoneNumber.asStateFlow()

    private val _emergencyPriority = MutableStateFlow(false)
    val emergencyPriority = _emergencyPriority.asStateFlow()

    fun updateName(newName: String) { _name.value = newName }
    fun updateRelationship(newRel: String) { _relationship.value = newRel }
    fun updatePhoneNumber(newPhone: String) { _phoneNumber.value = newPhone }
    fun updateEmergencyPriority(isEmergency: Boolean) { _emergencyPriority.value = isEmergency }

    fun generateSessionId(): String = UUID.randomUUID().toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFamilyScreen(
    viewModel: AddFamilyViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onNavigateBack: () -> Unit,
    onContinueToCamera: (String, String, String, String, Boolean) -> Unit
) {
    val name by viewModel.name.collectAsState()
    val relationship by viewModel.relationship.collectAsState()
    val phoneNumber by viewModel.phoneNumber.collectAsState()
    val emergencyPriority by viewModel.emergencyPriority.collectAsState()

    Scaffold(
        containerColor = Color(0xFF121212),
        topBar = {
            TopAppBar(
                title = { Text("Add Family Member", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF121212))
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            Text(
                text = "Enter details before scanning face.",
                color = Color.Gray,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = name,
                onValueChange = viewModel::updateName,
                label = { Text("Full Name", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF3F51B5),
                    unfocusedBorderColor = Color.DarkGray
                )
            )
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = relationship,
                onValueChange = viewModel::updateRelationship,
                label = { Text("Relationship (e.g., Mother, Brother)", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF3F51B5),
                    unfocusedBorderColor = Color.DarkGray
                )
            )
            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = phoneNumber,
                onValueChange = viewModel::updatePhoneNumber,
                label = { Text("Phone Number (Required for SOS)", color = Color.Gray) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF3F51B5),
                    unfocusedBorderColor = Color.DarkGray
                )
            )
            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "Emergency Priority", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(text = "Will interrupt standard navigation alerts", color = Color.Gray, fontSize = 12.sp)
                }
                Switch(
                    checked = emergencyPriority,
                    onCheckedChange = viewModel::updateEmergencyPriority,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFFE57373)
                    )
                )
            }
            
            Spacer(modifier = Modifier.weight(1f))

            val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { isGranted: Boolean ->
                if (isGranted) {
                    val sessionId = viewModel.generateSessionId()
                    onContinueToCamera(sessionId, name, relationship, phoneNumber, emergencyPriority)
                } else {
                    // Could show a snackbar or toast here in a real app
                }
            }

            Button(
                onClick = {
                    cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                enabled = name.isNotBlank() && relationship.isNotBlank() && phoneNumber.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3F51B5)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Continue to Face Scan", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
