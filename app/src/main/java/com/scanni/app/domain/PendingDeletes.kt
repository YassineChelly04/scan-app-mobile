package com.scanni.app.domain

import com.scanni.app.domain.repo.DocumentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Documents the user deleted but can still bring back. They are hidden at once
 * and removed for good after [undoMs]; if the app dies first, nothing is lost.
 */
class PendingDeletes(
    private val repository: DocumentRepository,
    private val scope: CoroutineScope,
    private val undoMs: Long = 6_000,
) {
    private val _ids = MutableStateFlow<Set<String>>(emptySet())
    val ids: StateFlow<Set<String>> = _ids
    private var timer: Job? = null

    @Synchronized
    fun delete(documentIds: Set<String>) {
        if (documentIds.isEmpty()) return
        val earlier = _ids.value
        timer?.cancel()
        _ids.value = documentIds
        timer = scope.launch {
            if (earlier.isNotEmpty()) repository.deleteDocuments(earlier.toList())
            delay(undoMs)
            repository.deleteDocuments(documentIds.toList())
            finish(documentIds)
        }
    }

    @Synchronized
    fun undo() {
        timer?.cancel()
        _ids.value = emptySet()
    }

    @Synchronized
    private fun finish(done: Set<String>) {
        if (_ids.value == done) _ids.value = emptySet()
    }
}
