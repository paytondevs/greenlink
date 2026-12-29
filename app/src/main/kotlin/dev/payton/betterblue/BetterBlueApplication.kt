package dev.payton.betterblue

import android.app.Application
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

open class BetterBlueApplication : Application() {
    open fun createGateway(): BetterBlueGateway = SwiftBetterBlueGateway(applicationContext)
    open fun createSessionRepository(): SessionRepository = DataStoreSessionRepository(applicationContext)
    open fun createCredentialVault(): CredentialVault = AndroidKeystoreCredentialVault()
    open fun createLocationResolver(): LocationAddressResolver = AndroidLocationAddressResolver(applicationContext)
    open fun createNetworkMonitor(): NetworkStatusMonitor = AndroidNetworkStatusMonitor(applicationContext)
    open fun createSummaryPrinter(): VehicleSummaryPrinter = AndroidVehicleSummaryPrinter()
    open fun createCarPhotoProcessor(): CarPhotoProcessor = AndroidCarPhotoProcessor(applicationContext)
    open fun createBiometricConfirmer(): BiometricConfirmer = AndroidBiometricConfirmer()
}
