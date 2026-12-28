package com.memento.data.db

import androidx.room.*
import com.memento.domain.LocalAction

enum class Confirmation { WAITING, UNKNOWN, ACCEPTED, EXPIRED, REJECTED, UNCERTAIN, CLOSED }
enum class LocalCheck { UNAVAILABLE, IDENTITY_CHANGED, VERSION_CHANGED, TRASHED, PRESENT }
enum class Boundary { CONFIRMING, PREPARED, HANDOFF, RECONCILED }
enum class CallbackEvidence { NONE, APPROVED, CANCELLED, DENIED, LOST, CONTRADICTORY }
enum class ReceiptOutcome { UNCERTAIN, CANCELLED, DENIED, UNAVAILABLE, STALE }
enum class Delivery { NONE, QUEUED, ACKNOWLEDGED, BLOCKED }

// Receipt and outbox share the same row. No crash window between reconciliation and enqueue.
@Entity(tableName = "cleanup_journal", indices = [
    Index(value = ["activeItem"], unique = true), Index(value = ["activeIdentity"], unique = true),
    Index(value = ["reviewId"], unique = true), Index(value = ["receiptId"], unique = true)
])
data class CleanupEntry(
    @PrimaryKey val operationId: String, @Embedded val owner: LibraryScope,
    val reviewId: String, val referenceId: String, val itemId: String, val action: LocalAction,
    val reviewedVersion: Int, val frozenVersion: Int, val observationVersion: Int,
    val identityToken: String, val evidenceDigest: String, val acceptedUntil: Long, val createdAt: Long,
    val activeItem: String? = itemId, val activeIdentity: String? = identityToken,
    val boundary: Boundary = Boundary.PREPARED, val callback: CallbackEvidence = CallbackEvidence.NONE,
    val handedAt: Long? = null, val reconciledAt: Long? = null, val receiptId: String? = null,
    val outcome: ReceiptOutcome? = null, val delivery: Delivery = Delivery.NONE, val attempts: Int = 0,
    val confirmation: Confirmation? = null, val localCheck: LocalCheck? = null,
)

@Dao
abstract class CleanupJournal {
    @Query("SELECT EXISTS(SELECT 1 FROM cleanup_journal WHERE activeItem=:item OR activeIdentity=:identity)")
    abstract suspend fun busy(item: String, identity: String): Boolean

    @Query("SELECT * FROM cleanup_journal ORDER BY createdAt DESC")
    abstract fun observe(): kotlinx.coroutines.flow.Flow<List<CleanupEntry>>

    @Query("SELECT * FROM cleanup_journal WHERE boundary='CONFIRMING' OR outcome='UNCERTAIN'")
    abstract suspend fun unresolved(): List<CleanupEntry>

    @Query("SELECT * FROM cleanup_journal WHERE reviewId=:review")
    abstract suspend fun byReview(review: String): CleanupEntry?

    // The local key is the review ID until the server operation ID is known.
    @Transaction
    open suspend fun begin(row: CleanupEntry) {
        require(row.operationId == row.reviewId && row.identityToken.isNotBlank() && row.evidenceDigest.isNotBlank())
        require(row == CleanupEntry(row.reviewId, row.owner, row.reviewId, row.referenceId, row.itemId,
            row.action, row.reviewedVersion, row.frozenVersion, row.observationVersion, row.identityToken,
            row.evidenceDigest, 0, row.createdAt))
        require(row.frozenVersion == row.reviewedVersion + if (row.action == LocalAction.TRASH) 1 else 0)
        insert(row.copy(boundary = Boundary.CONFIRMING, confirmation = Confirmation.WAITING))
    }

    @Delete
    protected abstract suspend fun removePending(row: CleanupEntry)

    @Transaction
    open suspend fun resolve(review: String, status: Confirmation, operation: String?, until: Long?,
                             local: LocalCheck?, now: Long) {
        val row = requireNotNull(byReview(review))
        if (row.boundary == Boundary.CONFIRMING) {
            when (status) {
                Confirmation.ACCEPTED, Confirmation.EXPIRED -> {
                    // Atomic rekey and negative receipt. Recovered confirmation is never dispatchable.
                    require(operation != null && until != null)
                    removePending(row)
                    insert(row.copy(operationId = operation, acceptedUntil = until,
                        boundary = Boundary.PREPARED, confirmation = status, localCheck = local))
                    reconcile(operation, now)
                }
                Confirmation.REJECTED -> update(row.copy(confirmation = status, boundary = Boundary.RECONCILED,
                    activeIdentity = null, activeItem = null, reconciledAt = now, localCheck = local))
                else -> update(row.copy(confirmation = status, localCheck = local))
            }
        } else if (row.outcome == ReceiptOutcome.UNCERTAIN) {
            // An observed trash bit cannot identify who changed the row during the prompt.
            val conflict = operation != row.operationId || status == Confirmation.CLOSED
            update(row.copy(confirmation = if (conflict) Confirmation.UNCERTAIN else status, localCheck = local))
        }
    }

    @Insert
    protected abstract suspend fun insert(row: CleanupEntry)

    @Query("SELECT * FROM cleanup_journal WHERE operationId=:id")
    abstract suspend fun find(id: String): CleanupEntry?

    @Transaction
    open suspend fun prepare(row: CleanupEntry) {
        require(row == CleanupEntry(row.operationId, row.owner, row.reviewId, row.referenceId, row.itemId,
            row.action, row.reviewedVersion, row.frozenVersion, row.observationVersion, row.identityToken,
            row.evidenceDigest, row.acceptedUntil, row.createdAt))
        require(row.identityToken.isNotBlank() && row.evidenceDigest.isNotBlank() && row.createdAt < row.acceptedUntil)
        val previous = find(row.operationId)
        if (previous == null) insert(row) else require(previous == row)
    }

    @Query("""UPDATE cleanup_journal SET boundary='HANDOFF', handedAt=:now
        WHERE operationId=:id AND boundary='PREPARED' AND createdAt<=:now AND acceptedUntil>:now""")
    abstract suspend fun markHandoff(id: String, now: Long): Int

    @Query("""UPDATE cleanup_journal SET callback=CASE WHEN callback='NONE' OR callback=:value
        THEN :value ELSE 'CONTRADICTORY' END WHERE operationId=:id AND boundary='HANDOFF'""")
    abstract suspend fun callback(id: String, value: CallbackEvidence): Int

    @Query("SELECT * FROM cleanup_journal WHERE boundary IN ('PREPARED','HANDOFF') AND acceptedUntil<=:now")
    abstract suspend fun interrupted(now: Long): List<CleanupEntry>

    open suspend fun recoverExpired(now: Long) {
        for (row in interrupted(now)) reconcile(row.operationId, now)
    }

    @Query("SELECT * FROM cleanup_journal WHERE delivery='QUEUED' ORDER BY reconciledAt")
    abstract suspend fun queued(): List<CleanupEntry>

    @Update
    protected abstract suspend fun update(row: CleanupEntry)

    @Transaction
    open suspend fun reconcile(id: String, now: Long) {
        val row = requireNotNull(find(id))
        if (row.boundary == Boundary.RECONCILED || row.boundary == Boundary.CONFIRMING) return
        // No qualified evidence source yet. Even a positive callback cannot establish a write.
        val uncertain = row.boundary == Boundary.HANDOFF
        update(row.copy(boundary = Boundary.RECONCILED, reconciledAt = now,
            callback = if (uncertain && row.callback == CallbackEvidence.NONE) CallbackEvidence.LOST else row.callback,
            activeItem = if (uncertain) row.itemId else null, activeIdentity = if (uncertain) row.identityToken else null,
            outcome = if (uncertain) ReceiptOutcome.UNCERTAIN else ReceiptOutcome.UNAVAILABLE,
            receiptId = java.util.UUID.randomUUID().toString(), delivery = Delivery.QUEUED))
    }

    @Query("""UPDATE cleanup_journal SET attempts=attempts+1, delivery=:state
        WHERE receiptId=:receipt AND delivery='QUEUED'""")
    abstract suspend fun delivered(receipt: String, state: Delivery): Int
}
