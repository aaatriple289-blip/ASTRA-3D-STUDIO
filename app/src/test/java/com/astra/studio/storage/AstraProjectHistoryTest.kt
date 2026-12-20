package com.astra.studio.storage

import com.astra.studio.model.AstraObject
import com.astra.studio.model.AstraProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraProjectHistoryTest {
    private fun project(x: Float) = AstraProject(
        objects = listOf(AstraObject.create("CUBE", "Cube").copy(position = listOf(x, 0f, 0f)))
    )

    @Test
    fun undoAndRedoRestoreSceneSnapshots() {
        val history = AstraProjectHistory()
        val first = project(0f)
        val second = project(1f)
        history.record(first)
        history.record(second)

        val undone = history.undo(second)
        assertEquals(first, undone)
        assertTrue(history.canRedo())

        val redone = history.redo(first)
        assertEquals(second, redone)
        assertTrue(history.canUndo())
    }

    @Test
    fun aNewEditAfterUndoClearsTheRedoBranch() {
        val history = AstraProjectHistory()
        val first = project(0f)
        val second = project(1f)
        val third = project(2f)
        history.record(first)
        history.record(second)
        assertEquals(first, history.undo(second))
        history.record(third)
        assertFalse(history.canRedo())
    }

    @Test
    fun historyIsBoundedBySnapshotCount() {
        val history = AstraProjectHistory(maximumSnapshots = 2)
        val states = (0..4).map { project(it.toFloat()) }
        states.forEach { history.record(it) }
        assertEquals(states[3], history.undo(states[4]))
        assertEquals(states[2], history.undo(states[3]))
        assertNull(history.undo(states[2]))
    }

    @Test
    fun oversizedMeshDoesNotConsumeUnboundedUndoMemory() {
        val history = AstraProjectHistory(maximumStoredFloatValues = 100)
        val tooLarge = AstraProject(
            objects = listOf(AstraObject.create("CUSTOM", "Large").copy(customVertices = List(1000) { it.toFloat() }))
        )
        val after = project(4f)
        history.record(tooLarge)
        history.record(after)
        assertFalse(history.canUndo())
    }
}
