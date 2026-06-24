package com.offlinevideocall.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "terms_prefs")

/**
 * Stores whether the user has accepted the terms and conditions and privacy policy.
 */
@Singleton
class TermsPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val acceptedKey = booleanPreferencesKey("terms_accepted")

    val accepted: androidx.datastore.preferences.core.DataStore<androidx.datastore.preferences.core.Preferences> = context.dataStore
        .map { it[acceptedKey] ?: false }

    suspend fun isAccepted(): Boolean = accepted.first()

    suspend fun setAccepted(accepted: Boolean) {
        context.dataStore.edit { it[acceptedKey] = accepted }
    }
}