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
import dev.payton.betterblue.data.CarPhotoBitmapCache
import dev.payton.betterblue.data.CarPhotoProcessor
import dev.payton.betterblue.data.CredentialVault
import dev.payton.betterblue.data.DataStoreSessionRepository
import dev.payton.betterblue.data.FileLaunchCacheStore
import dev.payton.betterblue.data.LaunchCacheStore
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class BetterBlueApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val sharedGateway: BetterBlueGateway by lazy {
        SwiftBetterBlueGateway(applicationContext)
    }
    private val sharedSessionRepository: SessionRepository by lazy {
        DataStoreSessionRepository(applicationContext)
    }
    private val sharedCredentialVault: CredentialVault by lazy {
        AndroidKeystoreCredentialVault()
    }
    private val sharedWidgetSnapshotStore: WidgetSnapshotStore by lazy {
        DataStoreWidgetSnapshotStore(applicationContext)
    }
    private val sharedLaunchCacheStore: LaunchCacheStore by lazy {
        FileLaunchCacheStore(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        warmUpStartupCaches()
    }

    /**
     * Kicks off non-blocking startup warmups as early as [Application.onCreate]
     * so the fast launch cache, active custom car photo, DataStore, and native
     * Swift runtime initialize concurrently with Activity inflation.
     *
     * Overridden as a no-op in test Application subclasses to keep unit tests
     * deterministic.
     */
    protected open fun warmUpStartupCaches() {
        appScope.launch {
            val cached = runCatching { createLaunchCacheStore().preload() }.getOrNull() ?: return@launch
            val active = cached.activeAccount
            val activeVin = active?.selectedVin ?: active?.vehicles?.firstOrNull()?.vin
            val customPhoto = activeVin?.let { cached.preferences.customCarPhotos[it] }
            if (customPhoto != null) {
                runCatching {
                    CarPhotoBitmapCache.getOrDecode(customPhoto.activePath, customPhoto.updatedAtMs)
                }
            }
        }
        appScope.launch {
            val sessions = createSessionRepository()
            runCatching { sessions.loadAccountsState() }
            runCatching { sessions.loadPreferences() }
        }
        appScope.launch {
            runCatching { createWidgetSnapshotStore().load() }
        }
        appScope.launch {
            runCatching { createGateway().initialize() }
        }
    }

    open fun createGateway(): BetterBlueGateway = sharedGateway
    open fun createSessionRepository(): SessionRepository = sharedSessionRepository
    open fun createCredentialVault(): CredentialVault = sharedCredentialVault
    open fun createLocationResolver(): LocationAddressResolver = AndroidLocationAddressResolver(applicationContext)
    open fun createNetworkMonitor(): NetworkStatusMonitor = AndroidNetworkStatusMonitor(applicationContext)
    open fun createSummaryPrinter(): VehicleSummaryPrinter = AndroidVehicleSummaryPrinter()
    open fun createCarPhotoProcessor(): CarPhotoProcessor = AndroidCarPhotoProcessor(applicationContext)
    open fun createBiometricConfirmer(): BiometricConfirmer = AndroidBiometricConfirmer()
    open fun createWidgetSnapshotStore(): WidgetSnapshotStore = sharedWidgetSnapshotStore
    open fun createWidgetRefresher(): WidgetRefresher = GlanceWidgetRefresher(applicationContext)
    open fun createShortcutPublisher(): AssistantShortcutPublisher = AndroidAssistantShortcutPublisher(applicationContext)
    open fun createLaunchCacheStore(): LaunchCacheStore = sharedLaunchCacheStore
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
