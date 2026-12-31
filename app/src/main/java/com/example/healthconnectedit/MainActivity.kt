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

import java.time.LocalDate

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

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
import androidx.compose.ui.res.painterResource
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

// Android & Activity Result File Pickers
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri

// Health Connect Medical Records (PHR) APIs
//TODO:remove import androidx.health.connect.client.ExperimentalPersonalHealthRecordApi
import androidx.health.connect.client.feature.ExperimentalPersonalHealthRecordApi
import androidx.health.connect.client.records.FhirVersion
import androidx.health.connect.client.records.FhirResource
import androidx.health.connect.client.records.MedicalDataSource
import androidx.health.connect.client.records.MedicalResource
import androidx.health.connect.client.records.MedicalResource.Companion.MEDICAL_RESOURCE_TYPE_LABORATORY_RESULTS
import androidx.health.connect.client.request.CreateMedicalDataSourceRequest
import androidx.health.connect.client.request.ReadMedicalResourcesInitialRequest
import androidx.health.connect.client.request.ReadMedicalResourcesPageRequest
import androidx.health.connect.client.request.UpsertMedicalResourceRequest
import androidx.health.connect.client.request.GetMedicalDataSourcesRequest

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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

@OptIn(ExperimentalPersonalHealthRecordApi::class)
class StagedMedicalResource(
    val original: MedicalResource
) {
    var isDeleted by mutableStateOf(false)

    val isModified: Boolean
    get() = false

    val time: String?
    get() = extractTimestamp(original)
}

enum class RecordCategoryTab(val title: String) {
    FITNESS("Fitness & Wellness"),
    MEDICAL("Medical Records")
}

sealed interface TopBarAction {
    data object Refresh : TopBarAction
    data object Seed : TopBarAction
    data object Export : TopBarAction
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
    val actions = remember { MutableSharedFlow<TopBarAction>(extraBufferCapacity = 1) }

    Scaffold(
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Text("HealthConnectEdit", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { actions.tryEmit(TopBarAction.Refresh) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload from HC")
                        }
                        IconButton(onClick = { actions.tryEmit(TopBarAction.Seed) }) {
                            Icon(Icons.Default.Add, contentDescription = "Seed Sample")
                        }
                        IconButton(onClick = { actions.tryEmit(TopBarAction.Export) }) {
                            Icon(painter = painterResource(id = R.drawable.download), contentDescription = "Export")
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
                        actions = actions.asSharedFlow()
                    )
                }
                RecordCategoryTab.MEDICAL -> {
                    MedicalRecordsScreen(
                        client = client,
                        appPackageName = appPackageName,
                        actions = actions.asSharedFlow()
                    )
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalPersonalHealthRecordApi::class)
@Composable
fun MedicalRecordsScreen(
    client: HealthConnectClient,
    appPackageName: String,
    actions : SharedFlow<TopBarAction>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var statusText by remember { mutableStateOf("Initializing Medical Records...") }
    var dataSource by remember { mutableStateOf<MedicalDataSource?>(null) }
    val medicalResources = remember { mutableStateListOf<StagedMedicalResource>() }
    var showConfirmSyncDialog by remember { mutableStateOf(false) }

    // Permissions required to write FHIR resources and read Laboratory Results
    val medicalPermissions = remember {
        setOf(
            HealthPermission.PERMISSION_WRITE_MEDICAL_DATA,
            HealthPermission.PERMISSION_READ_MEDICAL_DATA_LABORATORY_RESULTS
        )
    }

    /**
     * Step 2: Finds an existing MedicalDataSource owned by this app or creates a new one.
     */
    suspend fun getOrCreateAppDataSource(): MedicalDataSource {
        dataSource?.let { return it }

        val existing = client.getMedicalDataSources(
            GetMedicalDataSourcesRequest(packageNames = listOf(appPackageName))
        ).firstOrNull { it.displayName == "HealthConnectEdit Local PHR" }

        if (existing != null) {
            dataSource = existing
            return existing
        }

        val created = client.createMedicalDataSource(
            CreateMedicalDataSourceRequest(
                fhirBaseUri = "app://$appPackageName/manual-phr".toUri(),
                displayName = "HealthConnectEdit Local PHR",
                fhirVersion = FhirVersion(4, 0, 1)
            )
        )
        dataSource = created
        return created
    }

    /**
     * Loads all Laboratory Results from Health Connect (including those created by this app).
     */
    suspend fun loadMedicalRecords() {
        try {
            val ds = getOrCreateAppDataSource()
            val allRecords = mutableListOf<MedicalResource>()

            var response = client.readMedicalResources(
                ReadMedicalResourcesInitialRequest(
                    medicalResourceType = MEDICAL_RESOURCE_TYPE_LABORATORY_RESULTS,
                    medicalDataSourceIds = setOf(ds.id)
                )
            )
            allRecords.addAll(response.medicalResources)

            while (response.nextPageToken != null) {
                response = client.readMedicalResources(
                    ReadMedicalResourcesPageRequest(
                        pageToken = response.nextPageToken!!
                    )
                )
                allRecords.addAll(response.medicalResources)
            }

            val sorted = allRecords.sortedByDescending { extractTimestamp(it) }
            medicalResources.clear()
            medicalResources.addAll(sorted.map {StagedMedicalResource(it)} )
            statusText = "Loaded ${medicalResources.size} lab record(s) from '${ds.displayName}'."
        } catch (e: Exception) {
            statusText = "Failed to load medical records: ${e.message}"
        }
    }

    /**
     * Step 3: Parses raw JSON (flat array, Bundle, or single resource) and upserts into HC.
     */
    suspend fun importFhirJson(rawJson: String) {
        try {
            val ds = getOrCreateAppDataSource()
            val resourceStrings = FhirJsonHelper.parseFhirResources(rawJson)
            if (resourceStrings.isEmpty()) {
                statusText = "No FHIR resources found in selected file."
                return
            }

            val requests = resourceStrings.map { singleJson ->
                UpsertMedicalResourceRequest(
                    dataSourceId = ds.id,
                    fhirVersion = ds.fhirVersion,
                    data = singleJson
                )
            }

            val upserted = client.upsertMedicalResources(requests)
            statusText = "Imported ${upserted.size} record(s) into Health Connect."
            loadMedicalRecords()
        } catch (e: Exception) {
            statusText = "Import failed: ${e.message}"
        }
    }

    // Step 1: Permission launcher
    val requestPermissions = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(medicalPermissions)) {
            scope.launch { loadMedicalRecords() }
        } else {
            statusText = "PHR permissions denied. Grant Medical Data permissions in Settings."
        }
    }

    fun checkPermissionsAndLoad() {
        scope.launch {
            val granted = client.permissionController.getGrantedPermissions()
            if (granted.containsAll(medicalPermissions)) {
                loadMedicalRecords()
            } else {
                requestPermissions.launch(medicalPermissions)
            }
        }
    }

    // File Picker: Import JSON (accepts flat array, FHIR Bundle, or single resource)
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val rawText = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: ""
                importFhirJson(rawText)
            }
        }
    }

    // File Picker: Export JSON (writes a flat JSON array of FHIR resources)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val flatJson = FhirJsonHelper.exportToFlatJsonArray(
                        medicalResources.map { it.original.fhirResource.data }
                    )
                    context.contentResolver.openOutputStream(uri)
                        ?.bufferedWriter()
                        ?.use { it.write(flatJson) }
                    statusText = "Exported ${medicalResources.size} record(s) to JSON."
                } catch (e: Exception) {
                    statusText = "Export failed: ${e.message}"
                }
            }
        }
    }

    // actions from bar IconButtons
    LaunchedEffect(Unit) {
        checkPermissionsAndLoad()
        actions.collect { action ->
            when (action) {
                TopBarAction.Export -> { /*TODO*/ }
                TopBarAction.Refresh -> checkPermissionsAndLoad()
                TopBarAction.Seed -> {
                    val sampleObservation = """
                        {
                          "resourceType": "Observation",
                          "id": "obs-${UUID.randomUUID()}",
                          "status": "final",
                          "category": [
                            {
                              "coding": [
                                {
                                  "system": "http://terminology.hl7.org/CodeSystem/observation-category",
                                  "code": "laboratory",
                                  "display": "Laboratory"
                                }
                              ]
                            }
                          ],
                          "code": {
                            "coding": [
                              {
                                "system": "http://loinc.org",
                                "code": "2039-6",
                                "display": "CEA"
                              }
                            ],
                            "text": "CEA"
                          },
                          "subject": { "reference": "Patient/patient-self" },
                          "effectiveDateTime": "${LocalDate.now()}",
                          "valueQuantity": {
                            "value": 1.3,
                            "unit": "ug/l",
                            "system": "http://unitsofmeasure.org",
                            "code": "ug/L"
                          }
                        }
                    """.trimIndent()
                    importFhirJson(sampleObservation)
                }
            }
        }
    }

    val pendingCount = medicalResources.count { it.isModified || it.isDeleted }

    Scaffold(
        floatingActionButton = {
            if (pendingCount > 0) {
                ExtendedFloatingActionButton(
                    onClick = { showConfirmSyncDialog = true },
                    icon = { Icon(painter = painterResource(id = R.drawable.check), contentDescription = null) },
                    text = { Text("Update Health Connect ($pendingCount)") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import JSON")
                }
                OutlinedButton(
                    onClick = {
                        val fileName = "hc_medical_export_${LocalDate.now()}.json"
                        exportLauncher.launch(fileName)
                    },
                    enabled = medicalResources.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export JSON")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (medicalResources.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No medical records found. Tap 'Import JSON' or '+' to seed a sample.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(
                        items = medicalResources.map { it },
                        key = { "${it.original.id.fhirResourceType}-${it.original.id.fhirResourceId}" }
                    ) { resource ->
                        MedicalResourceCard(
                            item = resource,
                            isOwnedByApp = resource.original.dataSourceId == dataSource?.id,
                        )
                    }
                }
            }
        }
    }

    if (showConfirmSyncDialog) {
        val toUpdate = medicalResources.filter { it.isModified }
        val toDelete = medicalResources.filter { it.isDeleted }

        AlertDialog(
            onDismissRequest = { showConfirmSyncDialog = false },
            title = { Text("Confirm Health Connect Update") },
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
                                /*TODO*/
                            }
                            if (toDelete.isNotEmpty()) {
                                val ids = toDelete.map { it.original.id }
                                client.deleteMedicalResources(
                                    ids = ids
                                )
                            }
                            statusText = "Sync complete: ${toUpdate.size} updated, ${toDelete.size} deleted."
                            loadMedicalRecords()
                        } catch (e: SecurityException) {
                            statusText = "SecurityException: Health Connect blocks editing/deleting records created by other apps."
                        } catch (e: Exception) {
                            statusText = "Update failed: ${e.message}"
                        }
                    }
                }) {
                    Text("Yes, update Health Connect now")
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightRecordsScreen(
    client: HealthConnectClient,
    appPackageName: String,
    actions : SharedFlow<TopBarAction>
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

    // actions from bar IconButtons
    LaunchedEffect(Unit) {
        checkPermissionsAndLoad()
        actions.collect { action ->
            when (action) {
                TopBarAction.Export -> { /*TODO*/ }
                TopBarAction.Refresh -> checkPermissionsAndLoad()
                TopBarAction.Seed -> {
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


object FhirJsonHelper {

    /**
     * Parses raw JSON text from a file or clipboard into a flat list of individual
     * FHIR resource JSON strings ready for Health Connect's UpsertMedicalResourceRequest.
     *
     * Supports:
     * 1. A flat JSON array of FHIR resources: [ { "resourceType": "Observation", ... }, ... ]
     * 2. A FHIR Bundle object: { "resourceType": "Bundle", "entry": [ { "resource": { ... } } ] }
     * 3. A single standalone FHIR resource object: { "resourceType": "Observation", ... }
     */
    fun parseFhirResources(rawJson: String): List<String> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()

        val root = try {
            JSONTokener(trimmed).nextValue()
        } catch (e: JSONException) {
            throw IllegalArgumentException("Invalid JSON format: ${e.message}", e)
        }

        val rawObjects = when (root) {
            is JSONArray -> extractFromArray(root)
            is JSONObject -> extractFromObject(root)
            else -> throw IllegalArgumentException("Expected a JSON object or array at root.")
        }

        return rawObjects.map { resourceObj ->
            normalizeResource(resourceObj).toString()
        }
    }

    /**
     * Exports a list of individual FHIR resource JSON strings (e.g., from MedicalResource.data)
     * into a pretty-printed flat JSON array.
     */
    fun exportToFlatJsonArray(resourceJsonList: List<String>, indentSpaces: Int = 2): String {
        val array = JSONArray()
        for (jsonStr in resourceJsonList) {
            array.put(JSONObject(jsonStr))
        }
        return array.toString(indentSpaces)
    }

    private fun extractFromArray(array: JSONArray): List<JSONObject> {
        val results = mutableListOf<JSONObject>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i)
                ?: throw IllegalArgumentException("Array element at index $i is not a JSON object.")
            results.add(item)
        }
        return results
    }

    private fun extractFromObject(obj: JSONObject): List<JSONObject> {
        val resourceType = obj.optString("resourceType")
        if (resourceType.isEmpty()) {
            throw IllegalArgumentException("JSON object is missing 'resourceType'.")
        }

        return if (resourceType == "Bundle") {
            val entries = obj.optJSONArray("entry") ?: return emptyList()
            val results = mutableListOf<JSONObject>()
            for (i in 0 until entries.length()) {
                val entryObj = entries.optJSONObject(i) ?: continue
                val resource = entryObj.optJSONObject("resource")
                    ?: throw IllegalArgumentException("Bundle entry at index $i is missing 'resource'.")
                results.add(resource)
            }
            results
        } else {
            listOf(obj)
        }
    }

    /**
     * Ensures required Health Connect fields (such as 'id' and canonical category URIs)
     * are present before sending to Health Connect.
     */
    private fun normalizeResource(resource: JSONObject): JSONObject {
        val resourceType = resource.optString("resourceType")
        if (resourceType.isEmpty()) {
            throw IllegalArgumentException("Resource is missing 'resourceType'.")
        }

        // Health Connect requires every resource to have an 'id'
        if (!resource.has("id") || resource.optString("id").isBlank()) {
            resource.put("id", "hc-${UUID.randomUUID()}")
        }

        return resource
    }
}


@OptIn(ExperimentalPersonalHealthRecordApi::class)
@Composable
private fun MedicalResourceCard(
    item: StagedMedicalResource,
    isOwnedByApp: Boolean
) {
    val summary = remember(item.original.fhirResource.data) { parseObservationSummary(item.original.fhirResource.data) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = summary.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Value: ${summary.valueText}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Date: ${summary.dateText}  •  ID: ${item.original.id.fhirResourceId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "DataSourceId: ${item.original.dataSourceId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = {/*TODO*/},
                    enabled = false //TODO: isOwnedByApp
                ) {
                    Icon(painter = painterResource(id = R.drawable.edit), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                }
                IconButton(
                    // using `item.isDeleted` as a button's state variable that controls
                    // the button's text (when deleted, the button takes on "undo" function
                    // so the next click would "undelete" the item and make the button take
                    // on "delete" action again)
                    onClick = { item.isDeleted = !item.isDeleted },
                    enabled = isOwnedByApp
                ) {
                    Icon(
                        painter = if (item.isDeleted) painterResource(id = R.drawable.undo) else painterResource(id = R.drawable.delete),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }
        }
    }
}

private data class ObservationSummary(
    val title: String,
    val valueText: String,
    val dateText: String
)

private fun parseObservationSummary(fhirJson: String): ObservationSummary {
    return try {
        val obj = JSONObject(fhirJson)
        val codeObj = obj.optJSONObject("code")
        val title = codeObj?.optString("text")?.takeIf { it.isNotBlank() }
        ?: codeObj?.optJSONArray("coding")?.optJSONObject(0)?.optString("display")
        ?: obj.optString("resourceType", "FHIR Resource")
        val valueQty = obj.optJSONObject("valueQuantity")
        val valueText = if (valueQty != null) {
            val v = valueQty.optDouble("value")
            val unit = valueQty.optString("unit", valueQty.optString("code", ""))
            "$v $unit".trim()
        } else {
            obj.optString("valueString", "N/A")
        }
        val dateText = obj.optString("effectiveDateTime", "Unknown date")
        ObservationSummary(title = title, valueText = valueText, dateText = dateText)
    } catch (_: Exception) {
        ObservationSummary(title = "FHIR Resource", valueText = "Unparsed", dateText = "Unknown")
    }
}


@OptIn(ExperimentalPersonalHealthRecordApi::class)
fun extractTimestamp(
    medicalResource: MedicalResource
): String? {
    val fhirResource: FhirResource = medicalResource.fhirResource
    val json = JSONObject(fhirResource.data)

    return when (fhirResource.type) {
        FhirResource.FHIR_RESOURCE_TYPE_OBSERVATION -> {
            // Observations can use effectiveDateTime, effectivePeriod, or issued
            json.optString("effectiveDateTime").takeIf { it.isNotEmpty() }
                ?: json.optJSONObject("effectivePeriod")?.optString("start")
                ?: json.optString("issued").takeIf { it.isNotEmpty() }
        }
        FhirResource.FHIR_RESOURCE_TYPE_IMMUNIZATION -> {
            json.optString("occurrenceDateTime").takeIf { it.isNotEmpty() }
                ?: json.optString("recorded").takeIf { it.isNotEmpty() }
        }
        FhirResource.FHIR_RESOURCE_TYPE_CONDITION -> {
            json.optString("onsetDateTime").takeIf { it.isNotEmpty() }
                ?: json.optJSONObject("onsetPeriod")?.optString("start")
                ?: json.optString("recordedDate").takeIf { it.isNotEmpty() }
        }
        FhirResource.FHIR_RESOURCE_TYPE_ALLERGY_INTOLERANCE -> {
            json.optString("onsetDateTime").takeIf { it.isNotEmpty() }
                ?: json.optString("recordedDate").takeIf { it.isNotEmpty() }
        }
        FhirResource.FHIR_RESOURCE_TYPE_ENCOUNTER -> {
            json.optJSONObject("period")?.optString("start")
        }
        FhirResource.FHIR_RESOURCE_TYPE_PROCEDURE -> {
            json.optString("performedDateTime").takeIf { it.isNotEmpty() }
                ?: json.optJSONObject("performedPeriod")?.optString("start")
        }
        FhirResource.FHIR_RESOURCE_TYPE_MEDICATION_STATEMENT -> {
            json.optString("effectiveDateTime").takeIf { it.isNotEmpty() }
                ?: json.optJSONObject("effectivePeriod")?.optString("start")
                ?: json.optString("dateAsserted").takeIf { it.isNotEmpty() }
        }
        FhirResource.FHIR_RESOURCE_TYPE_MEDICATION_REQUEST -> {
            json.optString("authoredOn").takeIf { it.isNotEmpty() }
        }
        else -> {
            // Fallback to FHIR metadata lastUpdated if available
            json.optJSONObject("meta")?.optString("lastUpdated")
        }
    }
}

