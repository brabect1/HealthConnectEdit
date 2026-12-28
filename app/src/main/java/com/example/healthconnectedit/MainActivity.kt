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

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import android.view.Gravity

data class StagedWeight(
    val original: WeightRecord,
    var currentKg: Double,
    var currentTime: Instant = original.time,
    var isDeleted: Boolean = false
) {
    val isModified: Boolean
        get() = !isDeleted && (currentKg != original.weight.inKilograms || currentTime != original.time)
}

class MainActivity : AppCompatActivity() {

    private lateinit var healthConnectClient: HealthConnectClient
    private lateinit var listContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var syncButton: Button

    private val stagedRecords = mutableListOf<StagedWeight>()

    private val permissions = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
    )

    private val requestPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(permissions)) {
            loadRecords()
        } else {
            statusText.text = "Permissions denied. Grant Weight Read/Write in Settings."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide() // Removes the floating system top bar
        healthConnectClient = HealthConnectClient.getOrCreate(this)
        setupUi()
        checkPermissionsAndLoad()
    }

    private fun setupUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }

        // App Title inside your vertical container
        val titleText = TextView(this).apply {
            text = "HealthConnectEdit"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 16)
        }
        root.addView(titleText)

        statusText = TextView(this).apply {
            text = "Initializing Health Connect..."
            textSize = 15f
            setPadding(40, 40, 40, 40)
        }
        root.addView(statusText)

        // Action Bar: Reload & Seed Sample
        val topButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        val reloadBtn = Button(this).apply {
            text = "Reload from HC"
            setOnClickListener { checkPermissionsAndLoad() }
        }

        val seedBtn = Button(this).apply {
            text = "+ Seed Sample"
            setOnClickListener { seedSampleRecord() }
        }

        topButtons.addView(reloadBtn)
        topButtons.addView(seedBtn)
        root.addView(topButtons)

        // Sync Button (Commits local changes to Health Connect)
        syncButton = Button(this).apply {
            text = "Update Health Connect (0 changes)"
            isEnabled = false
            setOnClickListener { confirmAndSync() }
        }
        root.addView(syncButton)

        // Scrollable list of records
        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
        }
        scrollView.addView(listContainer)
        root.addView(scrollView)

        setContentView(root)
    }

    private fun checkPermissionsAndLoad() {
        lifecycleScope.launch {
            val granted = healthConnectClient.permissionController.getGrantedPermissions()
            if (granted.containsAll(permissions)) {
                loadRecords()
            } else {
                requestPermissions.launch(permissions)
            }
        }
    }

    private fun loadRecords() {
        lifecycleScope.launch {
            try {
                val allRecords = mutableListOf<WeightRecord>()
                var pageToken: String? = null

                do {
                    val response = healthConnectClient.readRecords(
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

                // Sort newest first and map into stagedRecords
                val sorted = allRecords.sortedByDescending { it.time }
                stagedRecords.clear()
                stagedRecords.addAll(sorted.map { StagedWeight(it, it.weight.inKilograms) })
                
                // Refresh your adapter/UI here
                statusText.text = "Loaded ${stagedRecords.size} total records."
                renderList()
            } catch (e: Exception) {
                statusText.text = "Failed to load history: ${e.message}"
            }
        }
    }

    private fun seedSampleRecord() {
        lifecycleScope.launch {
            try {
                val now = Instant.now()
                val sample = WeightRecord(
                    time = now,
                    zoneOffset = ZoneId.systemDefault().rules.getOffset(now),
                    weight = Mass.kilograms(75.0),
                    metadata = Metadata.manualEntry()
                )
                healthConnectClient.insertRecords(listOf(sample))
                loadRecords()
            } catch (e: Exception) {
                statusText.text = "Insert error: ${e.message}"
            }
        }
    }

    private fun renderList() {
        listContainer.removeAllViews()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())

        val pendingCount = stagedRecords.count { it.isModified || it.isDeleted }
        syncButton.text = "Update Health Connect ($pendingCount changes)"
        syncButton.isEnabled = pendingCount > 0

        if (stagedRecords.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "No weight records found. Tap '+ Seed Sample' to create an editable record."
            })
            return
        }

        for (item in stagedRecords) {
            val isOwnedByApp = item.original.metadata.dataOrigin.packageName == packageName

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(20, 20, 20, 20)
                setBackgroundColor(
                    when {
                        item.isDeleted -> Color.parseColor("#FFEBEE")
                        item.isModified -> Color.parseColor("#FFF8E1")
                        else -> Color.parseColor("#F5F5F5")
                    }
                )
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(0, 0, 0, 16)
                layoutParams = params
            }

            val stateTag = when {
                item.isDeleted -> " [STAGED FOR DELETION]"
                item.isModified -> " [MODIFIED from ${item.original.weight.inKilograms} kg @ ${item.original.time}]"
                else -> ""
            }

            val title = TextView(this).apply {
                text = "${String.format("%.2f", item.currentKg)} kg$stateTag"
                textSize = 18f
            }

            val subtitle = TextView(this).apply {
                val origin = item.original.metadata.dataOrigin.packageName
                val ownerLabel = if (isOwnedByApp) "Owned by this app (Editable)" else "External ($origin - Read-only in HC)"
                text = "${formatter.format(item.currentTime)}\n$ownerLabel"
                textSize = 12f
                setPadding(0, 4, 0, 12)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val editBtn = Button(this).apply {
                text = "Edit"
                isEnabled = !item.isDeleted
                setOnClickListener { showEditDialog(item) }
            }

            val deleteBtn = Button(this).apply {
                text = if (item.isDeleted) "Undo Delete" else "Delete"
                setOnClickListener {
                    item.isDeleted = !item.isDeleted
                    renderList()
                }
            }

            btnRow.addView(editBtn)
            btnRow.addView(deleteBtn)

            row.addView(title)
            row.addView(subtitle)
            row.addView(btnRow)
            listContainer.addView(row)
        }
    }

    private fun showEditDialog(item: StagedWeight) {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
        var pendingTime = item.currentTime

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(item.currentKg.toString())
        }

        val timeBtn = Button(this).apply {
            text = "Date & Time: ${formatter.format(pendingTime)}"
            setOnClickListener {
                val zdt = pendingTime.atZone(ZoneId.systemDefault())
                android.app.DatePickerDialog(
                    this@MainActivity,
                    { _, year, month, dayOfMonth ->
                        android.app.TimePickerDialog(
                            this@MainActivity,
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
                                text = "Date & Time: ${formatter.format(pendingTime)}"
                            },
                            zdt.hour,
                            zdt.minute,
                            true // 24-hour format
                        ).show()
                    },
                    zdt.year,
                    zdt.monthValue - 1,
                    zdt.dayOfMonth
                ).show()
            }
        }

        container.addView(input)
        container.addView(timeBtn)

        AlertDialog.Builder(this)
            .setTitle("Edit Record (Local Stage)")
            .setMessage("Change weight (kg) or timestamp:")
            .setView(container)
            .setPositiveButton("Stage Change") { _, _ ->
                val newVal = input.text.toString().toDoubleOrNull()
                if (newVal != null && newVal > 0) {
                    item.currentKg = newVal
                    item.currentTime = pendingTime
                    renderList()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmAndSync() {
        val toUpdate = stagedRecords.filter { it.isModified }
        val toDelete = stagedRecords.filter { it.isDeleted }

        AlertDialog.Builder(this)
            .setTitle("Confirm Health Connect Sync")
            .setMessage(
                "You are about to overwrite ${toUpdate.size} record(s) and permanently delete ${toDelete.size} record(s) in Health Connect.\n\nProceed?"
            )
            .setPositiveButton("Yes, Sync Now") { _, _ ->
                executeSync(toUpdate, toDelete)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun executeSync(toUpdate: List<StagedWeight>, toDelete: List<StagedWeight>) {
        lifecycleScope.launch {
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
                    healthConnectClient.updateRecords(updatedRecords)
                }

                if (toDelete.isNotEmpty()) {
                    val ids = toDelete.map { it.original.metadata.id }
                    healthConnectClient.deleteRecords(
                        recordType = WeightRecord::class,
                        recordIdsList = ids,
                        clientRecordIdsList = emptyList()
                    )
                }

                statusText.text = "Sync complete: ${toUpdate.size} updated, ${toDelete.size} deleted."
                loadRecords()
            } catch (e: SecurityException) {
                statusText.text = "SecurityException: Health Connect blocks editing/deleting records created by other apps."
            } catch (e: Exception) {
                statusText.text = "Sync failed: ${e.message}"
            }
        }
    }

}

