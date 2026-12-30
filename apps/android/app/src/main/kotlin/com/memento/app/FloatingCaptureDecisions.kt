package com.memento.app

import com.memento.data.MediaRepository
import com.memento.data.db.MementoDatabase
import com.memento.domain.ExpirationPreset
import com.memento.domain.MediaItem
import java.time.LocalDateTime

/** Metadata decisions only. The repository owns the versioned transaction and durable outbox. */
internal class FloatingCaptureDecisions(
    private val db: MementoDatabase,
    private val authorized: () -> Boolean,
) {
    private val repository = MediaRepository(db)
    suspend fun save(
        displayed: MediaItem,
        preset: ExpirationPreset?,
        localDateTime: LocalDateTime?,
        timezone: String,
    ): Result<Unit> {
        var outcome: Result<Unit> = Result.failure(
            IllegalStateException("Capture changed or access unavailable. Review again."))
        db.transactionalDao().runInTransaction {
            val current = repository.pendingCapture(displayed.id) ?: return@runInTransaction
            if (!authorized() || db.deviceStateDao().get()?.registrationStatus == "REVOKED" ||
                current.id != displayed.id || current.lifecycleVersion != displayed.lifecycleVersion ||
                current.identityToken != displayed.identityToken) return@runInTransaction
            val result = if (preset == null) {
                repository.markKeepForever(displayed.id, expectedVersion = displayed.lifecycleVersion)
            } else {
                repository.assignExpiration(displayed.id, preset, timezone,
                    localDateTime = localDateTime, expectedVersion = displayed.lifecycleVersion)
            }
            outcome = result.map { Unit }
        }
        return outcome
    }
}
