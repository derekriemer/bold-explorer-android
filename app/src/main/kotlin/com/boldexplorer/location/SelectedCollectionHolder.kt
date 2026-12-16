package com.boldexplorer.location

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Durable storage for the selected collection id, so it survives process death (#97). */
interface SelectedCollectionStore {
    fun load(): Long?

    fun save(id: Long?)
}

/** In-memory store; used by tests and as a no-persistence default. */
class InMemorySelectedCollectionStore(
    private var value: Long? = null,
) : SelectedCollectionStore {
    override fun load(): Long? = value

    override fun save(id: Long?) {
        value = id
    }
}

/** SharedPreferences-backed store. Synchronous so the id is available at construction. */
class SharedPrefsSelectedCollectionStore(
    context: Context,
) : SelectedCollectionStore {
    private val prefs = context.getSharedPreferences("bold_explorer_selection", Context.MODE_PRIVATE)

    override fun load(): Long? = if (prefs.contains(KEY)) prefs.getLong(KEY, -1L) else null

    override fun save(id: Long?) {
        prefs.edit().apply { if (id == null) remove(KEY) else putLong(KEY, id) }.apply()
    }

    private companion object {
        const val KEY = "selected_collection_id"
    }
}

/**
 * App-wide source of truth for the selected collection. All screens (GPS, Waypoints, Trails) read
 * from and write to this holder so that selecting a collection anywhere propagates everywhere.
 * The selection is persisted and restored on construction, so a cold start keeps the last choice.
 *
 * A singleton because every screen's ViewModel is a distinct Hilt-managed instance; they must all
 * share one flow to stay in sync.
 */
@Singleton
class SelectedCollectionHolder(
    private val store: SelectedCollectionStore,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(SharedPrefsSelectedCollectionStore(context))

    private val _selectedCollectionId = MutableStateFlow(store.load())
    val selectedCollectionId: StateFlow<Long?> = _selectedCollectionId.asStateFlow()

    /** Select [id] as the active collection across the entire app. */
    fun select(id: Long?) {
        _selectedCollectionId.value = id
        store.save(id)
    }
}
