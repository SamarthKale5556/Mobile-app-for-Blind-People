package com.example.blindassistcompanion.presentation.faces

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.blindassistcompanion.domain.model.FamilyMember
import com.example.blindassistcompanion.domain.usecase.DeleteFamilyMemberUseCase
import com.example.blindassistcompanion.domain.usecase.GetFamilyMembersUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FamilyDetailsViewModel @Inject constructor(
    private val getFamilyMembersUseCase: GetFamilyMembersUseCase,
    private val deleteFamilyMemberUseCase: DeleteFamilyMemberUseCase
) : ViewModel() {

    private val _memberUuid = MutableStateFlow<String?>(null)

    val familyMember: StateFlow<FamilyMember?> = combine(
        getFamilyMembersUseCase(),
        _memberUuid
    ) { members, uuid ->
        members.find { it.uuid == uuid }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun loadMember(uuid: String) {
        _memberUuid.value = uuid
    }

    fun deleteMember(onDeleted: () -> Unit) {
        val uuid = _memberUuid.value ?: return
        viewModelScope.launch {
            deleteFamilyMemberUseCase(uuid)
            onDeleted()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FamilyDetailsScreen(
    uuid: String,
    viewModel: FamilyDetailsViewModel,
    onNavigateBack: () -> Unit
) {
    val member by viewModel.familyMember.collectAsState()

    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(uuid) {
        viewModel.loadMember(uuid)
    }

    Scaffold(
        containerColor = Color(0xFF121212),
        topBar = {
            TopAppBar(
                title = { Text("Family Details", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { /* Handle Edit */ }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.White)
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFE57373))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF121212))
            )
        }
    ) { paddingValues ->
        if (member == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF3F51B5))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(100.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = member!!.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(text = member!!.relationship, color = Color.Gray, fontSize = 18.sp)
                
                if (member!!.emergencyPriority) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "🚨 EMERGENCY PRIORITY", color = Color(0xFFE57373), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(32.dp))

                Divider(color = Color.DarkGray)

                AnalyticsRow("Recognition Count", "${member!!.recognitionCount}")
                AnalyticsRow("Average Confidence", "${(member!!.averageConfidence * 100).toInt()}%")
                AnalyticsRow("Highest Confidence", "${(member!!.highestConfidence * 100).toInt()}%")
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("Delete ${member?.name}?") },
                text = { Text("This will permanently remove their face embedding from the device and the Raspberry Pi.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.deleteMember(onDeleted = onNavigateBack)
                        }
                    ) {
                        Text("Delete", color = Color(0xFFE57373))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text("Cancel", color = Color.Gray)
                    }
                },
                containerColor = Color(0xFF1E1E2C),
                titleContentColor = Color.White,
                textContentColor = Color.LightGray
            )
        }
    }
}

@Composable
fun AnalyticsRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color.Gray, fontSize = 16.sp)
        Text(text = value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
    Divider(color = Color.DarkGray)
}
