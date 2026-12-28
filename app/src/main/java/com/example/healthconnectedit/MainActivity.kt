/*
* Copyright 2026 Tomas Brabec
*
* Licensed under the Apache License, Version 2.0 (the "License");
* you may not use this file except in compliance with the License.
* You may obtain a copy of the License at
*
*     http://apache.org
*
* Unless required by applicable law or agreed to in writing, software
* distributed under the License is distributed on an "AS IS" BASIS,
* WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
* See the License for the specific language governing permissions and
* limitations under the License.
*/

// Code generated and maintained with AI assistance

package com.example.healthconnectedit

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class StagedWeight(
    val original: WeightRecord,
    initialKg: Double = original.weight.inKilograms,
    initialTime: Instant = original.time
) {
    var currentKg by mutableDoubleStateOf(initialKg)
    var currentTime by mutableStateOf(initialTime)
    var isDeleted by mutableStateOf(false)

    val isModified: Boolean
    get() = !isDeleted && (currentKg != original.weight.inKilograms || currentTime != original.time)
}

enum class RecordCategoryTab(val title: String) {
    FITNESS("Fitness & Wellness"),
    MEDICAL("Medical Records")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val healthConnectClient = HealthConnectClient.getOrCreate(this)
        setContent {
            MaterialTheme {
                HealthConnectEditApp(
                    client = healthConnectClient,
                    appPackageName = packageName
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthConnectEditApp(
    client: HealthConnectClient,
    appPackageName: String
) {
    var selectedTab by remember { mutableStateOf(RecordCategoryTab.FITNESS) }

    // Triggers incremented when top bar actions are tapped, allowing the active tab to react
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var seedTrigger by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Text("HealthConnectEdit", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { refreshTrigger++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload from HC")
                        }
                        IconButton(onClick = { seedTrigger++ }) {
                            Icon(Icons.Default.Add, contentDescription = "Seed Sample")
                        }
                    }
                )
                PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                    RecordCategoryTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            text = { Text(tab.title) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                RecordCategoryTab.FITNESS -> {
                    WeightRecordsScreen(
                        client = client,
                        appPackageName = appPackageName,
                        refreshTrigger = refreshTrigger,
                        seedTrigger = seedTrigger
                    )
                }
                RecordCategoryTab.MEDICAL -> {
                    MedicalRecordsScreen(
                        refreshTrigger = refreshTrigger,
                        seedTrigger = seedTrigger
                    )
                }
            }
        }
    }
}


@Composable
fun MedicalRecordsScreen(
    refreshTrigger: Int,
    seedTrigger: Int
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Medical Records (PHR) — Ready for implementation",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text("No medical records loaded yet.")
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightRecordsScreen(
    client: HealthConnectClient,
    appPackageName: String,
    refreshTrigger: Int,
    seedTrigger: Int
) {
    val scope = rememberCoroutineScope()

    var statusText by remember { mutableStateOf("Initializing Health Connect...") }
    val stagedRecords = remember { mutableStateListOf<StagedWeight>() }
    var editingRecord by remember { mutableStateOf<StagedWeight?>(null) }
    var showConfirmSyncDialog by remember { mutableStateOf(false) }

    val permissions = remember {
        setOf(
            HealthPermission.getReadPermission(WeightRecord::class),
            HealthPermission.getWritePermission(WeightRecord::class),
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        )
    }

    suspend fun loadRecords() {
        try {
            val allRecords = mutableListOf<WeightRecord>()
            var pageToken: String? = null

            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = WeightRecord::class,
                        timeRangeFilter = TimeRangeFilter.before(Instant.now()),
                        pageSize = 1000,
                        pageToken = pageToken
                    )
                )
                allRecords.addAll(response.records)
                pageToken = response.pageToken
            } while (pageToken != null)

            val sorted = allRecords.sortedByDescending { it.time }
            stagedRecords.clear()
            stagedRecords.addAll(sorted.map { StagedWeight(it) })
            statusText = "Loaded ${stagedRecords.size} total records."
        } catch (e: Exception) {
            statusText = "Failed to load history: ${e.message}"
        }
    }

    val requestPermissions = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(permissions)) {
            scope.launch { loadRecords() }
        } else {
            statusText = "Permissions denied. Grant Weight Read/Write in Settings."
        }
    }

    fun checkPermissionsAndLoad() {
        scope.launch {
            val granted = client.permissionController.getGrantedPermissions()
            if (granted.containsAll(permissions)) {
                loadRecords()
            } else {
                requestPermissions.launch(permissions)
            }
        }
    }

    LaunchedEffect(refreshTrigger) {
        checkPermissionsAndLoad()
    }

    // Runs whenever the top bar '+' button is clicked (ignoring initial 0 value)
    LaunchedEffect(seedTrigger) {
        if (seedTrigger > 0) {
            try {
                val now = Instant.now()
                val sample = WeightRecord(
                    time = now,
                    zoneOffset = ZoneId.systemDefault().rules.getOffset(now),
                    weight = Mass.kilograms(75.0),
                    metadata = Metadata.manualEntry()
                )
                client.insertRecords(listOf(sample))
                loadRecords()
            } catch (e: Exception) {
                statusText = "Insert error: ${e.message}"
            }
        }
    }

    val pendingCount = stagedRecords.count { it.isModified || it.isDeleted }

    Scaffold(
        floatingActionButton = {
            if (pendingCount > 0) {
                ExtendedFloatingActionButton(
                    onClick = { showConfirmSyncDialog = true },
                    icon = { Icon(Icons.Default.Done, contentDescription = null) },
                    text = { Text("Update Health Connect ($pendingCount)") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(horizontal = 16.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp)
            )

            if (stagedRecords.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No weight records found. Tap '+' to create an editable record.")
                }
            } else {
                val formatter = remember {
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                    .withZone(ZoneId.systemDefault())
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(
                        items = stagedRecords,
                        key = { it.original.metadata.id }
                    ) { item ->
                        WeightRecordCard(
                            item = item,
                            isOwnedByApp = item.original.metadata.dataOrigin.packageName == appPackageName,
                            formatter = formatter,
                            onEdit = { editingRecord = item }
                        )
                    }
                }
            }
        }
    }

    editingRecord?.let { item ->
        EditWeightDialog(
            item = item,
            onDismiss = { editingRecord = null },
            onConfirm = { newKg, newTime ->
                item.currentKg = newKg
                item.currentTime = newTime
                editingRecord = null
            }
        )
    }

    if (showConfirmSyncDialog) {
        val toUpdate = stagedRecords.filter { it.isModified }
        val toDelete = stagedRecords.filter { it.isDeleted }

        AlertDialog(
            onDismissRequest = { showConfirmSyncDialog = false },
            title = { Text("Confirm Health Connect Sync") },
            text = {
                Text(
                    "You are about to overwrite ${toUpdate.size} record(s) and permanently delete ${toDelete.size} record(s) in Health Connect.\n\nProceed?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmSyncDialog = false
                    scope.launch {
                        try {
                            if (toUpdate.isNotEmpty()) {
                                val updatedRecords = toUpdate.map { staged ->
                                    WeightRecord(
                                        time = staged.currentTime,
                                        zoneOffset = staged.original.zoneOffset,
                                        weight = Mass.kilograms(staged.currentKg),
                                        metadata = staged.original.metadata
                                    )
                                }
                                client.updateRecords(updatedRecords)
                            }
                            if (toDelete.isNotEmpty()) {
                                val ids = toDelete.map { it.original.metadata.id }
                                client.deleteRecords(
                                    recordType = WeightRecord::class,
                                    recordIdsList = ids,
                                    clientRecordIdsList = emptyList()
                                )
                            }
                            statusText = "Sync complete: ${toUpdate.size} updated, ${toDelete.size} deleted."
                            loadRecords()
                        } catch (e: SecurityException) {
                            statusText = "SecurityException: Health Connect blocks editing/deleting records created by other apps."
                        } catch (e: Exception) {
                            statusText = "Sync failed: ${e.message}"
                        }
                    }
                }) {
                    Text("Yes, Sync Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSyncDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun WeightRecordCard(
    item: StagedWeight,
    isOwnedByApp: Boolean,
    formatter: DateTimeFormatter,
    onEdit: () -> Unit
) {
    val backgroundColor = when {
        item.isDeleted -> Color(0xFFFFEBEE)
        item.isModified -> Color(0xFFFFF8E1)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val stateTag = when {
        item.isDeleted -> " [STAGED FOR DELETION]"
        item.isModified -> " [MODIFIED from ${item.original.weight.inKilograms} kg @ ${item.original.time}]"
        else -> ""
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = backgroundColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "${String.format("%.2f", item.currentKg)} kg$stateTag",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = formatter.format(item.currentTime),
                style = MaterialTheme.typography.bodySmall
            )
            val origin = item.original.metadata.dataOrigin.packageName
            Text(
                text = if (isOwnedByApp) "Owned by this app (Editable)"
                else "External ($origin - Read-only in HC)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !item.isDeleted && isOwnedByApp
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit")
                }
                OutlinedButton(
                    // using `item.isDeleted` as a button's state variable that controls
                    // the button's text (when deleted, the button takes on "undo" function
                    // so the next click would "undelete" the item and make the button take
                    // on "delete" action again)
                    onClick = { item.isDeleted = !item.isDeleted },
                    enabled = isOwnedByApp
                ) {
                    Icon(
                        if (item.isDeleted) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (item.isDeleted) "Undo Delete" else "Delete")
                }
            }
        }
    }
}

@Composable
private fun EditWeightDialog(
    item: StagedWeight,
    onDismiss: () -> Unit,
    onConfirm: (Double, Instant) -> Unit
) {
    val context = LocalContext.current
    val formatter = remember {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault())
    }
    var weightText by remember { mutableStateOf(item.currentKg.toString()) }
    var pendingTime by remember { mutableStateOf(item.currentTime) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Record (Local Stage)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Change weight (kg) or timestamp:")
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = { Text("Weight (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedButton(onClick = {
                    val zdt = pendingTime.atZone(ZoneId.systemDefault())
                    DatePickerDialog(
                        context,
                        { _, year, month, dayOfMonth ->
                            TimePickerDialog(
                                context,
                                { _, hourOfDay, minute ->
                                    pendingTime = zdt
                                    .withYear(year)
                                    .withMonth(month + 1)
                                    .withDayOfMonth(dayOfMonth)
                                    .withHour(hourOfDay)
                                    .withMinute(minute)
                                    .withSecond(0)
                                    .withNano(0)
                                    .toInstant()
                                },
                                zdt.hour,
                                zdt.minute,
                                true
                            ).show()
                        },
                        zdt.year,
                        zdt.monthValue - 1,
                        zdt.dayOfMonth
                    ).show()
                }) {
                    Text("Date & Time: ${formatter.format(pendingTime)}")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val newVal = weightText.toDoubleOrNull()
                if (newVal != null && newVal > 0) {
                    onConfirm(newVal, pendingTime)
                }
            }) {
                Text("Stage Change")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
