package dev.payton.betterblue.widget

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import dev.payton.betterblue.BetterBlueApplication
import dev.payton.betterblue.MainActivity

object WidgetActionParams {
    val VIN = ActionParameters.Key<String>("vin")
}

class StopClimateActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val vin = parameters[WidgetActionParams.VIN]
        val app = context.applicationContext as? BetterBlueApplication
        if (app != null) {
            app.enqueueWidgetCommand(vin = vin, commandType = "stopClimate")
        } else {
            WidgetCommandWorker.enqueue(context.applicationContext, vin, "stopClimate")
        }
    }
}

class RefreshWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val vin = parameters[WidgetActionParams.VIN]
        val app = context.applicationContext as? BetterBlueApplication
        if (app != null) {
            app.enqueueWidgetRefresh(vin = vin)
        } else {
            WidgetRefreshWorker.enqueueImmediate(context.applicationContext, vin)
        }
    }
}

internal fun openAppIntent(
    context: Context,
    vin: String? = null,
    openClimateSheet: Boolean = false,
    openChargingSheet: Boolean = false,
): Intent = Intent(context, MainActivity::class.java).apply {
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    if (!vin.isNullOrBlank()) {
        putExtra(MainActivity.EXTRA_TARGET_VIN, vin)
    }
    if (openClimateSheet) {
        putExtra(MainActivity.EXTRA_OPEN_CLIMATE_SHEET, true)
    }
    if (openChargingSheet) {
        putExtra(MainActivity.EXTRA_OPEN_CHARGING_SHEET, true)
    }
}
