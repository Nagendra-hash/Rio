package com.jarvis.remote.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.remote.data.model.ModelTier
import com.jarvis.remote.data.model.StorageMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "jarvis_rio_prefs")

class JarvisPreferences(private val context: Context) {
    private val keyStorageMode = stringPreferencesKey("storage_mode")
    private val keyDefaultModel = stringPreferencesKey("default_model_tier")
    private val keySearchGrounded = booleanPreferencesKey("default_search_grounded")
    private val keyTtsEnabled = booleanPreferencesKey("tts_enabled")

    val storageMode: Flow<StorageMode> = context.jarvisDataStore.data.map { prefs ->
        StorageMode.fromRaw(prefs[keyStorageMode])
    }

    val defaultModelTier: Flow<ModelTier> = context.jarvisDataStore.data.map { prefs ->
        ModelTier.fromRaw(prefs[keyDefaultModel])
    }

    val defaultSearchGrounded: Flow<Boolean> = context.jarvisDataStore.data.map { prefs ->
        prefs[keySearchGrounded] ?: true
    }

    val ttsEnabled: Flow<Boolean> = context.jarvisDataStore.data.map { prefs ->
        prefs[keyTtsEnabled] ?: true
    }

    suspend fun setStorageMode(mode: StorageMode) {
        context.jarvisDataStore.edit { it[keyStorageMode] = mode.name }
    }

    suspend fun setDefaultModelTier(tier: ModelTier) {
        context.jarvisDataStore.edit { it[keyDefaultModel] = tier.name }
    }

    suspend fun setDefaultSearchGrounded(enabled: Boolean) {
        context.jarvisDataStore.edit { it[keySearchGrounded] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[keyTtsEnabled] = enabled }
    }
}
