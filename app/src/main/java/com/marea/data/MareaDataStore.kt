package com.marea.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.mareaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "marea_state"
)

/**
 * Persistencia del estado completo: DataStore Preferences + JSON
 * (kotlinx.serialization) leyendo y escribiendo siempre en Dispatchers.IO.
 */
class MareaDataStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val stateKey = stringPreferencesKey("marea_persisted_state_json")

    suspend fun load(): MareaPersistedState = withContext(Dispatchers.IO) {
        val raw = runCatching {
            context.mareaDataStore.data.first()[stateKey]
        }.getOrNull()

        when {
            raw.isNullOrBlank() -> MareaPersistedState.initial()
            else -> runCatching {
                json.decodeFromString<MareaPersistedState>(raw)
            }.getOrElse {
                MareaPersistedState.initial()
            }
        }
    }

    /**
     * Lee, transforma y guarda en una sola edición atómica de DataStore.
     * Lo usan los workers y el receiver de notificaciones, que no tienen
     * acceso al estado en memoria del ViewModel.
     */
    suspend fun update(
        transform: (MareaPersistedState) -> MareaPersistedState
    ): MareaPersistedState = withContext(Dispatchers.IO) {
        var updated = MareaPersistedState.initial()
        runCatching {
            context.mareaDataStore.edit { preferences ->
                val raw = preferences[stateKey]
                val current = if (raw.isNullOrBlank()) {
                    MareaPersistedState.initial()
                } else {
                    runCatching {
                        json.decodeFromString<MareaPersistedState>(raw)
                    }.getOrElse { MareaPersistedState.initial() }
                }
                updated = transform(current)
                preferences[stateKey] = json.encodeToString(updated)
            }
        }
        updated
    }

    suspend fun save(state: MareaPersistedState) {
        withContext(Dispatchers.IO) {
            runCatching {
                context.mareaDataStore.edit { preferences ->
                    preferences[stateKey] = json.encodeToString(state)
                }
            }
        }
    }
}
