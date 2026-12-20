package com.memento.data

/**
 * Phase 1 local persistence boundary for Room, outbox/inbox, and sync repositories.
 * Full Room entities, DAOs, and migrations are implemented in Phase 7 (AND-014 / DB-003).
 */
object DataModuleBoundary {
    const val MODULE_NAME: String = "data"
}
