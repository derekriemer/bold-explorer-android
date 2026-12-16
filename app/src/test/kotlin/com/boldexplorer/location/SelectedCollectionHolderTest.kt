package com.boldexplorer.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
}
