package com.memento.data

import com.memento.data.db.*
import kotlinx.coroutines.CancellationException

data class ReviewStatus(val status: Confirmation, val operation: String?, val until: Long?)

/** No dispatch or confirmation capability. Each row can fail independently. */
class CleanupRecovery(
    private val journal: CleanupJournal,
    private val owner: LibraryScope,
    private val lookup: suspend (CleanupEntry) -> ReviewStatus,
    private val inspect: suspend (CleanupEntry) -> LocalCheck,
    private val upload: suspend (CleanupEntry) -> Unit,
) {
    suspend fun run(now: Long): Boolean {
        journal.recoverExpired(now)
        var retry = false
        for (row in journal.unresolved()) {
            check(row.owner == owner)
            val local = if (row.handedAt != null) inspect(row) else null
            val remote = try {
                lookup(row)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                retry = true
                ReviewStatus(Confirmation.UNKNOWN, null, null)
            }
            if (remote.status == Confirmation.UNKNOWN) retry = true
            journal.resolve(row.reviewId, remote.status, remote.operation, remote.until, local, now)
        }
        for (row in journal.queued()) {
            check(row.owner == owner)
            val delivery = try {
                upload(row)
                Delivery.ACKNOWLEDGED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ApiError) {
                if (error.httpCode in listOf(400, 403, 404, 409)) Delivery.BLOCKED else Delivery.QUEUED
            } catch (_: Exception) {
                Delivery.QUEUED
            }
            journal.delivered(requireNotNull(row.receiptId), delivery)
            if (delivery == Delivery.QUEUED) retry = true
        }
        return retry
    }
}
