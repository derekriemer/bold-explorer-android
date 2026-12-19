package com.boldexplorer.ui.collections

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.boldexplorer.gpx.GpxFileWriter
import com.boldexplorer.gpx.GpxParseResult
import com.boldexplorer.gpx.GpxParser
import com.boldexplorer.location.SelectedCollectionHolder
import com.boldexplorer.shared.geo.LatLng
import com.boldexplorer.shared.geo.haversineDistanceMeters
import com.boldexplorer.shared.gpx.GpxExporter
import com.boldexplorer.shared.gpx.GpxFilename
import com.boldexplorer.shared.gpx.GpxTrail
import com.boldexplorer.shared.location.LocationProvider
import com.boldexplorer.shared.model.Trail
import com.boldexplorer.shared.model.Waypoint
import com.boldexplorer.shared.repository.CollectionRepository
import com.boldexplorer.shared.repository.TrailRepository
import com.boldexplorer.shared.repository.WaypointRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.boldexplorer.shared.model.Collection as ExplorerCollection

data class CollectionContents(
    val waypoints: List<Waypoint>,
    val trails: List<Trail>,
)

/** A waypoint/trail removal awaiting user confirmation. [strands] is true when it is the item's last collection. */
data class PendingRemoval(
    val collectionId: Long,
    val itemId: Long,
    val itemName: String,
    val isTrail: Boolean,
    val strands: Boolean,
)

/** A parsed GPX file awaiting user confirmation. [targetCollectionId] is null for a new collection. */
data class PendingGpxImport(
    val targetCollectionId: Long?,
    val targetName: String,
    val result: GpxParseResult,
) {
    val message: String
        get() =
            if (targetCollectionId == null) {
                "Import ${result.previewSummary} as new collection \"$targetName\"?"
            } else {
                "Import ${result.previewSummary} into existing collection \"$targetName\"?"
            }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CollectionsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val collectionRepo: CollectionRepository,
        private val waypointRepo: WaypointRepository,
        private val trailRepo: TrailRepository,
        private val selectedCollectionHolder: SelectedCollectionHolder,
        locationProvider: LocationProvider,
    ) : ViewModel() {
        // Eagerly so we always have a cached location when the add-waypoints dialog opens,
        // even if the user navigates here without the GPS screen active.
        private val location =
            locationProvider.locationFlow
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        private val _allCollections: StateFlow<List<ExplorerCollection>> =
            collectionRepo
                .observeAll()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

        private val _query = MutableStateFlow("")
        val query: StateFlow<String> = _query.asStateFlow()

        val collections: StateFlow<List<ExplorerCollection>> =
            combine(_allCollections, _query) { all, q ->
                if (q.isBlank()) all else all.filter { it.name.contains(q, ignoreCase = true) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

        fun setQuery(q: String) {
            _query.value = q
        }

        val allWaypoints: StateFlow<List<Waypoint>> =
            combine(waypointRepo.observeAll(), location) { wps, loc ->
                if (loc == null) {
                    wps
                } else {
                    val center = LatLng(loc.lat, loc.lon)
                    wps.sortedBy { haversineDistanceMeters(center, LatLng(it.lat, it.lon)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

        val allTrails: StateFlow<List<Trail>> =
            trailRepo
                .observeAll()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

        // Set of collection IDs whose contents are currently expanded/loaded.
        private val _loadedCollectionIds = MutableStateFlow<Set<Long>>(emptySet())

        // Reactive map: collectionId → CollectionContents. Auto-updates on any
        // waypoint, trail, or junction-table write for loaded collections.
        val contents: StateFlow<Map<Long, CollectionContents>> =
            _loadedCollectionIds
                .flatMapLatest { ids ->
                    if (ids.isEmpty()) {
                        flowOf(emptyMap())
                    } else {
                        combine(
                            ids.map { id ->
                                combine(
                                    collectionRepo.observeWaypointsForCollection(id),
                                    collectionRepo.observeTrailsForCollection(id),
                                ) { wps, trails -> id to CollectionContents(wps, trails) }
                            },
                        ) { pairs ->
                            pairs.associate { (id, contents) -> id to contents }
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())

        private val _toast = MutableStateFlow<String?>(null)
        val toast: StateFlow<String?> = _toast.asStateFlow()

        private val _exportStatus = MutableStateFlow<String?>(null)
        val exportStatus: StateFlow<String?> = _exportStatus.asStateFlow()

        fun loadContents(collectionId: Long) {
            _loadedCollectionIds.value = _loadedCollectionIds.value + collectionId
        }

        fun create(
            name: String,
            description: String?,
        ) {
            viewModelScope.launch {
                val id = collectionRepo.create(name, description)
                loadContents(id)
                _toast.value = "Collection created"
            }
        }

        fun rename(
            id: Long,
            name: String,
        ) {
            viewModelScope.launch {
                collectionRepo.rename(id, name)
                _toast.value = "Collection renamed"
            }
        }

        fun delete(id: Long) {
            viewModelScope.launch {
                collectionRepo.remove(id)
                if (selectedCollectionHolder.selectedCollectionId.value == id) {
                    selectedCollectionHolder.select(null)
                }
                _loadedCollectionIds.value = _loadedCollectionIds.value - id
                _toast.value = "Collection deleted"
            }
        }

        fun addWaypoints(
            collectionId: Long,
            ids: Set<Long>,
        ) {
            viewModelScope.launch {
                ids.forEach { collectionRepo.attachWaypoint(collectionId, it) }
                _toast.value = "${ids.size} waypoint${if (ids.size == 1) "" else "s"} added"
            }
        }

        private val _pendingRemoval = MutableStateFlow<PendingRemoval?>(null)
        val pendingRemoval: StateFlow<PendingRemoval?> = _pendingRemoval.asStateFlow()

        /** Starts the confirmation flow for removing a waypoint from a collection. */
        fun requestRemoveWaypoint(
            collectionId: Long,
            waypointId: Long,
            name: String,
        ) {
            viewModelScope.launch {
                val others = collectionRepo.collectionsForWaypoint(waypointId).count { it.id != collectionId }
                _pendingRemoval.value = PendingRemoval(collectionId, waypointId, name, isTrail = false, strands = others == 0)
            }
        }

        /** Starts the confirmation flow for removing a trail from a collection. */
        fun requestRemoveTrail(
            collectionId: Long,
            trailId: Long,
            name: String,
        ) {
            viewModelScope.launch {
                val others = collectionRepo.collectionsForTrail(trailId).count { it.id != collectionId }
                _pendingRemoval.value = PendingRemoval(collectionId, trailId, name, isTrail = true, strands = others == 0)
            }
        }

        fun cancelRemoval() {
            _pendingRemoval.value = null
        }

        fun confirmRemoval() {
            val pending = _pendingRemoval.value ?: return
            _pendingRemoval.value = null
            if (pending.isTrail) removeTrail(pending.collectionId, pending.itemId) else removeWaypoint(pending.collectionId, pending.itemId)
        }

        private fun removeWaypoint(
            collectionId: Long,
            waypointId: Long,
        ) {
            viewModelScope.launch {
                collectionRepo.detachWaypoint(collectionId, waypointId)
                _toast.value = "Waypoint removed"
            }
        }

        fun addTrails(
            collectionId: Long,
            ids: Set<Long>,
        ) {
            viewModelScope.launch {
                ids.forEach { collectionRepo.attachTrail(collectionId, it) }
                _toast.value = "${ids.size} trail${if (ids.size == 1) "" else "s"} added"
            }
        }

        private fun removeTrail(
            collectionId: Long,
            trailId: Long,
        ) {
            viewModelScope.launch {
                collectionRepo.detachTrail(collectionId, trailId)
                _toast.value = "Trail removed"
            }
        }

        fun clearToast() {
            _toast.value = null
        }

        fun exportCollection(collectionId: Long) {
            viewModelScope.launch {
                val collection = collectionRepo.getById(collectionId) ?: return@launch
                val waypoints = collectionRepo.waypointsForCollection(collectionId)
                val trails =
                    collectionRepo.trailsForCollection(collectionId).map { trail ->
                        GpxTrail(trail.name, trailRepo.waypointsForTrail(trail.id))
                    }
                val filename = GpxFilename.forName(collection.name, "collection-${collection.id}")
                val gpx = GpxExporter.exportCollection(collection.name, waypoints, trails)
                GpxFileWriter
                    .writeToDownloads(context, filename, gpx)
                    .onSuccess { _exportStatus.value = "Exported ${collection.name} to Downloads/$filename" }
                    .onFailure { _exportStatus.value = "Export failed: ${it.message}" }
            }
        }

        fun clearExportStatus() {
            _exportStatus.value = null
        }

        private val _pendingImport = MutableStateFlow<PendingGpxImport?>(null)
        val pendingImport: StateFlow<PendingGpxImport?> = _pendingImport.asStateFlow()

        /** Parses [uri] and stages it for confirmation; nothing is written until [confirmImport]. */
        fun importGpx(
            uri: Uri,
            fallbackName: String,
        ) {
            viewModelScope.launch {
                readGpx(uri)?.let { result ->
                    _pendingImport.value =
                        PendingGpxImport(
                            targetCollectionId = null,
                            targetName = result.collectionName ?: fallbackName,
                            result = result,
                        )
                }
            }
        }

        /** Parses [uri] and stages it for confirmation into the existing [collectionId]. */
        fun importGpxIntoCollection(
            collectionId: Long,
            uri: Uri,
        ) {
            viewModelScope.launch {
                readGpx(uri)?.let { result ->
                    val name = collectionRepo.getById(collectionId)?.name ?: "collection"
                    _pendingImport.value = PendingGpxImport(collectionId, name, result)
                }
            }
        }

        fun cancelImport() {
            _pendingImport.value = null
        }

        fun confirmImport() {
            val pending = _pendingImport.value ?: return
            _pendingImport.value = null
            viewModelScope.launch {
                val result = pending.result
                val existingId = pending.targetCollectionId
                if (existingId == null) {
                    val collectionId = collectionRepo.create(pending.targetName, null)
                    loadContents(collectionId)
                    applyGpxImport(collectionId, result)
                    _toast.value = "Imported \"${pending.targetName}\" — ${result.summary}"
                } else {
                    loadContents(existingId)
                    applyGpxImport(existingId, result)
                    _toast.value = "Imported ${result.summary} into ${pending.targetName}"
                }
            }
        }

        /** Opens and parses [uri], reporting failures via [_toast]; returns null if nothing to import. */
        private suspend fun readGpx(uri: Uri): GpxParseResult? {
            try {
                val stream =
                    context.contentResolver.openInputStream(uri) ?: run {
                        _toast.value = "Could not open file"
                        return null
                    }
                val result = stream.use { GpxParser.parse(it) }
                if (result.isEmpty) {
                    _toast.value = "No waypoints or trails found in file"
                    return null
                }
                return result
            } catch (e: Exception) {
                _toast.value = "Import failed: ${e.message}"
                return null
            }
        }

        private suspend fun applyGpxImport(
            collectionId: Long,
            result: GpxParseResult,
        ) {
            result.waypoints.forEach { p ->
                waypointRepo.create(collectionId, p.name, p.lat, p.lon, p.elevM, p.description)
            }
            result.trails.forEach { trail ->
                val trailId = trailRepo.create(collectionId, trail.name, null)
                trail.points.forEach { p ->
                    if (trail.isRoute) {
                        // Route points are named, collection-owned waypoints linked to the trail.
                        val wpId = waypointRepo.create(collectionId, p.name, p.lat, p.lon, p.elevM, p.description)
                        waypointRepo.attach(trailId, wpId)
                    } else {
                        // Track points derive their collection through the trail.
                        waypointRepo.createTrackPoint(trailId, p.name, p.lat, p.lon, p.elevM)
                    }
                }
            }
        }
    }
