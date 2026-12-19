package com.boldexplorer.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test-only store; production uses [SharedPrefsSelectedCollectionStore]. */
class InMemorySelectedCollectionStore(
    private var value: Long? = null,
) : SelectedCollectionStore {
    override fun load(): Long? = value

    override fun save(id: Long?) {
        value = id
    }
}

class SelectedCollectionHolderTest {
    @Test
    fun restoresPersistedSelectionOnConstruction() {
        val store = InMemorySelectedCollectionStore()
        SelectedCollectionHolder(store).select(42L)
        assertEquals(42L, SelectedCollectionHolder(store).selectedCollectionId.value)
    }

    @Test
    fun clearingSelectionPersists() {
        val store = InMemorySelectedCollectionStore(7L)
        val holder = SelectedCollectionHolder(store)
        assertEquals(7L, holder.selectedCollectionId.value)
        holder.select(null)
        assertNull(SelectedCollectionHolder(store).selectedCollectionId.value)
    }

    @Test
    fun staleRestoredIdIsClearedAndPersisted() {
        val store = InMemorySelectedCollectionStore(7L)
        val holder = SelectedCollectionHolder(store)
        holder.clearIfMissing(setOf(1L, 2L))
        assertNull(holder.selectedCollectionId.value)
        assertNull(store.load())
    }

    @Test
    fun existingRestoredIdIsKept() {
        val holder = SelectedCollectionHolder(InMemorySelectedCollectionStore(2L))
        holder.clearIfMissing(setOf(1L, 2L))
        assertEquals(2L, holder.selectedCollectionId.value)
    }
}
