package dev.payton.betterblue.assistant

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.payton.betterblue.MainActivity
import dev.payton.betterblue.R
import dev.payton.betterblue.bridge.VehicleDto

interface AssistantShortcutPublisher {
    fun publishForVehicles(vehicles: List<VehicleDto>, activeVin: String?)
    fun clearDynamicShortcuts()
}

data class DynamicShortcutSpec(
    val id: String,
    val feature: String,
    val shortLabel: String,
    val longLabel: String,
    val iconRes: Int,
    val vin: String?,
    val vehicleName: String?,
    val rank: Int,
)

/**
 * Builds and publishes launcher + Google Assistant dynamic shortcuts via
 * [ShortcutManagerCompat] (bridged to Google surfaces by `androidx.core:core-google-shortcuts`).
 */
class AndroidAssistantShortcutPublisher(
    private val appContext: Context,
) : AssistantShortcutPublisher {

    override fun publishForVehicles(vehicles: List<VehicleDto>, activeVin: String?) {
        val active = vehicles.firstOrNull { it.vin == activeVin } ?: vehicles.firstOrNull()
        if (active == null) {
            clearDynamicShortcuts()
            return
        }
        val specs = buildSpecs(active)
        val activeIds = specs.map { it.id }.toSet()
        val staleIds = ALL_DYNAMIC_IDS.filterNot { it in activeIds }
        if (staleIds.isNotEmpty()) {
            runCatching { ShortcutManagerCompat.removeDynamicShortcuts(appContext, staleIds) }
        }
        specs.forEach { spec ->
            val intent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_ASSISTANT_FEATURE, spec.feature)
                spec.vin?.let { putExtra(MainActivity.EXTRA_TARGET_VIN, it) }
                spec.vehicleName?.let { putExtra(MainActivity.EXTRA_TARGET_VEHICLE_NAME, it) }
            }
            val shortcut = ShortcutInfoCompat.Builder(appContext, spec.id)
                .setShortLabel(spec.shortLabel)
                .setLongLabel(spec.longLabel)
                .setIcon(IconCompat.createWithResource(appContext, spec.iconRes))
                .setIntent(intent)
                .setRank(spec.rank)
                .addCapabilityBinding(
                    "actions.intent.OPEN_APP_FEATURE",
                    "feature",
                    listOf(spec.feature),
                )
                .build()
            runCatching { ShortcutManagerCompat.pushDynamicShortcut(appContext, shortcut) }
        }
    }

    override fun clearDynamicShortcuts() {
        runCatching { ShortcutManagerCompat.removeDynamicShortcuts(appContext, ALL_DYNAMIC_IDS) }
    }

    companion object {
        const val ID_LOCK = "dynamic_lock_vehicle"
        const val ID_UNLOCK = "dynamic_unlock_vehicle"
        const val ID_CLIMATE = "dynamic_climate_control"
        const val ID_CHARGING = "dynamic_charging_control"
        const val ID_STATUS = "dynamic_vehicle_status"

        val ALL_DYNAMIC_IDS = listOf(ID_LOCK, ID_UNLOCK, ID_CLIMATE, ID_CHARGING, ID_STATUS)

        fun buildSpecs(activeVehicle: VehicleDto): List<DynamicShortcutSpec> {
            val shortModel = activeVehicle.model.trim().take(16).ifBlank { "car" }
            val fullName = buildString {
                activeVehicle.modelYear?.let { append("$it ") }
                append(activeVehicle.model)
            }.trim().ifBlank { "vehicle" }

            val fourth = if (activeVehicle.hasElectricCapability) {
                DynamicShortcutSpec(
                    id = ID_CHARGING,
                    feature = "charging",
                    shortLabel = "Charging",
                    longLabel = "Charging for $fullName",
                    iconRes = R.drawable.ic_widget_charge,
                    vin = activeVehicle.vin,
                    vehicleName = fullName,
                    rank = 3,
                )
            } else {
                DynamicShortcutSpec(
                    id = ID_STATUS,
                    feature = "status",
                    shortLabel = "Status",
                    longLabel = "$fullName status",
                    iconRes = R.drawable.ic_widget_car,
                    vin = activeVehicle.vin,
                    vehicleName = fullName,
                    rank = 3,
                )
            }

            return listOf(
                DynamicShortcutSpec(
                    id = ID_LOCK,
                    feature = "lock",
                    shortLabel = "Lock $shortModel",
                    longLabel = "Lock $fullName",
                    iconRes = R.drawable.ic_widget_lock,
                    vin = activeVehicle.vin,
                    vehicleName = fullName,
                    rank = 0,
                ),
                DynamicShortcutSpec(
                    id = ID_UNLOCK,
                    feature = "unlock",
                    shortLabel = "Unlock $shortModel",
                    longLabel = "Unlock $fullName",
                    iconRes = R.drawable.ic_widget_unlock,
                    vin = activeVehicle.vin,
                    vehicleName = fullName,
                    rank = 1,
                ),
                DynamicShortcutSpec(
                    id = ID_CLIMATE,
                    feature = "climate",
                    shortLabel = "Climate",
                    longLabel = "Climate for $fullName",
                    iconRes = R.drawable.ic_widget_climate,
                    vin = activeVehicle.vin,
                    vehicleName = fullName,
                    rank = 2,
                ),
                fourth,
            )
        }
    }
}
