package com.memento.media

import com.memento.domain.MediaCandidate
import com.memento.domain.TrashAdapter
import com.memento.domain.TrashRequestResult

/**
 * Fail-closed Phase 7 trash adapter.
 * Cleanup execution, MediaStore trash requests, and delete requests are strictly disabled
 * until Phase 8 is separately authorized.
 */
class FailClosedTrashAdapter : TrashAdapter {
    override suspend fun requestTrash(items: List<MediaCandidate>): TrashRequestResult {
        return TrashRequestResult(
            succeeded = false,
            failureCode = "MEDIASTORE_TRASH_DISABLED_PHASE_7",
        )
    }
}
