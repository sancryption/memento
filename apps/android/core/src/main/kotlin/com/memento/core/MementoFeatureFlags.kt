package com.memento.core

/**
 * Shared Android runtime configuration and safe default feature flags.
 * All sensitive capabilities default to disabled per Section 20.
 */
object MementoFeatureFlags {
    const val VAULT_ENABLED: Boolean = false
    const val REMOTE_CLEANUP_COMMANDS_ENABLED: Boolean = false
    const val EXPERIMENTAL_HEURISTICS_ENABLED: Boolean = false
}
