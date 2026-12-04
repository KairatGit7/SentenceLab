package org.sentencelab.storage

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import androidx.datastore.preferences.core.Preferences as PreferenceValues

private val Context.labPreferences by preferencesDataStore("sentencelab")

data class Preferences(
    val theme: String = "system",
    val language: String = "system",
    val explanations: String = "system",
    val translation: String = "after",
    val dynamic: Boolean = true,
    val haptic: Boolean = true,
    val advance: Boolean = false,
    val goal: Int = 10,
)

class PreferenceStore(context: Context) {
    private val store = context.labPreferences
    val settings = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map(::read)

    private fun read(values: PreferenceValues) = with(values) {
        Preferences(
            theme = this[stringPreferencesKey("theme")] ?: "system",
            language = this[stringPreferencesKey("language")] ?: "system",
            explanations = this[stringPreferencesKey("explanations")] ?: "system",
            translation = this[stringPreferencesKey("translation")] ?: "after",
            dynamic = this[booleanPreferencesKey("dynamic")] ?: true,
            haptic = this[booleanPreferencesKey("haptic")] ?: true,
            advance = this[booleanPreferencesKey("advance")] ?: false,
            goal = this[intPreferencesKey("goal")] ?: 10,
        )
    }

    suspend fun update(change: (Preferences) -> Preferences) {
        store.edit {
            val settings = change(read(it))
            it[stringPreferencesKey("theme")] = settings.theme
            it[stringPreferencesKey("language")] = settings.language
            it[stringPreferencesKey("explanations")] = settings.explanations
            it[stringPreferencesKey("translation")] = settings.translation
            it[booleanPreferencesKey("dynamic")] = settings.dynamic
            it[booleanPreferencesKey("haptic")] = settings.haptic
            it[booleanPreferencesKey("advance")] = settings.advance
            it[intPreferencesKey("goal")] = settings.goal
        }
    }
}
