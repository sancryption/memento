package com.memento.media

import com.memento.core.MementoFeatureFlags
import com.memento.domain.*
import java.time.Instant

/** No provider currently enforces confirmed identity through the approval window. */
object CleanupGate {
    fun capability(e: ProviderEvidence): CleanupBlock {
        if (!Regex("content://media/[a-zA-Z0-9_-]+/(images|video)/media/[1-9][0-9]*").matches(e.uri) ||
            e.uri.substringAfter("content://media/").substringBefore('/') != e.volume)
            return CleanupBlock.IDENTITY
        if (!MementoFeatureFlags.ANDROID_CLEANUP_ENABLED) return CleanupBlock.DISABLED
        return CleanupBlock.UNQUALIFIED_PROVIDER
    }

    fun review(item: CleanupReview, live: CurrentItem, now: Instant): CleanupBlock =
        CleanupPolicy.review(item, live, now) ?: capability(item.evidence)

    fun requestApproval(item: CleanupReview, fresh: OnlineFreeze?, readNow: () -> CurrentItem): CleanupBlock {
        val live = readNow()
        return CleanupPolicy.beforeApproval(item, live, Instant.now(), fresh) ?: capability(item.evidence)
    }
}
