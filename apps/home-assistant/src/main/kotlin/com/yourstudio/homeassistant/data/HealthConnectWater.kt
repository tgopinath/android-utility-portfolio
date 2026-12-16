package com.yourstudio.homeassistant.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Volume
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional copy of Water Intake logs into Health Connect, so Google Fit, Samsung Health and other
 * health apps see the same drinks. Write-only: the app never reads health data.
 *
 * Each drink is written with clientRecordId "water-<local id>", so writing it again updates the
 * same record and removing a drink here removes it from Health Connect too.
 */
@Singleton
class HealthConnectWater @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE)

    val permissions = setOf(HealthPermission.getWritePermission(HydrationRecord::class))

    enum class Status { AVAILABLE, NEEDS_UPDATE, NOT_SUPPORTED }

    fun status(): Status = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> Status.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Status.NEEDS_UPDATE
        else -> Status.NOT_SUPPORTED
    }

    /** Opens Health Connect's Play Store page to install or update it. */
    fun installIntent() = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding"))
        .setPackage("com.android.vending").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    var enabled: Boolean
        get() = prefs.getBoolean("water", false)
        set(v) = prefs.edit().putBoolean("water", v).apply()

    private val client get() = HealthConnectClient.getOrCreate(context)

    suspend fun hasPermission(): Boolean = status() == Status.AVAILABLE && client.permissionController.getGrantedPermissions().containsAll(permissions)

    /** Writes (or updates) these drinks. Does nothing unless the user turned it on and granted access. */
    suspend fun write(logs: List<WaterLogEntity>): Int {
        if (!enabled || logs.isEmpty() || !hasPermission()) return 0
        client.insertRecords(logs.map(::record))
        return logs.size
    }

    suspend fun delete(localId: Long) {
        if (!enabled || !hasPermission()) return
        client.deleteRecords(HydrationRecord::class, recordIdsList = emptyList(), clientRecordIdsList = listOf(clientId(localId)))
    }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"

        fun clientId(localId: Long) = "water-$localId"

        /** A drink is a one-minute interval at the moment it was logged (Health Connect needs end after start). */
        fun record(l: WaterLogEntity, zone: ZoneId = ZoneId.systemDefault()): HydrationRecord {
            val start = Instant.ofEpochMilli(l.at)
            val offset = zone.rules.getOffset(start)
            return HydrationRecord(
                startTime = start, startZoneOffset = offset,
                endTime = start.plusSeconds(60), endZoneOffset = offset,
                volume = Volume.milliliters(l.ml.toDouble()),
                metadata = Metadata.manualEntry(clientRecordId = clientId(l.id), clientRecordVersion = 1),
            )
        }
    }
}
