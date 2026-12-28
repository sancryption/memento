package com.memento.workers

import org.junit.Assert.assertTrue
import org.junit.Test

class WorkersBoundaryTest {
    @Test
    fun documentsApproximateExecutionOnly() {
        assertTrue(WorkersModuleBoundary.APPROXIMATE_EXECUTION_ONLY)
    }
}
