package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "medidesk_prefs")

data class PharmacySettings(
    val pharmacyName: String = "GreenCare Pharmacy",
    val pharmacyAddress: String = "House 14, Road 7, Dhanmondi, Dhaka",
    val pharmacyPhone: String = "+880 1711-000000",
    val licenseNo: String = "DGDA-DHK-20489",
    val defaultVatPercent: Double = 0.0,
    val thermalWidthMm: Int = 80,
    val receiptFooter: String = "Thank you! Please check medicines before leaving.",
    val openingCashBalance: Double = 0.0,
    val language: AppLanguage = AppLanguage.EN,
    val themePreference: ThemePreference = ThemePreference.LIGHT,
    val loggedInUserId: Long = -1L
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val PHARMACY_NAME = stringPreferencesKey("pharmacy_name")
        val PHARMACY_ADDRESS = stringPreferencesKey("pharmacy_address")
        val PHARMACY_PHONE = stringPreferencesKey("pharmacy_phone")
        val LICENSE_NO = stringPreferencesKey("license_no")
        val VAT_PERCENT = doublePreferencesKey("vat_percent")
        val THERMAL_WIDTH = intPreferencesKey("thermal_width")
        val RECEIPT_FOOTER = stringPreferencesKey("receipt_footer")
        val OPENING_CASH = doublePreferencesKey("opening_cash")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME = stringPreferencesKey("theme")
        val LOGGED_IN_USER_ID = longPreferencesKey("logged_in_user_id")
        val DEVICE_ID = stringPreferencesKey("sync_device_id")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val HAS_PENDING_LOCAL_CHANGES = booleanPreferencesKey("has_pending_local_changes")
        val PENDING_DELETES = stringSetPreferencesKey("pending_deletes")
    }

    val settingsFlow: Flow<PharmacySettings> = context.dataStore.data.map { prefs ->
        PharmacySettings(
            pharmacyName = prefs[Keys.PHARMACY_NAME] ?: "MediDesk Pharmacy",
            pharmacyAddress = prefs[Keys.PHARMACY_ADDRESS] ?: "",
            pharmacyPhone = prefs[Keys.PHARMACY_PHONE] ?: "",
            licenseNo = prefs[Keys.LICENSE_NO] ?: "",
            defaultVatPercent = prefs[Keys.VAT_PERCENT] ?: 0.0,
            thermalWidthMm = prefs[Keys.THERMAL_WIDTH] ?: 80,
            receiptFooter = prefs[Keys.RECEIPT_FOOTER] ?: "Thank you for visiting.",
            openingCashBalance = prefs[Keys.OPENING_CASH] ?: 0.0,
            language = if (prefs[Keys.LANGUAGE] == AppLanguage.BN.code) AppLanguage.BN else AppLanguage.EN,
            themePreference = ThemePreference.entries.firstOrNull { it.name == prefs[Keys.THEME] }
                ?: ThemePreference.LIGHT,
            loggedInUserId = prefs[Keys.LOGGED_IN_USER_ID] ?: -1L
        )
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang.code }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setLoggedInUserId(userId: Long) {
        context.dataStore.edit { it[Keys.LOGGED_IN_USER_ID] = userId }
    }

    suspend fun setOpeningCash(amount: Double) {
        context.dataStore.edit { it[Keys.OPENING_CASH] = amount }
    }

    suspend fun updateProfile(
        name: String,
        address: String,
        phone: String,
        license: String,
        vatPercent: Double,
        thermalWidthMm: Int,
        footer: String
    ) {
        context.dataStore.edit {
            it[Keys.PHARMACY_NAME] = name.trim()
            it[Keys.PHARMACY_ADDRESS] = address.trim()
            it[Keys.PHARMACY_PHONE] = phone.trim()
            it[Keys.LICENSE_NO] = license.trim()
            it[Keys.VAT_PERCENT] = vatPercent.coerceIn(0.0, 30.0)
            it[Keys.THERMAL_WIDTH] = if (thermalWidthMm == 58) 58 else 80
            it[Keys.RECEIPT_FOOTER] = footer.trim()
        }
    }

    suspend fun applyRemoteSettings(
        name: String,
        address: String,
        phone: String,
        license: String,
        vatPercent: Double,
        thermalWidthMm: Int,
        footer: String,
        openingCash: Double
    ) {
        context.dataStore.edit {
            it[Keys.PHARMACY_NAME] = name
            it[Keys.PHARMACY_ADDRESS] = address
            it[Keys.PHARMACY_PHONE] = phone
            it[Keys.LICENSE_NO] = license
            it[Keys.VAT_PERCENT] = vatPercent.coerceIn(0.0, 30.0)
            it[Keys.THERMAL_WIDTH] = if (thermalWidthMm == 58) 58 else 80
            it[Keys.RECEIPT_FOOTER] = footer
            it[Keys.OPENING_CASH] = openingCash.coerceAtLeast(0.0)
        }
    }

    suspend fun getOrCreateDeviceId(): String {
        var id = ""
        context.dataStore.edit {
            val existing = it[Keys.DEVICE_ID]
            if (!existing.isNullOrBlank()) {
                id = existing
            } else {
                id = "and_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12)
                it[Keys.DEVICE_ID] = id
            }
        }
        return id
    }

    suspend fun setLastSyncAt(timestamp: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNC_AT] = timestamp }
    }

    fun lastSyncAtFlow(): Flow<Long> = context.dataStore.data.map { it[Keys.LAST_SYNC_AT] ?: 0L }

    suspend fun setHasPendingLocalChanges(pending: Boolean) {
        context.dataStore.edit { it[Keys.HAS_PENDING_LOCAL_CHANGES] = pending }
    }

    fun hasPendingLocalChangesFlow(): Flow<Boolean> =
        context.dataStore.data.map { it[Keys.HAS_PENDING_LOCAL_CHANGES] ?: false }

    suspend fun addPendingDeletes(paths: Collection<String>) {
        if (paths.isEmpty()) return
        context.dataStore.edit {
            val current = it[Keys.PENDING_DELETES]?.toMutableSet() ?: mutableSetOf()
            current.addAll(paths)
            it[Keys.PENDING_DELETES] = current
            it[Keys.HAS_PENDING_LOCAL_CHANGES] = true
        }
    }

    suspend fun clearPendingDeletes(sentPaths: Collection<String>? = null) {
        context.dataStore.edit {
            if (sentPaths == null) {
                it[Keys.PENDING_DELETES] = emptySet()
            } else {
                val current = it[Keys.PENDING_DELETES]?.toMutableSet() ?: mutableSetOf()
                current.removeAll(sentPaths.toSet())
                it[Keys.PENDING_DELETES] = current
            }
        }
    }

    fun pendingDeletesFlow(): Flow<Set<String>> =
        context.dataStore.data.map { it[Keys.PENDING_DELETES] ?: emptySet() }
}
