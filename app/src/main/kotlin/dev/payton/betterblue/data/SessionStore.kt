package dev.payton.betterblue.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.payton.betterblue.bridge.AuthTokenDto
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.bridge.TemperatureDto
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.betterBlueDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "betterblue_sessions_v2",
)

private val SessionJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
enum class TemperatureDisplayUnit(val symbol: String, val label: String) {
    FAHRENHEIT("°F", "Fahrenheit (°F)"),
    CELSIUS("°C", "Celsius (°C)");

    fun format(value: Double, sourceUnit: String): String {
        val converted = convert(value, sourceUnit)
        return if (this == CELSIUS) {
            val snapped = kotlin.math.round(converted * 2.0) / 2.0
            if (snapped % 1.0 == 0.0) "${snapped.toInt()}°C" else "${"%.1f".format(snapped)}°C"
        } else {
            "${kotlin.math.round(converted).toInt()}°F"
        }
    }

    fun convert(value: Double, sourceUnit: String): Double {
        // Guard against OEM API quirks (e.g., Hyundai/Kia USA returning a Fahrenheit
        // HVAC setpoint like 77 with unit=0 / missing unit, which parses as "celsius").
        // Valid cabin HVAC setpoints are ~14..32°C or ~55..90°F.
        val declaredCelsius = sourceUnit.equals("celsius", ignoreCase = true)
        val effectiveIsCelsius = when {
            declaredCelsius && value >= 45.0 -> false
            !declaredCelsius && value in 10.0..35.0 -> true
            else -> declaredCelsius
        }
        return when {
            effectiveIsCelsius && this == FAHRENHEIT -> (value * 9.0 / 5.0) + 32.0
            !effectiveIsCelsius && this == CELSIUS -> (value - 32.0) * 5.0 / 9.0
            else -> value
        }
    }
}

@Serializable
enum class DistanceDisplayUnit(val abbreviation: String, val label: String) {
    MILES("mi", "Miles (mi)"),
    KILOMETERS("km", "Kilometers (km)");

    fun convert(length: Double, sourceUnit: String): Double {
        val srcIsKm = sourceUnit.equals("kilometers", ignoreCase = true)
        return when {
            srcIsKm && this == MILES -> length / 1.609344
            !srcIsKm && this == KILOMETERS -> length * 1.609344
            else -> length
        }
    }

    fun format(length: Double, sourceUnit: String): String {
        val converted = convert(length, sourceUnit)
        return "${"%,d".format(kotlin.math.round(converted).toLong())} $abbreviation"
    }

    fun formatCompact(length: Double, sourceUnit: String): String {
        val converted = convert(length, sourceUnit)
        return "${"%,d".format(kotlin.math.round(converted).toLong())}$abbreviation"
    }
}

@Serializable
enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

@Serializable
enum class VehicleTitleStyle(val label: String) {
    NORMAL("Normal"),
    BOLD_CONDENSED("Bold & Condensed"),
    THIN_CONDENSED("Thin & Condensed"),
    BOLD_EXPANDED_ROUNDED("Bold, Expanded & Rounded"),
    THIN_EXPANDED_SHARP("Thin & Expanded");

    fun next(): VehicleTitleStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

@Serializable
data class ClimatePreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val options: ClimateOptionsDto,
)

fun defaultClimatePresets(): List<ClimatePreset> = listOf(
    ClimatePreset(
        id = "preset-warm-up",
        name = "Warm Up",
        options = ClimateOptionsDto(
            climate = true,
            temperature = TemperatureDto("fahrenheit", 72.0),
            defrost = false,
            duration = 10,
            steeringWheel = 1,
            rearDefrost = false,
        ),
    ),
    ClimatePreset(
        id = "preset-cool-down",
        name = "Cool Down",
        options = ClimateOptionsDto(
            climate = true,
            temperature = TemperatureDto("fahrenheit", 68.0),
            defrost = false,
            duration = 10,
            frontLeftSeat = 2,
            frontLeftVentilation = true,
        ),
    ),
    ClimatePreset(
        id = "preset-winter-defrost",
        name = "Winter Defrost",
        options = ClimateOptionsDto(
            climate = true,
            temperature = TemperatureDto("fahrenheit", 74.0),
            defrost = true,
            duration = 15,
            frontLeftSeat = 3,
            frontRightSeat = 2,
            steeringWheel = 1,
            rearDefrost = true,
        ),
    ),
)

@Serializable
data class CustomCarPhoto(
    val originalPath: String,
    val cutoutPath: String? = null,
    val removeBackground: Boolean = false,
    val updatedAtMs: Long = 0L,
) {
    val activePath: String
        get() = if (removeBackground && !cutoutPath.isNullOrBlank()) cutoutPath else originalPath
}

@Serializable
data class AppPreferences(
    val temperatureUnit: TemperatureDisplayUnit = TemperatureDisplayUnit.FAHRENHEIT,
    val distanceUnit: DistanceDisplayUnit = DistanceDisplayUnit.MILES,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val redactPII: Boolean = true,
    val climatePresets: List<ClimatePreset> = defaultClimatePresets(),
    val customCarPhotos: Map<String, CustomCarPhoto> = emptyMap(),
    val hiddenSurroundViewVins: Set<String> = emptySet(),
    val preferRangeOverPercent: Boolean = false,
    val biometricToConfirm: Boolean = false,
    val vehicleTitleStyle: VehicleTitleStyle = VehicleTitleStyle.NORMAL,
)

/**
 * Multi-account persisted session state. Plaintext password/PIN are NEVER
 * written; when `staySignedIn == true`, only Keystore AES-GCM ciphertext is
 * stored in [encryptedCredentials].
 */
@Serializable
data class StoredAccount(
    val accountKey: String,
    val accountId: String = UUID.randomUUID().toString(),
    val brand: Brand,
    val region: Region,
    val username: String,
    val staySignedIn: Boolean = false,
    val encryptedCredentials: String? = null,
    val deviceId: String? = null,
    val rememberMeToken: String? = null,
    val refreshToken: String? = null,
    val authToken: AuthTokenDto? = null,
) {
    val displayTitle: String get() = "${brand.displayName} ${region.displayName}"

    companion object {
        fun keyFor(brand: Brand, region: Region, username: String): String =
            "${brand.wireValue}:${region.wireValue}:${username.trim().lowercase()}"
    }
}

@Serializable
data class StoredAccountsState(
    val activeAccountKey: String? = null,
    val accounts: List<StoredAccount> = emptyList(),
)

interface SessionRepository {
    suspend fun loadAccountsState(): StoredAccountsState
    suspend fun upsertAccount(account: StoredAccount, makeActive: Boolean = true): StoredAccountsState
    suspend fun setActiveAccount(accountKey: String?): StoredAccountsState
    suspend fun removeAccount(accountKey: String): StoredAccountsState
    suspend fun loadPreferences(): AppPreferences
    suspend fun savePreferences(preferences: AppPreferences)
}

class DataStoreSessionRepository(
    private val appContext: Context,
) : SessionRepository {

    private companion object {
        val KEY_ACCOUNTS_STATE = stringPreferencesKey("accounts_state_json")
        val KEY_PREFERENCES = stringPreferencesKey("app_preferences_json")
    }

    override suspend fun loadAccountsState(): StoredAccountsState {
        val prefs = appContext.betterBlueDataStore.data.first()
        val raw = prefs[KEY_ACCOUNTS_STATE] ?: return StoredAccountsState()
        return runCatching {
            SessionJson.decodeFromString<StoredAccountsState>(raw)
        }.getOrDefault(StoredAccountsState())
    }

    override suspend fun upsertAccount(
        account: StoredAccount,
        makeActive: Boolean,
    ): StoredAccountsState {
        var result = StoredAccountsState()
        appContext.betterBlueDataStore.edit { prefs ->
            val current = prefs[KEY_ACCOUNTS_STATE]?.let { raw ->
                runCatching { SessionJson.decodeFromString<StoredAccountsState>(raw) }.getOrNull()
            } ?: StoredAccountsState()
            val updatedList = current.accounts.filterNot { it.accountKey == account.accountKey } + account
            result = current.copy(
                activeAccountKey = if (makeActive) account.accountKey else current.activeAccountKey,
                accounts = updatedList,
            )
            prefs[KEY_ACCOUNTS_STATE] = SessionJson.encodeToString(result)
        }
        return result
    }

    override suspend fun setActiveAccount(accountKey: String?): StoredAccountsState {
        var result = StoredAccountsState()
        appContext.betterBlueDataStore.edit { prefs ->
            val current = prefs[KEY_ACCOUNTS_STATE]?.let { raw ->
                runCatching { SessionJson.decodeFromString<StoredAccountsState>(raw) }.getOrNull()
            } ?: StoredAccountsState()
            result = current.copy(activeAccountKey = accountKey)
            prefs[KEY_ACCOUNTS_STATE] = SessionJson.encodeToString(result)
        }
        return result
    }

    override suspend fun removeAccount(accountKey: String): StoredAccountsState {
        var result = StoredAccountsState()
        appContext.betterBlueDataStore.edit { prefs ->
            val current = prefs[KEY_ACCOUNTS_STATE]?.let { raw ->
                runCatching { SessionJson.decodeFromString<StoredAccountsState>(raw) }.getOrNull()
            } ?: StoredAccountsState()
            val remaining = current.accounts.filterNot { it.accountKey == accountKey }
            val nextActive = if (current.activeAccountKey == accountKey) {
                remaining.firstOrNull()?.accountKey
            } else {
                current.activeAccountKey
            }
            result = StoredAccountsState(activeAccountKey = nextActive, accounts = remaining)
            prefs[KEY_ACCOUNTS_STATE] = SessionJson.encodeToString(result)
        }
        return result
    }

    override suspend fun loadPreferences(): AppPreferences {
        val prefs = appContext.betterBlueDataStore.data.first()
        val raw = prefs[KEY_PREFERENCES] ?: return AppPreferences()
        return runCatching {
            SessionJson.decodeFromString<AppPreferences>(raw)
        }.getOrDefault(AppPreferences())
    }

    override suspend fun savePreferences(preferences: AppPreferences) {
        appContext.betterBlueDataStore.edit { prefs ->
            prefs[KEY_PREFERENCES] = SessionJson.encodeToString(preferences)
        }
    }
}
