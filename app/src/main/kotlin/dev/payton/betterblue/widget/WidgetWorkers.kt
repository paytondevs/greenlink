package dev.payton.betterblue.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.payton.betterblue.BetterBlueApplication
import dev.payton.betterblue.bridge.VehicleCommandDto
import java.util.concurrent.TimeUnit

class WidgetCommandWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val commandType = inputData.getString(KEY_COMMAND_TYPE) ?: return Result.failure()
        val vin = inputData.getString(KEY_VIN)
        val command = when (commandType) {
            "lock" -> VehicleCommandDto.lock()
            "unlock" -> VehicleCommandDto.unlock()
            "stopClimate" -> VehicleCommandDto.stopClimate()
            "startCharge" -> VehicleCommandDto.startCharge()
            "stopCharge" -> VehicleCommandDto.stopCharge()
            else -> return Result.failure()
        }

        val app = applicationContext as? BetterBlueApplication ?: return Result.failure()
        val controller = WidgetVehicleController(
            gateway = app.createGateway(),
            sessionRepository = app.createSessionRepository(),
            credentialVault = app.createCredentialVault(),
            snapshotStore = app.createWidgetSnapshotStore(),
            widgetRefresher = app.createWidgetRefresher(),
        )
        return when (controller.executeCommand(vin = vin, command = command)) {
            is WidgetCommandResult.Success -> Result.success()
            is WidgetCommandResult.NotSignedIn -> Result.failure()
            is WidgetCommandResult.Failed -> Result.failure()
        }
    }

    companion object {
        const val KEY_VIN = "vin"
        const val KEY_COMMAND_TYPE = "command_type"
        private const val UNIQUE_WORK_PREFIX = "greenlink_widget_cmd_"

        fun enqueue(context: Context, vin: String?, commandType: String) {
            val builder = OneTimeWorkRequestBuilder<WidgetCommandWorker>()
                .setInputData(
                    workDataOf(
                        KEY_VIN to vin,
                        KEY_COMMAND_TYPE to commandType,
                    ),
                )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$UNIQUE_WORK_PREFIX$commandType",
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
        }
    }
}

class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val vin = inputData.getString(KEY_VIN)
        val app = applicationContext as? BetterBlueApplication ?: return Result.failure()
        val controller = WidgetVehicleController(
            gateway = app.createGateway(),
            sessionRepository = app.createSessionRepository(),
            credentialVault = app.createCredentialVault(),
            snapshotStore = app.createWidgetSnapshotStore(),
            widgetRefresher = app.createWidgetRefresher(),
        )
        controller.refreshStatus(vin = vin, cached = true)
        return Result.success()
    }

    companion object {
        const val KEY_VIN = "vin"
        private const val PERIODIC_WORK_NAME = "greenlink_widget_periodic_refresh"
        private const val IMMEDIATE_WORK_NAME = "greenlink_widget_manual_refresh"

        fun enqueueImmediate(context: Context, vin: String? = null) {
            val builder = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(workDataOf(KEY_VIN to vin))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
        }

        fun ensurePeriodicScheduled(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelPeriodicIfNoWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val controlsIds = manager.getAppWidgetIds(
                ComponentName(context, VehicleControlsWidgetReceiver::class.java),
            )
            val rangeIds = manager.getAppWidgetIds(
                ComponentName(context, VehicleRangeWidgetReceiver::class.java),
            )
            if (controlsIds.isEmpty() && rangeIds.isEmpty()) {
                WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
            }
        }
    }
}
