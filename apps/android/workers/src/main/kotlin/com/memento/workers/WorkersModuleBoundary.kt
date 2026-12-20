package com.memento.workers

/**
 * Phase 1 WorkManager scheduling boundary.
 * Android background execution is approximate; exact-second cleanup is never promised.
 */
object WorkersModuleBoundary {
    const val APPROXIMATE_EXECUTION_ONLY: Boolean = true
}
