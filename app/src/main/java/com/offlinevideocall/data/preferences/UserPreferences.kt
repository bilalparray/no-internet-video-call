package com.offlinevideocall.data.preferences

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "offline_video_call_prefs")

/**
 * Persists lightweight user preferences (currently the display name advertised to peers).
 */
@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val deviceNameKey = stringPreferencesKey("device_name")

    val deviceName: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[deviceNameKey] ?: defaultName()
    }

    suspend fun currentDeviceName(): String = deviceName.first()

    suspend fun setDeviceName(name: String) {
        context.dataStore.edit { it[deviceNameKey] = name.trim().ifBlank { defaultName() } }
    }

    private fun defaultName(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
}
