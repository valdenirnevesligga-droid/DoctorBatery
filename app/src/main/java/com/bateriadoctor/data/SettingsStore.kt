package com.bateriadoctor.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    private val kTemp = booleanPreferencesKey("alert_temp")
    private val kHigh = booleanPreferencesKey("alert_high")
    private val kHighPct = intPreferencesKey("high_pct")
    private val kLow = booleanPreferencesKey("alert_low")
    private val kCable = booleanPreferencesKey("alert_cable")
    private val kContinuous = booleanPreferencesKey("continuous")

    val flow: Flow<Settings> = store.data.map { p ->
        val d = Settings()
        Settings(
            alertTemp = p[kTemp] ?: d.alertTemp,
            alertHigh = p[kHigh] ?: d.alertHigh,
            highPct = p[kHighPct] ?: d.highPct,
            alertLow = p[kLow] ?: d.alertLow,
            alertCable = p[kCable] ?: d.alertCable,
            continuous = p[kContinuous] ?: d.continuous,
        )
    }

    suspend fun current(): Settings = flow.first()

    suspend fun save(s: Settings) {
        store.edit { p ->
            p[kTemp] = s.alertTemp
            p[kHigh] = s.alertHigh
            p[kHighPct] = s.highPct
            p[kLow] = s.alertLow
            p[kCable] = s.alertCable
            p[kContinuous] = s.continuous
        }
    }
}
