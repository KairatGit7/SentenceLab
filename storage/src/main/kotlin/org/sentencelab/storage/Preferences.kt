package org.sentencelab.storage

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import androidx.datastore.preferences.core.Preferences as PreferenceValues

private val obsoleteKeys = listOf("language", "explanations", "translation").map(::stringPreferencesKey)

private val Context.labPreferences by preferencesDataStore("sentencelab", produceMigrations = {
    listOf(object : DataMigration<PreferenceValues> {
        override suspend fun shouldMigrate(currentData: PreferenceValues) = obsoleteKeys.any { it in currentData }
        override suspend fun migrate(currentData: PreferenceValues) = currentData.toMutablePreferences().apply {
            obsoleteKeys.forEach { remove(it) }
        }.toPreferences()
        override suspend fun cleanUp() = Unit
    })
})

data class Preferences(
    val theme: String = "system",
    val dynamic: Boolean = true,
    val haptic: Boolean = true,
    val advance: Boolean = false,
    val goal: Int = 10,
    val unlockPractice: Boolean = false,
)

class PreferenceStore(context: Context) {
    private val store = context.labPreferences
    val settings = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map(::read)

    private fun read(values: PreferenceValues) = with(values) {
        Preferences(
            theme = this[stringPreferencesKey("theme")] ?: "system",
            dynamic = this[booleanPreferencesKey("dynamic")] ?: true,
            haptic = this[booleanPreferencesKey("haptic")] ?: true,
            advance = this[booleanPreferencesKey("advance")] ?: false,
            goal = this[intPreferencesKey("goal")] ?: 10,
            unlockPractice = this[booleanPreferencesKey("unlock_practice")] ?: false,
        )
    }

    suspend fun update(change: (Preferences) -> Preferences) {
        store.edit {
            val settings = change(read(it))
            it[stringPreferencesKey("theme")] = settings.theme
            it[booleanPreferencesKey("dynamic")] = settings.dynamic
            it[booleanPreferencesKey("haptic")] = settings.haptic
            it[booleanPreferencesKey("advance")] = settings.advance
            it[intPreferencesKey("goal")] = settings.goal
            it[booleanPreferencesKey("unlock_practice")] = settings.unlockPractice
        }
    }
}
