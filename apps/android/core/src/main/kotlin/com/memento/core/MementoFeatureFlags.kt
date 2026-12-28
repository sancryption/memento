package com.memento.core

/**
 * Shared Android runtime configuration and safe default feature flags.
 * All sensitive capabilities and destructive operations default to disabled and fail closed.
 */
object MementoFeatureFlags {
    const val VAULT_ENABLED: Boolean = false
    const val REMOTE_CLEANUP_COMMANDS_ENABLED: Boolean = false
    const val EXPERIMENTAL_HEURISTICS_ENABLED: Boolean = false
    const val ANDROID_CLEANUP_ENABLED: Boolean = false
}
