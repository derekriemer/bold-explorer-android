package com.boldexplorer.ui.collections

import android.content.Context
import android.content.ContextWrapper
import com.boldexplorer.db.CollectionRepositoryImpl
import com.boldexplorer.db.TrailRepositoryImpl
import com.boldexplorer.db.WaypointRepositoryImpl
import com.boldexplorer.db.createTestDatabase
import com.boldexplorer.location.InMemorySelectedCollectionStore
import com.boldexplorer.location.SelectedCollectionHolder
import com.boldexplorer.shared.location.LocationProvider
import com.boldexplorer.shared.model.LocationSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeLocationProvider : LocationProvider {
    override val locationFlow: Flow<LocationSample> = emptyFlow()
}

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionsViewModelTest {
    private val db = createTestDatabase()
    private val collections = CollectionRepositoryImpl(db)
    private val waypoints = WaypointRepositoryImpl(db)
    private val trails = TrailRepositoryImpl(db)
    private val selectionStore = InMemorySelectedCollectionStore()
    private val selection = SelectedCollectionHolder(selectionStore)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        CollectionsViewModel(
            context = ContextWrapper(null) as Context,
            collectionRepo = collections,
            waypointRepo = waypoints,
            trailRepo = trails,
            locationProvider = FakeLocationProvider(),
            selectedCollectionHolder = selection,
        )

    @Test
    fun delete_clearsSelectedCollectionAcrossRestarts() =
        runTest {
            val home = collections.create("Home", null)
            selection.select(home)
            val vm = viewModel()

            vm.delete(home)
            advanceUntilIdle()

            assertNull(selection.selectedCollectionId.value)
            assertNull(SelectedCollectionHolder(selectionStore).selectedCollectionId.value)
        }

    @Test
    fun requestRemoveWaypoint_strandsWhenOnlyCollection() =
        runTest {
            val home = collections.create("Home", null)
            val wp = waypoints.create(home, "Gate", 1.0, 2.0, null, null)
            val vm = viewModel()

            vm.requestRemoveWaypoint(home, wp, "Gate")
            advanceUntilIdle()

            val pending = assertNotNull(vm.pendingRemoval.value)
            assertTrue(pending.strands)
            assertFalse(pending.isTrail)
            assertEquals(wp, pending.itemId)
            assertEquals("Gate", pending.itemName)
        }

    @Test
    fun requestRemoveWaypoint_doesNotStrandWhenOtherCollectionsExist() =
        runTest {
            val home = collections.create("Home", null)
            val lake = collections.create("Lake", null)
            val wp = waypoints.create(home, "Gate", 1.0, 2.0, null, null)
            collections.attachWaypoint(lake, wp)
            val vm = viewModel()

            vm.requestRemoveWaypoint(home, wp, "Gate")
            advanceUntilIdle()

            assertFalse(assertNotNull(vm.pendingRemoval.value).strands)
        }

    @Test
    fun requestRemoveTrail_strandsWhenOnlyCollection() =
        runTest {
            val home = collections.create("Home", null)
            val trail = trails.create(home, "Loop", null)
            val vm = viewModel()

            vm.requestRemoveTrail(home, trail, "Loop")
            advanceUntilIdle()

            val pending = assertNotNull(vm.pendingRemoval.value)
            assertTrue(pending.strands)
            assertTrue(pending.isTrail)
        }

    @Test
    fun requestRemoveTrail_doesNotStrandWhenOtherCollectionsExist() =
        runTest {
            val home = collections.create("Home", null)
            val lake = collections.create("Lake", null)
            val trail = trails.create(home, "Loop", null)
            collections.attachTrail(lake, trail)
            val vm = viewModel()

            vm.requestRemoveTrail(home, trail, "Loop")
            advanceUntilIdle()

            assertFalse(assertNotNull(vm.pendingRemoval.value).strands)
        }

    @Test
    fun confirmRemoval_detachesWaypointAndClearsPending() =
        runTest {
            val home = collections.create("Home", null)
            val wp = waypoints.create(home, "Gate", 1.0, 2.0, null, null)
            val vm = viewModel()
            vm.requestRemoveWaypoint(home, wp, "Gate")
            advanceUntilIdle()

            vm.confirmRemoval()
            advanceUntilIdle()

            assertNull(vm.pendingRemoval.value)
            assertTrue(collections.collectionsForWaypoint(wp).isEmpty())
        }

    @Test
    fun confirmRemoval_detachesTrailAndClearsPending() =
        runTest {
            val home = collections.create("Home", null)
            val trail = trails.create(home, "Loop", null)
            val vm = viewModel()
            vm.requestRemoveTrail(home, trail, "Loop")
            advanceUntilIdle()

            vm.confirmRemoval()
            advanceUntilIdle()

            assertNull(vm.pendingRemoval.value)
            assertTrue(collections.collectionsForTrail(trail).isEmpty())
        }

    @Test
    fun cancelRemoval_clearsPendingWithoutDetaching() =
        runTest {
            val home = collections.create("Home", null)
            val wp = waypoints.create(home, "Gate", 1.0, 2.0, null, null)
            val vm = viewModel()
            vm.requestRemoveWaypoint(home, wp, "Gate")
            advanceUntilIdle()

            vm.cancelRemoval()
            advanceUntilIdle()

            assertNull(vm.pendingRemoval.value)
            assertEquals(listOf(home), collections.collectionsForWaypoint(wp).map { it.id })
        }
}
