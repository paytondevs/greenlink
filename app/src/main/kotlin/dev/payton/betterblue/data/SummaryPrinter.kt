package dev.payton.betterblue.data

import android.app.Activity
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date

interface VehicleSummaryPrinter {
    fun printSummary(activity: Activity, vehicle: VehicleDto, status: VehicleStatusDto?)
}

class AndroidVehicleSummaryPrinter : VehicleSummaryPrinter {
    override fun printSummary(
        activity: Activity,
        vehicle: VehicleDto,
        status: VehicleStatusDto?,
    ) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val jobName = "Greenlink_${vehicle.model.replace(" ", "_")}_${vehicle.vin.takeLast(6)}"
        printManager.print(
            jobName,
            VehicleReportPrintAdapter(vehicle, status),
            PrintAttributes.Builder().build(),
        )
    }
}

private class VehicleReportPrintAdapter(
    private val vehicle: VehicleDto,
    private val status: VehicleStatusDto?,
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("betterblue_vehicle_status.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val titlePaint = Paint().apply {
                textSize = 20f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val bodyPaint = Paint().apply {
                textSize = 12f
                isAntiAlias = true
            }

            var y = 60f
            canvas.drawText("Greenlink Vehicle Telemetry Summary", 48f, y, titlePaint)
            y += 28f
            canvas.drawText(
                "Generated: ${DateFormat.getDateTimeInstance().format(Date())}",
                48f,
                y,
                bodyPaint,
            )
            y += 28f

            val lines = buildList {
                add("Model: ${vehicle.model} (${vehicle.modelYear?.toString() ?: "Year N/A"})")
                add("VIN: ${vehicle.vin}")
                add("Fuel Type: ${vehicle.fuelType.uppercase()}  |  Generation: ${vehicle.generation}")
                add("Odometer: ${"%.0f".format(status?.odometer?.length ?: vehicle.odometer.length)} ${(status?.odometer ?: vehicle.odometer).abbreviation}")
                if (status != null) {
                    add("Lock Status: ${status.lockStatus.uppercase()}")
                    status.evStatus?.let { ev ->
                        add("EV Battery: ${"%.0f".format(ev.evRange.percentage)}% (${"%.0f".format(ev.evRange.range.length)} ${ev.evRange.range.abbreviation})")
                        add("Charging: ${if (ev.charging) "Active (${"%.1f".format(ev.chargeSpeed)} kW)" else ev.plugLabel}")
                        if (ev.targetSocAC != null || ev.targetSocDC != null) {
                            add("Target SOC: AC ${ev.targetSocAC?.toInt() ?: "-"}%  |  DC ${ev.targetSocDC?.toInt() ?: "-"}%")
                        }
                    }
                    status.gasRange?.let { gas ->
                        add("Fuel Level: ${"%.0f".format(gas.percentage)}% (${"%.0f".format(gas.range.length)} ${gas.range.rangeUnitLabel()})")
                    }
                    status.battery12V?.let { add("12V Battery: $it%") }
                    add("Climate: ${if (status.climateStatus.airControlOn) "Running" else "Off"} (${"%.1f".format(status.climateStatus.temperature.value)}${status.climateStatus.temperature.symbol})")
                    status.doorOpen?.let { add("Doors: ${it.summary}") }
                    status.tirePressureWarning?.let { add("Tire Pressure: ${it.summary}") }
                    if (status.hasCoordinates) {
                        add("Location: ${"%.5f".format(status.location.latitude)}, ${"%.5f".format(status.location.longitude)}")
                    }
                }
            }

            for (line in lines) {
                canvas.drawText(line, 48f, y, bodyPaint)
                y += 22f
            }

            document.finishPage(page)
            FileOutputStream(destination.fileDescriptor).use { out ->
                document.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (t: Throwable) {
            callback.onWriteFailed(t.message)
        } finally {
            document.close()
        }
    }
}

private fun dev.payton.betterblue.bridge.DistanceDto.rangeUnitLabel(): String = abbreviation
