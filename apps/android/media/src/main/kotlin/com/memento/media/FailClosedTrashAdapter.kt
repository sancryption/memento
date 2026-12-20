package com.memento.media

import com.memento.domain.MediaCandidate
import com.memento.domain.TrashAdapter
import com.memento.domain.TrashRequestResult

/**
 * Fail-closed Phase 1 placeholder for MediaStore trash requests.
 * Real implementation belongs to Phase 8 (AND-011 / AND-012) and always requires
 * explicit platform approval where enforced by Android 13+.
 */
class FailClosedTrashAdapter : TrashAdapter {
    override suspend fun requestTrash(items: List<MediaCandidate>): TrashRequestResult {
        return TrashRequestResult(
            succeeded = false,
            failureCode = "MEDIASTORE_TRASH_NOT_IMPLEMENTED_PHASE_1",
        )
    }
}
