package com.watchreader.library

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.watchreader.core.LibraryState
import com.watchreader.core.StateCodec
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object LibraryMutationLock {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withLock(root: File, block: suspend () -> T): T {
        val key = runCatching { root.canonicalPath }.getOrElse { root.absolutePath }
        val mutex = locks.computeIfAbsent(key) { Mutex() }
        return mutex.withLock { block() }
    }
}

class LibraryStore(context: Context) {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("watchreader-library.preferences_pb") }
    )
    private val snapshot = stringPreferencesKey("snapshot")

    val state: Flow<LibraryState> = store.data.map { StateCodec.decode(it[snapshot]) }

    suspend fun update(transform: (LibraryState) -> LibraryState) {
        store.edit { prefs -> prefs[snapshot] = StateCodec.encode(transform(StateCodec.decode(prefs[snapshot])).normalized()) }
    }

    suspend fun replace(state: LibraryState) { store.edit { it[snapshot] = StateCodec.encode(state.normalized()) } }
}
