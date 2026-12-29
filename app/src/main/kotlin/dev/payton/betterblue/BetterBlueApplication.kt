package dev.payton.betterblue

import android.app.Application
import dev.payton.betterblue.assistant.AndroidAssistantShortcutPublisher
import dev.payton.betterblue.assistant.AssistantShortcutPublisher
import dev.payton.betterblue.assistant.AssistantVehicleController
import dev.payton.betterblue.bridge.BetterBlueGateway
import dev.payton.betterblue.bridge.SwiftBetterBlueGateway
import dev.payton.betterblue.data.AndroidBiometricConfirmer
import dev.payton.betterblue.data.AndroidCarPhotoProcessor
import dev.payton.betterblue.data.AndroidKeystoreCredentialVault
import dev.payton.betterblue.data.AndroidLocationAddressResolver
import dev.payton.betterblue.data.AndroidNetworkStatusMonitor
import dev.payton.betterblue.data.AndroidVehicleSummaryPrinter
import dev.payton.betterblue.data.BiometricConfirmer
import dev.payton.betterblue.data.CarPhotoProcessor
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.DataStoreSessionRepository
import dev.payton.betterblue.data.LocationAddressResolver
import dev.payton.betterblue.data.NetworkStatusMonitor
import dev.payton.betterblue.data.SessionRepository
import dev.payton.betterblue.data.VehicleSummaryPrinter
import dev.payton.betterblue.widget.DataStoreWidgetSnapshotStore
import dev.payton.betterblue.widget.GlanceWidgetRefresher
import dev.payton.betterblue.widget.WidgetCommandWorker
import dev.payton.betterblue.widget.WidgetRefresher
import dev.payton.betterblue.widget.WidgetRefreshWorker
import dev.payton.betterblue.widget.WidgetSnapshotStore

open class BetterBlueApplication : Application() {
    open fun createGateway(): BetterBlueGateway = SwiftBetterBlueGateway(applicationContext)
    open fun createSessionRepository(): SessionRepository = DataStoreSessionRepository(applicationContext)
    open fun createCredentialVault(): CredentialVault = AndroidKeystoreCredentialVault()
    open fun createLocationResolver(): LocationAddressResolver = AndroidLocationAddressResolver(applicationContext)
    open fun createNetworkMonitor(): NetworkStatusMonitor = AndroidNetworkStatusMonitor(applicationContext)
    open fun createSummaryPrinter(): VehicleSummaryPrinter = AndroidVehicleSummaryPrinter()
    open fun createCarPhotoProcessor(): CarPhotoProcessor = AndroidCarPhotoProcessor(applicationContext)
    open fun createBiometricConfirmer(): BiometricConfirmer = AndroidBiometricConfirmer()
    open fun createWidgetSnapshotStore(): WidgetSnapshotStore = DataStoreWidgetSnapshotStore(applicationContext)
    open fun createWidgetRefresher(): WidgetRefresher = GlanceWidgetRefresher(applicationContext)
    open fun createShortcutPublisher(): AssistantShortcutPublisher = AndroidAssistantShortcutPublisher(applicationContext)
    open fun createAssistantVehicleController(): AssistantVehicleController = AssistantVehicleController(
        gateway = createGateway(),
        sessionRepository = createSessionRepository(),
        credentialVault = createCredentialVault(),
        snapshotStore = createWidgetSnapshotStore(),
        widgetRefresher = createWidgetRefresher(),
        locationResolver = createLocationResolver(),
    )
    open fun enqueueWidgetCommand(vin: String?, commandType: String) {
        WidgetCommandWorker.enqueue(applicationContext, vin, commandType)
    }
    open fun enqueueWidgetRefresh(vin: String? = null) {
        WidgetRefreshWorker.enqueueImmediate(applicationContext, vin)
    }
}
