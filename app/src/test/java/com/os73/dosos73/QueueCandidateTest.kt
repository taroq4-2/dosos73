package com.os73.dosos73

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueCandidateTest {
    private val now = 1_000L
    private val choice = Choice("direct", Kind.FILE, "zip", "Original")
    private val task = DownloadTask(
        Analysis("https://example.com/file.zip", "File", listOf(choice), direct = true), choice, null,
    )

    @Test
    fun pausedLeaseBlocksReadyQueueAndUnpausedLeaseKeepsOwnership() {
        val lease = task.copy(priority = TaskPriority.LOW)
        assertNull(DownloadQueue.nextDeferredCandidate(listOf(task), lease.copy(userPaused = true), now))
        assertEquals(lease, DownloadQueue.nextDeferredCandidate(listOf(task), lease, now))
    }

    @Test
    fun dueTasksUsePriorityAndQueueOrderIgnoringPausedOrFutureTasks() {
        val due = task.copy(notBefore = now, priority = TaskPriority.HIGH)
        val second = due.copy(notBefore = now - 1)
        val waiting = due.copy(notBefore = now + 1)
        val paused = due.copy(userPaused = true, notBefore = 0)
        assertEquals(due, DownloadQueue.nextDeferredCandidate(listOf(task, waiting, paused, due, second), null, now))
    }

    @Test
    fun earliestUnpausedDeadlineIsSelectedWhenNothingIsDue() {
        val first = task.copy(notBefore = now + 1, priority = TaskPriority.LOW)
        val later = task.copy(notBefore = now + 100, priority = TaskPriority.HIGH)
        val paused = task.copy(userPaused = true)
        assertEquals(first, DownloadQueue.nextDeferredCandidate(listOf(later, paused, first), null, now))
        assertNull(DownloadQueue.nextDeferredCandidate(listOf(paused), null, now))
    }
}
