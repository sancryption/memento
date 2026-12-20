package com.memento.tests

import com.memento.domain.LifecycleState
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleStateContractTest {
    @Test
    fun containsRequiredLifecycleStates() {
        val states = LifecycleState.entries.map { it.name }.toSet()
        assertTrue(states.contains("DETECTED"))
        assertTrue(states.contains("AWAITING_USER_REVIEW"))
        assertTrue(states.contains("AWAITING_PLATFORM_APPROVAL"))
        assertTrue(states.contains("TRASHED"))
        assertTrue(states.contains("PERMANENTLY_DELETED"))
        assertTrue(states.contains("DEVICE_REVOKED"))
    }
}
