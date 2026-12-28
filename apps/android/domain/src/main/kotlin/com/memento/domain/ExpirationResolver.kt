package com.memento.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Pure Kotlin lifecycle & expiration resolver implementing the owner-approved Phase 3 rules:
 * - Elapsed durations for 1_HOUR, 3_HOURS, 7_DAYS, 30_DAYS.
 * - TONIGHT / TOMORROW use 23:59:59 in the selected IANA timezone.
 * - CUSTOM accepts durationMinutes (1..525600), explicit Instant, or localDateTime (rejects DST gaps,
 *   resolves DST overlaps to the earlier instant and returns its offset).
 * - EXPIRING_SOON is derived (never persisted): unprotected, not kept forever, 0 < remaining <= 24h.
 * - Expiration only marks eligibility for review; it NEVER deletes or trashes files.
 */
object ExpirationResolver {
    private const val MAX_CUSTOM_MINUTES: Long = 525_600L // 365 days
    private const val EXPIRING_SOON_WINDOW_MS: Long = 24L * 60L * 60L * 1000L
    private val END_OF_DAY: LocalTime = LocalTime.of(23, 59, 59)

    fun resolve(
        preset: ExpirationPreset,
        decisionTimezone: String,
        now: Instant,
        durationMinutes: Long? = null,
        explicitExpiresAt: Instant? = null,
        localDateTime: LocalDateTime? = null,
    ): ExpirationResolutionResult {
        val zoneId = parseZoneId(decisionTimezone)
            ?: return ExpirationResolutionResult.Error(
                code = "INVALID_TIMEZONE",
                message = "Timezone '$decisionTimezone' is not a valid IANA zone.",
            )

        return when (preset) {
            ExpirationPreset.ONE_HOUR -> success(now.plus(Duration.ofHours(1)), zoneId)
            ExpirationPreset.THREE_HOURS -> success(now.plus(Duration.ofHours(3)), zoneId)
            ExpirationPreset.SEVEN_DAYS -> success(now.plus(Duration.ofDays(7)), zoneId)
            ExpirationPreset.THIRTY_DAYS -> success(now.plus(Duration.ofDays(30)), zoneId)
            ExpirationPreset.TONIGHT -> {
                val localDate = now.atZone(zoneId).toLocalDate()
                resolveEndOfDay(localDate.atTime(END_OF_DAY), zoneId, now)
            }
            ExpirationPreset.TOMORROW -> {
                val localDate = now.atZone(zoneId).toLocalDate().plusDays(1)
                resolveEndOfDay(localDate.atTime(END_OF_DAY), zoneId, now)
            }
            ExpirationPreset.CUSTOM -> resolveCustom(zoneId, now, durationMinutes, explicitExpiresAt, localDateTime)
        }
    }

    private fun resolveCustom(
        zoneId: ZoneId,
        now: Instant,
        durationMinutes: Long?,
        explicitExpiresAt: Instant?,
        localDateTime: LocalDateTime?,
    ): ExpirationResolutionResult {
        val providedCount = listOfNotNull(durationMinutes, explicitExpiresAt, localDateTime).size
        if (providedCount != 1) {
            return ExpirationResolutionResult.Error(
                code = "INVALID_REQUEST",
                message = "Custom expiration requires exactly one duration, instant, or local date-time.",
            )
        }

        if (durationMinutes != null) {
            if (durationMinutes !in 1L..MAX_CUSTOM_MINUTES) {
                return ExpirationResolutionResult.Error(
                    code = "INVALID_DATE",
                    message = "Duration must be between 1 minute and 365 days.",
                )
            }
            return success(now.plus(Duration.ofMinutes(durationMinutes)), zoneId)
        }

        if (explicitExpiresAt != null) {
            return validateFutureWindow(explicitExpiresAt, zoneId, now)
        }

        val ldt = localDateTime!!
        val validOffsets = zoneId.rules.getValidOffsets(ldt)
        if (validOffsets.isEmpty()) {
            return ExpirationResolutionResult.Error(
                code = "NONEXISTENT_LOCAL_TIME",
                message = "Selected local time does not exist in ${zoneId.id} due to a daylight-saving transition.",
            )
        }
        // DST overlap: select earlier offset (index 0 in java.time.zone.ZoneRules#getValidOffsets)
        val earlierOffset = validOffsets.first()
        val resolvedInstant = ldt.toInstant(earlierOffset)
        return validateFutureWindow(resolvedInstant, zoneId, now)
    }

    private fun resolveEndOfDay(ldt: LocalDateTime, zoneId: ZoneId, now: Instant): ExpirationResolutionResult {
        val validOffsets = zoneId.rules.getValidOffsets(ldt)
        val resolvedInstant = if (validOffsets.isNotEmpty()) {
            ldt.toInstant(validOffsets.first())
        } else {
            // Fall back safely to ZonedDateTime resolution if 23:59:59 itself sits in a rare DST gap
            ZonedDateTime.of(ldt, zoneId).toInstant()
        }
        return validateFutureWindow(resolvedInstant, zoneId, now)
    }

    private fun validateFutureWindow(candidate: Instant, zoneId: ZoneId, now: Instant): ExpirationResolutionResult {
        if (!candidate.isAfter(now)) {
            return ExpirationResolutionResult.Error(
                code = "INVALID_DATE",
                message = "Expiration must be in the future.",
            )
        }
        val maxFuture = now.plus(Duration.ofMinutes(MAX_CUSTOM_MINUTES))
        if (candidate.isAfter(maxFuture)) {
            return ExpirationResolutionResult.Error(
                code = "INVALID_DATE",
                message = "Expiration cannot be more than 365 days ahead.",
            )
        }
        return success(candidate, zoneId)
    }

    private fun success(instant: Instant, zoneId: ZoneId): ExpirationResolutionResult.Success {
        val offset = zoneId.rules.getOffset(instant)
        return ExpirationResolutionResult.Success(
            ResolvedExpiration(
                expiresAt = instant,
                decisionTimezone = zoneId.id,
                resolvedOffset = offset,
            ),
        )
    }

    fun parseZoneId(id: String): ZoneId? = runCatching { ZoneId.of(id) }.getOrNull()

    /**
     * Read-only derived status as of [now]. Does NOT authorize any file operation.
     */
    fun computeExpirationStatus(item: MediaItem, now: Instant): ExpirationStatus? {
        if (item.keepForever || item.isProtected || item.lifecycleState == LifecycleState.KEPT_FOREVER) {
            return null
        }
        if (item.lifecycleState == LifecycleState.TRASHED ||
            item.lifecycleState == LifecycleState.PERMANENTLY_DELETED ||
            item.lifecycleState == LifecycleState.DEVICE_REVOKED
        ) {
            return null
        }
        if (item.lifecycleState == LifecycleState.EXPIRED ||
            item.lifecycleState == LifecycleState.AWAITING_USER_REVIEW
        ) {
            return ExpirationStatus.ELIGIBLE_FOR_CLEANUP
        }
        val expiresMs = item.expiresAtEpochMs ?: return null
        val remainingMs = expiresMs - now.toEpochMilli()
        return when {
            remainingMs <= 0L -> ExpirationStatus.ELIGIBLE_FOR_CLEANUP
            remainingMs <= EXPIRING_SOON_WINDOW_MS -> ExpirationStatus.EXPIRING_SOON
            else -> null
        }
    }

    /**
     * Checks whether a lifecycle mutation (reschedule / extend / Keep Forever) is permitted on an item.
     */
    fun canModifyExpiration(item: MediaItem): Boolean {
        return when (item.lifecycleState) {
            LifecycleState.DETECTED,
            LifecycleState.STABILITY_CHECK,
            LifecycleState.AWAITING_DECISION,
            LifecycleState.ACTIVE,
            LifecycleState.EXPIRING_SOON,
            LifecycleState.EXPIRED,
            LifecycleState.AWAITING_USER_REVIEW,
            LifecycleState.KEPT_FOREVER,
            LifecycleState.RESTORED,
            -> true
            LifecycleState.USER_CONFIRMED,
            LifecycleState.AWAITING_PLATFORM_APPROVAL,
            LifecycleState.TRASH_PENDING,
            LifecycleState.TRASHED,
            LifecycleState.MISSING,
            LifecycleState.FAILED,
            LifecycleState.PERMANENTLY_DELETED,
            LifecycleState.DEVICE_REVOKED,
            -> false
        }
    }
}
