package com.boldexplorer.ui.waypoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.boldexplorer.shared.model.Trail
import com.boldexplorer.shared.model.Waypoint
import com.boldexplorer.shared.navigation.BearingComputer
import com.boldexplorer.ui.common.CollectionDropdown
import com.boldexplorer.ui.common.CreateItemDialog
import com.boldexplorer.ui.common.MultiSelectItemDialog
import com.boldexplorer.ui.common.SpeakButton
import com.boldexplorer.ui.common.TentativeCheckboxRow
import com.boldexplorer.ui.common.ToastMessage
import com.boldexplorer.ui.common.rememberSttLauncher
import com.boldexplorer.ui.common.useToast
import com.boldexplorer.shared.model.Collection as ExplorerCollection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaypointsScreen(
    paddingValues: PaddingValues,
    viewModel: WaypointsViewModel = hiltViewModel(),
) {
    val waypoints by viewModel.waypoints.collectAsStateWithLifecycle()
    val trails by viewModel.trails.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val waypointCollectionIds by viewModel.waypointCollectionIds.collectAsStateWithLifecycle()
    val attachedTrailIds by viewModel.attachedTrailIds.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val radiusFilterM by viewModel.radiusFilterM.collectAsStateWithLifecycle()
    val collectionFilter by viewModel.collectionFilter.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val fixPointProposal by viewModel.fixPointProposal.collectAsStateWithLifecycle()

    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<Waypoint?>(null) }
    var deleteTarget by remember { mutableStateOf<Waypoint?>(null) }
    var attachTarget by remember { mutableStateOf<Waypoint?>(null) }
    var detachTarget by remember { mutableStateOf<Waypoint?>(null) }
    var collectionTarget by remember { mutableStateOf<Waypoint?>(null) }
    var moveTarget by remember { mutableStateOf<Waypoint?>(null) }
    var showCreateCollection by remember { mutableStateOf(false) }
    val toastMessage = useToast(toast, viewModel::clearToast)

    LaunchedEffect(collectionTarget) {
        collectionTarget?.let { viewModel.loadWaypointCollections(it.id) }
    }

    LaunchedEffect(attachTarget) {
        attachTarget?.let { viewModel.loadAttachedTrails(it.id) }
    }

    LaunchedEffect(detachTarget) {
        detachTarget?.let { viewModel.loadAttachedTrails(it.id) }
    }

    Column(modifier = Modifier.padding(paddingValues)) {
        // ── Header ────────────────────────────────────────────────────────────────
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("Waypoints", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { showAddDialog = true },
                // a11y: "Add" alone doesn't say what's being added.
                modifier = Modifier.semantics { contentDescription = "Add waypoint" },
            ) { Text("Add") }
        }

        ToastMessage(toastMessage)

        // ── Collection scope (required — mirrors the GPS screen) ────────────────────
        CollectionDropdown(
            collections = collections,
            selectedId = collectionFilter,
            onSelect = { viewModel.setCollectionFilter(it) },
            onCreateNew = { showCreateCollection = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        // ── Search ────────────────────────────────────────────────────────────────
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.setQuery(it) },
            label = { Text("Search waypoints") },
            singleLine = true,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        // ── Sort ──────────────────────────────────────────────────────────────────
        SingleChoiceSegmentedButtonRow(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        ) {
            SegmentedButton(
                selected = sortMode == WaypointSortMode.DISTANCE,
                onClick = { viewModel.setSortMode(WaypointSortMode.DISTANCE) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                // a11y: this row has no visible section header; "Distance" alone doesn't say it's a sort control.
                modifier = Modifier.semantics { contentDescription = "Sort by distance" },
            ) { Text("Distance") }
            SegmentedButton(
                selected = sortMode == WaypointSortMode.ALPHA,
                onClick = { viewModel.setSortMode(WaypointSortMode.ALPHA) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                // a11y: this row has no visible section header; "A–Z" alone doesn't say it's a sort control.
                modifier = Modifier.semantics { contentDescription = "Sort A to Z" },
            ) { Text("A–Z") }
        }

        Spacer(Modifier.height(8.dp))

        // ── Radius filter ───────────────────────────────────────────────────────────
        RadiusDropdown(
            selected = radiusFilterM,
            onSelect = { viewModel.setRadiusFilter(it) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        // ── List ──────────────────────────────────────────────────────────────────
        if (waypoints.isEmpty()) {
            Text(
                when {
                    collectionFilter == null -> "Select a collection to view waypoints"
                    query.isNotBlank() || radiusFilterM != null -> "No waypoints match your filters"
                    else -> "No waypoints in this collection yet"
                },
                modifier =
                    Modifier
                        .padding(16.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn {
                items(waypoints, key = { it.waypoint.id }) { item ->
                    WaypointItem(
                        item = item,
                        units = settings.units,
                        expanded = expandedId == item.waypoint.id,
                        onToggle = { expandedId = if (expandedId == item.waypoint.id) null else item.waypoint.id },
                        onEdit = { editTarget = item.waypoint },
                        onDelete = { deleteTarget = item.waypoint },
                        onAttach = { attachTarget = item.waypoint },
                        onDetach = { detachTarget = item.waypoint },
                        onAddToCollection = { collectionTarget = item.waypoint },
                        onFixPoint = { viewModel.requestFixPoint(item.waypoint.id) },
                        onSetTarget = { viewModel.setAsTarget(item.waypoint.id) },
                        onMoveCollection = { moveTarget = item.waypoint },
                    )
                }
            }
        }
    }

    // ── Add dialog ────────────────────────────────────────────────────────────────
    if (showAddDialog) {
        WaypointEditDialog(
            title = "Add Waypoint",
            confirmLabel = "Add",
            initial = null,
            showTentative = true,
            onConfirm = { name, lat, lon, elev, tentative ->
                viewModel.create(name, lat, lon, elev, tentative)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }

    // ── Edit dialog ───────────────────────────────────────────────────────────────
    editTarget?.let { wp ->
        WaypointEditDialog(
            title = "Edit Waypoint",
            confirmLabel = "Save",
            initial = wp,
            onConfirm = { name, lat, lon, elev, _ ->
                viewModel.update(wp.id, name, lat, lon, elev)
                editTarget = null
            },
            onDismiss = { editTarget = null },
        )
    }

    // ── Fix point confirm ─────────────────────────────────────────────────────────
    fixPointProposal?.let { p ->
        AlertDialog(
            onDismissRequest = viewModel::cancelFixPoint,
            title = { Text("Replace coordinates?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Move \"${p.name}\" ${BearingComputer.formatDistance(p.distanceM, settings.units)} to your current position?")
                    Text("Old: ${"%.5f".format(p.oldPosition.lat)}, ${"%.5f".format(p.oldPosition.lon)}")
                    Text("New: ${"%.5f".format(p.newPosition.lat)}, ${"%.5f".format(p.newPosition.lon)}")
                    Text("The old coordinates cannot be recovered.")
                }
            },
            confirmButton = { TextButton(onClick = viewModel::confirmFixPoint) { Text("Replace") } },
            dismissButton = { TextButton(onClick = viewModel::cancelFixPoint) { Text("Cancel") } },
        )
    }

    // ── Delete confirm ────────────────────────────────────────────────────────────
    deleteTarget?.let { wp ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Waypoint?") },
            text = { Text("Delete \"${wp.name}\"? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(wp.id)
                        deleteTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    // ── Attach to trail ───────────────────────────────────────────────────────────
    attachTarget?.let { wp ->
        AttachToTrailDialog(
            waypointName = wp.name,
            trails = trails,
            attachedTrailIds = attachedTrailIds,
            onConfirm = { trailId ->
                viewModel.attach(wp.id, trailId)
                attachTarget = null
            },
            onDismiss = { attachTarget = null },
        )
    }

    // ── Remove from trail ─────────────────────────────────────────────────────────
    detachTarget?.let { wp ->
        DetachFromTrailDialog(
            waypointName = wp.name,
            trails = trails.filter { it.id in attachedTrailIds },
            onConfirm = { trailId ->
                viewModel.detach(wp.id, trailId)
                detachTarget = null
            },
            onDismiss = { detachTarget = null },
        )
    }

    // ── Add to collection ─────────────────────────────────────────────────────────
    collectionTarget?.let { wp ->
        val candidates = collections.filterNot { it.id in waypointCollectionIds }
        MultiSelectItemDialog(
            title = "Add \"${wp.name}\" to Collections",
            entries = candidates.map { it.id to it.name },
            onConfirm = { ids ->
                viewModel.addToCollections(wp.id, ids)
                collectionTarget = null
            },
            onDismiss = { collectionTarget = null },
            emptyMessage = "This waypoint is already in every collection.",
        )
    }

    // ── Move to another collection ──────────────────────────────────────────────────
    moveTarget?.let { wp ->
        MoveToCollectionDialog(
            waypointName = wp.name,
            collections = collections.filter { it.id != collectionFilter },
            onConfirm = { targetId ->
                viewModel.moveToCollection(wp.id, targetId)
                moveTarget = null
            },
            onDismiss = { moveTarget = null },
        )
    }

    // ── Create a new collection and scope to it ─────────────────────────────────────
    if (showCreateCollection) {
        CreateItemDialog(
            title = "New collection",
            confirmLabel = "Create",
            hasTentative = false,
            onConfirm = { name, _, _ ->
                viewModel.createCollection(name)
                showCreateCollection = false
            },
            onDismiss = { showCreateCollection = false },
        )
    }
}

// ── Filter controls ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadiusDropdown(
    selected: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = RADIUS_OPTIONS.firstOrNull { it.second == selected }?.first ?: "Any distance"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Radius") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier =
                Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            RADIUS_OPTIONS.forEach { (name, value) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

// ── Waypoint list item ────────────────────────────────────────────────────────────

@Composable
private fun WaypointItem(
    item: WaypointListItem,
    units: com.boldexplorer.shared.settings.Units,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAttach: () -> Unit,
    onDetach: () -> Unit,
    onAddToCollection: () -> Unit,
    onFixPoint: () -> Unit,
    onSetTarget: () -> Unit,
    onMoveCollection: () -> Unit,
) {
    val waypoint = item.waypoint
    val distLabel = item.distanceM?.let { ", ${BearingComputer.formatDistance(it, units)}" } ?: ""
    // Expanded card exposes its actions as TalkBack custom actions too, so a screen-reader user can
    // act without hunting for the visible buttons. Collapsed = a single focus stop with no actions.
    val expandedActions =
        listOf(
            CustomAccessibilityAction("Set as GPS target") {
                onSetTarget()
                true
            },
            CustomAccessibilityAction("Edit") {
                onEdit()
                true
            },
            CustomAccessibilityAction("Fix point with current position") {
                onFixPoint()
                true
            },
            CustomAccessibilityAction("Attach to trail") {
                onAttach()
                true
            },
            CustomAccessibilityAction("Remove from trail") {
                onDetach()
                true
            },
            CustomAccessibilityAction("Add to collection") {
                onAddToCollection()
                true
            },
            CustomAccessibilityAction("Move to collection") {
                onMoveCollection()
                true
            },
            CustomAccessibilityAction("Delete") {
                onDelete()
                true
            },
        )
    Card(
        onClick = onToggle,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .semantics {
                    // Expand state via stateDescription (not baked into the text) so TalkBack localises
                    // "expanded"/"collapsed" and i18n works. No contentDescription here: the merged
                    // name + distance child Text already says the same thing.
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                    if (expanded) customActions = expandedActions
                },
        elevation = CardDefaults.cardElevation(defaultElevation = if (expanded) 4.dp else 1.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(waypoint.name, style = MaterialTheme.typography.titleMedium)
            item.distanceM?.let {
                Text(
                    BearingComputer.formatDistance(it, units),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Text("Lat: ${"%.5f".format(waypoint.lat)}")
                Text("Lon: ${"%.5f".format(waypoint.lon)}")
                waypoint.elevM?.let { Text("Elevation: ${it.toInt()} m") }
                waypoint.description?.let { Text("Note: $it") }

                Spacer(Modifier.height(8.dp))

                // Unqualified labels match the collapsed card's customActions above: only one waypoint
                // card is ever expanded at a time (expandedId is a single Long?), so there's no
                // competing "Edit"/"Delete" button from another row to disambiguate from.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onSetTarget) { Text("Set as target") }
                    TextButton(onClick = onEdit) { Text("Edit") }
                    TextButton(onClick = onFixPoint) { Text("Fix point") }
                    TextButton(onClick = onAttach) { Text("Attach to trail") }
                    TextButton(onClick = onDetach) { Text("Remove from trail") }
                    TextButton(onClick = onAddToCollection) { Text("Add to collection") }
                    TextButton(onClick = onMoveCollection) { Text("Move") }
                    TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

// ── Dialogs ───────────────────────────────────────────────────────────────────────

@Composable
private fun WaypointEditDialog(
    title: String,
    confirmLabel: String,
    initial: Waypoint?,
    showTentative: Boolean = false,
    onConfirm: (name: String, lat: Double, lon: Double, elevM: Double?, tentative: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var lat by remember { mutableStateOf(initial?.lat?.toString() ?: "") }
    var lon by remember { mutableStateOf(initial?.lon?.toString() ?: "") }
    var elev by remember { mutableStateOf(initial?.elevM?.toString() ?: "") }
    var tentative by remember { mutableStateOf(initial?.tentative ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    val stt = rememberSttLauncher(prompt = title) { name = it }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    SpeakButton(controller = stt)
                }
                OutlinedTextField(
                    value = lat,
                    onValueChange = { lat = it },
                    label = { Text("Latitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = lon,
                    onValueChange = { lon = it },
                    label = { Text("Longitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = elev,
                    onValueChange = { elev = it },
                    label = { Text("Elevation m (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showTentative) {
                    TentativeCheckboxRow(
                        tentative = tentative,
                        onTentativeChange = { tentative = it },
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val latD = lat.toDoubleOrNull()
                val lonD = lon.toDoubleOrNull()
                when {
                    name.isBlank() -> error = "Name required"
                    latD == null || latD !in -90.0..90.0 -> error = "Latitude must be -90 to 90"
                    lonD == null || lonD !in -180.0..180.0 -> error = "Longitude must be -180 to 180"
                    else -> onConfirm(name.trim(), latD, lonD, elev.toDoubleOrNull(), tentative)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MoveToCollectionDialog(
    waypointName: String,
    collections: List<ExplorerCollection>,
    onConfirm: (collectionId: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    if (collections.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Move to Collection") },
            text = { Text("No other collection to move to. Create one first.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
        return
    }

    var pending by remember { mutableStateOf<ExplorerCollection?>(null) }
    pending?.let { col ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Move Waypoint?") },
            text = {
                Text(
                    "Move \"$waypointName\" to \"${col.name}\"? " +
                        "It will be removed from its current collection.",
                )
            },
            confirmButton = { TextButton(onClick = { onConfirm(col.id) }) { Text("Move") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move $waypointName to…") },
        text = {
            Column {
                collections.forEach { col ->
                    TextButton(
                        onClick = { pending = col },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                // a11y: visible text is just the collection's name; this names the action too.
                                .semantics { contentDescription = "Move to ${col.name}" },
                    ) { Text(col.name) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AttachToTrailDialog(
    waypointName: String,
    trails: List<Trail>,
    attachedTrailIds: Set<Long>,
    onConfirm: (trailId: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // Re-attaching to a trail this waypoint is already on violates the DB's
    // UNIQUE(trail_id, waypoint_id) constraint and used to crash the app (#107) — filter it out
    // rather than let the user pick it.
    val candidates = trails.filterNot { it.id in attachedTrailIds }

    if (candidates.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Attach to Trail") },
            text = {
                Text(
                    if (trails.isEmpty()) {
                        "No trails exist yet. Create a trail first."
                    } else {
                        "$waypointName is already attached to every trail in this collection."
                    },
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Attach $waypointName to Trail") },
        text = {
            Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                candidates.forEach { trail ->
                    TextButton(
                        onClick = { onConfirm(trail.id) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                // a11y: visible text is just the trail's name; this names the action too.
                                .semantics { contentDescription = "Attach to trail ${trail.name}" },
                    ) { Text(trail.name) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DetachFromTrailDialog(
    waypointName: String,
    trails: List<Trail>,
    onConfirm: (trailId: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    if (trails.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Remove from Trail") },
            text = { Text("$waypointName is not on any trail.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove $waypointName from Trail") },
        text = {
            Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                trails.forEach { trail ->
                    TextButton(
                        onClick = { onConfirm(trail.id) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                // a11y: visible text is just the trail's name; this names the action too.
                                .semantics { contentDescription = "Remove from trail ${trail.name}" },
                    ) { Text(trail.name) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
