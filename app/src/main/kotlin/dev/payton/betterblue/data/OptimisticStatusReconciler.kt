package dev.payton.betterblue.data

import dev.payton.betterblue.bridge.ChargingScheduleDto
import dev.payton.betterblue.bridge.OffPeakWindowDto
import dev.payton.betterblue.bridge.TimeOfDayDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import kotlinx.serialization.Serializable

/**
 * Shared optimistic command mutation and `syncDateMs`-based settling reconciler
 * used by both [dev.payton.betterblue.ui.BetterBlueViewModel] and background
 * home screen widget execution so stale OEM cloud polls never snap controls back.
 */
object OptimisticStatusReconciler {

    const val SETTLE_WINDOW_MS: Long = 45_000L

    @Serializable
    enum class CommandDomain {
        LOCK,
        CLIMATE,
        CHARGE,
        TARGET_SOC,
        SCHEDULE,
    }

    @Serializable
    data class OptimisticPatch(
        val domain: CommandDomain,
        val command: VehicleCommandDto,
        val sentAtMs: Long,
        val baselineSyncDateMs: Long?,
    )

    fun commandDomain(type: String): CommandDomain? = when (type) {
        "lock", "unlock" -> CommandDomain.LOCK
        "startClimate", "stopClimate" -> CommandDomain.CLIMATE
        "startCharge", "stopCharge" -> CommandDomain.CHARGE
        "setTargetSOC" -> CommandDomain.TARGET_SOC
        "setChargingSchedule" -> CommandDomain.SCHEDULE
        else -> null
    }

    fun patchIsReflectedInServerStatus(patch: OptimisticPatch, server: VehicleStatusDto): Boolean =
        when (patch.command.type) {
            "lock" -> server.lockStatus.equals("locked", ignoreCase = true)
            "unlock" -> server.lockStatus.equals("unlocked", ignoreCase = true)
            "startClimate" -> server.climateStatus.airControlOn
            "stopClimate" -> !server.climateStatus.airControlOn
            "startCharge" -> server.evStatus?.charging == true
            "stopCharge" -> server.evStatus?.charging == false
            "setTargetSOC" -> {
                val acOk = patch.command.acLevel == null || server.evStatus?.targetSocAC?.toInt() == patch.command.acLevel
                val dcOk = patch.command.dcLevel == null || server.evStatus?.targetSocDC?.toInt() == patch.command.dcLevel
                acOk && dcOk
            }
            else -> false
        }

    fun reconcile(
        serverStatus: VehicleStatusDto,
        patches: MutableMap<CommandDomain, OptimisticPatch>,
        nowMs: Long = System.currentTimeMillis(),
    ): VehicleStatusDto {
        if (patches.isEmpty()) return serverStatus
        var result = serverStatus
        val toRemove = mutableListOf<CommandDomain>()
        for ((domain, patch) in patches) {
            val settledByMatch = patchIsReflectedInServerStatus(patch, serverStatus)
            val syncedAfterCommand = serverStatus.syncDateMs != null &&
                serverStatus.syncDateMs!! >= patch.sentAtMs &&
                serverStatus.syncDateMs != patch.baselineSyncDateMs
            val expired = (nowMs - patch.sentAtMs) >= SETTLE_WINDOW_MS
            if (settledByMatch || syncedAfterCommand || expired) {
                toRemove.add(domain)
            } else {
                // Server cache is still stale from before the command — preserve the optimistic state
                result = applyOptimisticCommand(result, patch.command)
            }
        }
        toRemove.forEach { patches.remove(it) }
        return result
    }

    fun applyOptimisticCommand(
        status: VehicleStatusDto,
        command: VehicleCommandDto,
    ): VehicleStatusDto = when (command.type) {
        "lock" -> status.copy(lockStatus = "locked")
        "unlock" -> status.copy(lockStatus = "unlocked")
        "startClimate" -> {
            val opts = command.climateOptions
            status.copy(
                climateStatus = status.climateStatus.copy(
                    airControlOn = true,
                    defrostOn = opts?.defrost ?: status.climateStatus.defrostOn,
                    steeringWheelHeatingOn = (opts?.steeringWheel ?: 0) > 0,
                    temperature = opts?.temperature ?: status.climateStatus.temperature,
                ),
            )
        }
        "stopClimate" -> status.copy(
            climateStatus = status.climateStatus.copy(
                airControlOn = false,
                defrostOn = false,
                steeringWheelHeatingOn = false,
            ),
        )
        "startCharge" -> status.copy(
            evStatus = status.evStatus?.copy(charging = true),
        )
        "stopCharge" -> status.copy(
            evStatus = status.evStatus?.copy(charging = false, chargeSpeed = 0.0),
        )
        "setTargetSOC" -> {
            val ev = status.evStatus
            status.copy(
                evStatus = ev?.copy(
                    targetSocAC = command.acLevel?.toDouble() ?: ev.targetSocAC,
                    targetSocDC = command.dcLevel?.toDouble() ?: ev.targetSocDC,
                ),
            )
        }
        "setChargingSchedule" -> {
            val ev = status.evStatus
            val sh = command.startHour
            val sm = command.startMinute
            val eh = command.endHour
            val em = command.endMinute
            if (ev != null && sh != null && sm != null && eh != null && em != null) {
                status.copy(
                    evStatus = ev.copy(
                        chargingSchedule = ChargingScheduleDto(
                            offPeakWindow = OffPeakWindowDto(
                                start = TimeOfDayDto(sh, sm),
                                end = TimeOfDayDto(eh, em),
                            ),
                            offPeakPreference = ev.chargingSchedule?.offPeakPreference,
                        ),
                    ),
                )
            } else {
                status
            }
        }
        else -> status
    }
}
