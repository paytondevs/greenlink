package dev.payton.betterblue.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.glance.appwidget.updateAll
import dev.payton.betterblue.bridge.DistanceDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.OptimisticStatusReconciler
import dev.payton.betterblue.data.TemperatureDisplayUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.widgetSnapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "betterblue_widget_state_v1",
)

internal val WidgetSnapshotJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
data class WidgetVehicleSnapshot(
    val accountKey: String,
    val vin: String,
    val regId: String,
    val model: String,
    val modelYear: Int? = null,
    val fuelType: String,
    val generation: Int,
    val accountId: String,
    val odometer: DistanceDto,
    val vehicleKey: String? = null,
    val status: VehicleStatusDto? = null,
    val updatedAtMs: Long = 0L,
) {
    val hasElectricCapability: Boolean get() = fuelType != "gas"

    val displayName: String
        get() = buildString {
            modelYear?.let { append("$it ") }
            append(model)
        }

    fun toVehicleDto(): VehicleDto = VehicleDto(
        regId = regId,
        vin = vin,
        model = model,
        accountId = accountId,
        fuelType = fuelType,
        generation = generation,
        odometer = odometer,
        vehicleKey = vehicleKey,
        modelYear = modelYear,
    )

    companion object {
        fun from(
            accountKey: String,
            vehicle: VehicleDto,
            status: VehicleStatusDto?,
            updatedAtMs: Long = status?.lastUpdatedMs ?: System.currentTimeMillis(),
        ): WidgetVehicleSnapshot = WidgetVehicleSnapshot(
            accountKey = accountKey,
            vin = vehicle.vin,
            regId = vehicle.regId,
            model = vehicle.model,
            modelYear = vehicle.modelYear,
            fuelType = vehicle.fuelType,
            generation = vehicle.generation,
            accountId = vehicle.accountId,
            odometer = vehicle.odometer,
            vehicleKey = vehicle.vehicleKey,
            status = status,
            updatedAtMs = updatedAtMs,
        )
    }
}

@Serializable
data class WidgetStateSnapshot(
    val isSignedIn: Boolean = false,
    val activeAccountKey: String? = null,
    val activeVin: String? = null,
    val vehicles: List<WidgetVehicleSnapshot> = emptyList(),
    val distanceUnit: DistanceDisplayUnit = DistanceDisplayUnit.MILES,
    val temperatureUnit: TemperatureDisplayUnit = TemperatureDisplayUnit.FAHRENHEIT,
    val preferRangeOverPercent: Boolean = false,
    val activePatchesByVin: Map<String, Map<OptimisticStatusReconciler.CommandDomain, OptimisticStatusReconciler.OptimisticPatch>> = emptyMap(),
    val pendingCommandType: String? = null,
    val pendingCommandVin: String? = null,
    val pendingCommandStartedAtMs: Long = 0L,
    val isRefreshing: Boolean = false,
    val lastErrorMessage: String? = null,
    val lastErrorAtMs: Long = 0L,
) {
    val activeVehicle: WidgetVehicleSnapshot?
        get() = vehicles.firstOrNull { it.vin == activeVin } ?: vehicles.firstOrNull()

    fun isCommandPendingFor(vin: String?, nowMs: Long = System.currentTimeMillis()): String? {
        if (pendingCommandType == null || vin == null || pendingCommandVin != vin) return null
        if (nowMs - pendingCommandStartedAtMs > 60_000L) return null
        return pendingCommandType
    }

    fun recentError(nowMs: Long = System.currentTimeMillis()): String? {
        val msg = lastErrorMessage?.takeIf { it.isNotBlank() } ?: return null
        return if (nowMs - lastErrorAtMs <= 15_000L) msg else null
    }
}

interface WidgetSnapshotStore {
    val snapshotFlow: Flow<WidgetStateSnapshot>
    suspend fun load(): WidgetStateSnapshot
    suspend fun save(snapshot: WidgetStateSnapshot)
    suspend fun update(transform: (WidgetStateSnapshot) -> WidgetStateSnapshot): WidgetStateSnapshot
}

class DataStoreWidgetSnapshotStore(
    private val appContext: Context,
) : WidgetSnapshotStore {

    private companion object {
        val KEY_SNAPSHOT = stringPreferencesKey("widget_state_snapshot_json")
    }

    override val snapshotFlow: Flow<WidgetStateSnapshot> = appContext.widgetSnapshotDataStore.data.map { prefs ->
        val raw = prefs[KEY_SNAPSHOT] ?: return@map WidgetStateSnapshot()
        runCatching {
            WidgetSnapshotJson.decodeFromString<WidgetStateSnapshot>(raw)
        }.getOrDefault(WidgetStateSnapshot())
    }

    override suspend fun load(): WidgetStateSnapshot {
        val prefs = appContext.widgetSnapshotDataStore.data.first()
        val raw = prefs[KEY_SNAPSHOT] ?: return WidgetStateSnapshot()
        return runCatching {
            WidgetSnapshotJson.decodeFromString<WidgetStateSnapshot>(raw)
        }.getOrDefault(WidgetStateSnapshot())
    }

    override suspend fun save(snapshot: WidgetStateSnapshot) {
        appContext.widgetSnapshotDataStore.edit { prefs ->
            prefs[KEY_SNAPSHOT] = WidgetSnapshotJson.encodeToString(snapshot)
        }
    }

    override suspend fun update(
        transform: (WidgetStateSnapshot) -> WidgetStateSnapshot,
    ): WidgetStateSnapshot {
        var result = WidgetStateSnapshot()
        appContext.widgetSnapshotDataStore.edit { prefs ->
            val current = prefs[KEY_SNAPSHOT]?.let { raw ->
                runCatching { WidgetSnapshotJson.decodeFromString<WidgetStateSnapshot>(raw) }.getOrNull()
            } ?: WidgetStateSnapshot()
            result = transform(current)
            prefs[KEY_SNAPSHOT] = WidgetSnapshotJson.encodeToString(result)
        }
        return result
    }
}

interface WidgetRefresher {
    suspend fun refreshAll()
}

class GlanceWidgetRefresher(
    private val appContext: Context,
) : WidgetRefresher {
    override suspend fun refreshAll() {
        runCatching { VehicleControlsWidget().updateAll(appContext) }
        runCatching { VehicleRangeWidget().updateAll(appContext) }
    }
}
