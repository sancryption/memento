package com.memento.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncReceiptTest {
    @Test
    fun onlyCoherentAcknowledgementsCanAdvanceTheQueue() {
        val accepted = PushResultItem("fixture", "ACCEPTED", "1", null)
        assertTrue(accepted.isConsistent())
        for (sequence in listOf(null, "0", "-1", "invalid")) {
            assertFalse(accepted.copy(sequence = sequence).isConsistent())
        }
        assertFalse(accepted.copy(errorCode = "STALE_VERSION").isConsistent())
        assertFalse(accepted.copy(status = "PENDING").isConsistent())
        val rejected = accepted.copy(status = "REJECTED", sequence = null, errorCode = "STALE_VERSION")
        assertTrue(rejected.isConsistent())
        assertFalse(rejected.copy(errorCode = null).isConsistent())
        assertFalse(rejected.copy(sequence = "1").isConsistent())
    }
}
