package com.boldexplorer.location

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Explicit registry of the features that currently want location (issue #54).
 *
 * A feature declares itself with [acquire] and must watch [isActive] for its id, stopping its
 * location work as soon as it goes false. [releaseAll] is the single revocation point used when the
 * app is really closed (task removed, explicit stop), so no feature keeps location by accident of
 * where a `collect` was written. A future feature that *should* survive in the background has to
 * acquire here deliberately — and be excluded from teardown deliberately.
 */
@Singleton
class LocationSubscriberRegistry
    @Inject
    constructor() {
        private val _active = MutableStateFlow<Set<String>>(emptySet())
        val active: StateFlow<Set<String>> = _active.asStateFlow()

        fun acquire(id: String) = _active.update { it + id }

        fun release(id: String) = _active.update { it - id }

        fun releaseAll() = _active.update { emptySet() }

        fun isActive(id: String): Flow<Boolean> = _active.map { id in it }.distinctUntilChanged()
    }
