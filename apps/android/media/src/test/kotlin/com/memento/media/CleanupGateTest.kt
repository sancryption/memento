package com.memento.media

import com.memento.domain.*
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class CleanupGateTest {
    private val now = Instant.now()
    private val scope = CleanupScope("tenant", "https://example.invalid", "phone")
    private val evidence = ProviderEvidence("content://media/external_primary/images/media/5", "external_primary",
        "epoch", 4, 8, "identity", PermissionAccessLevel.FULL_ACCESS, true, true, true, false)
    private val review = CleanupReview(scope, "review", "batch", "item", LocalAction.TRASH, 3, 2, evidence,
        LifecycleState.AWAITING_USER_REVIEW, null, now, ZoneOffset.UTC, now.minusSeconds(1), true)
    private val live = CurrentItem(scope, "item", 3, 2, review.state, review.expiresAt, SyncStatus.SYNCED,
        false, false, false, evidence)
    private val freeze = OnlineFreeze(review, "operation", 4, now.plusSeconds(60))

    @Test fun expiryAndOnlineFreezeCannotExecute() {
        assertNull(CleanupPolicy.review(review, live, now))
        assertEquals(CleanupBlock.DISABLED, CleanupGate.review(review, live, now))
        assertEquals(CleanupBlock.ONLINE_CONFIRMATION_REQUIRED, CleanupGate.requestApproval(review, null) { live })
        assertEquals(CleanupBlock.DISABLED, CleanupGate.requestApproval(review, freeze) { live })
        assertEquals(CleanupBlock.IDENTITY, CleanupGate.capability(evidence.copy(uri = "content://picker/5")))
        assertNotNull(CleanupPolicy.beforeApproval(review, live, now, freeze.copy(until = now)))
    }

    @Test fun changedEvidenceDuringReviewBlocksEvenWhenRowMatches() {
        for (changed in listOf(evidence.copy(uri = evidence.uri + "1"), evidence.copy(providerVersion = "reset"),
            evidence.copy(generationAdded = 6), evidence.copy(generationModified = 9), evidence.copy(volume = "sd"),
            evidence.copy(identity = "new"), evidence.copy(identity = ""), evidence.copy(stable = false),
            evidence.copy(permission = PermissionAccessLevel.SELECTED_MEDIA_ONLY), evidence.copy(readable = false),
            evidence.copy(permission = PermissionAccessLevel.DENIED), evidence.copy(safeLocation = false), null)) {
            assertNotNull(CleanupPolicy.beforeApproval(review, live.copy(evidence = changed), now, freeze))
        }
    }

    @Test fun renewalConflictAndScopeChangesBlock() {
        for (changed in listOf(live.copy(scope = scope.copy(account = "other")), live.copy(scope = scope.copy(device = "new")),
            live.copy(scope = scope.copy(origin = "other")), live.copy(expiresAt = now.plusSeconds(60)),
            live.copy(version = 4), live.copy(keepForever = true), live.copy(protected = true),
            live.copy(inFlight = true), live.copy(sync = SyncStatus.CONFLICT), live.copy(sync = SyncStatus.PENDING_SYNC)))
            assertNotNull(CleanupPolicy.beforeApproval(review, changed, now, freeze))
    }

    @Test fun separateRestoreRequiresVerifiedSourceAndClearDestination() {
        val r = review.copy(action = LocalAction.RESTORE, referenceId = "trash", state = LifecycleState.TRASHED,
            evidence = evidence.copy(trashed = true))
        val item = live.copy(state = r.state, evidence = r.evidence)
        assertEquals(CleanupBlock.RESTORE_UNAVAILABLE, CleanupPolicy.review(r, item, now))
        val verified = item.copy(verifiedTrashOperation = "trash")
        assertEquals(CleanupBlock.DESTINATION_CONFLICT, CleanupPolicy.review(r, verified, now))
        val clear = verified.copy(destinationClear = true)
        assertEquals(CleanupBlock.ONLINE_CONFIRMATION_REQUIRED, CleanupGate.requestApproval(r, freeze) { clear })
        assertEquals(CleanupBlock.DISABLED, CleanupGate.requestApproval(r, freeze.copy(review = r, frozenVersion = 3)) { clear })
    }
}
