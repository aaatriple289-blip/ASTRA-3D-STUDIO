package com.astra.studio.storage

import com.astra.studio.model.AstraProject
import java.util.ArrayDeque

/**
 * Bounded snapshot history for mobile editing.
 * Project data classes are immutable; unchanged vertex lists are structurally shared.
 */
class AstraProjectHistory(
    private val maximumSnapshots: Int = 12,
    private val maximumStoredFloatValues: Long = 750_000L
) {
    private val undoStack = ArrayDeque<AstraProject>()
    private val redoStack = ArrayDeque<AstraProject>()
    private var latest: AstraProject? = null
    private var undoFloatValues = 0L
    private var redoFloatValues = 0L

    init {
        require(maximumSnapshots > 0)
        require(maximumStoredFloatValues > 0)
    }

    @Synchronized
    fun record(project: AstraProject) {
        val previous = latest
        if (previous == null) {
            latest = project
            return
        }
        if (previous == project) return

        if (estimateFloatValues(previous) <= maximumStoredFloatValues) {
            undoStack.addLast(previous)
            undoFloatValues += estimateFloatValues(previous)
            trimUndo()
        }
        redoStack.clear()
        redoFloatValues = 0L
        latest = project
    }

    @Synchronized
    fun undo(current: AstraProject): AstraProject? {
        record(current)
        if (undoStack.isEmpty()) return null
        val snapshot = undoStack.removeLast()
        undoFloatValues -= estimateFloatValues(snapshot)
        pushBounded(redoStack, current, isUndo = false)
        latest = snapshot
        return snapshot
    }

    @Synchronized
    fun redo(current: AstraProject): AstraProject? {
        record(current)
        if (redoStack.isEmpty()) return null
        val snapshot = redoStack.removeLast()
        redoFloatValues -= estimateFloatValues(snapshot)
        pushBounded(undoStack, current, isUndo = true)
        latest = snapshot
        return snapshot
    }

    @Synchronized
    fun canUndo(): Boolean = undoStack.isNotEmpty()

    @Synchronized
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    @Synchronized
    fun clear(project: AstraProject? = null) {
        undoStack.clear()
        redoStack.clear()
        undoFloatValues = 0L
        redoFloatValues = 0L
        latest = project
    }

    private fun pushBounded(stack: ArrayDeque<AstraProject>, project: AstraProject, isUndo: Boolean) {
        val amount = estimateFloatValues(project)
        if (amount > maximumStoredFloatValues) return
        stack.addLast(project)
        if (isUndo) undoFloatValues += amount else redoFloatValues += amount
        if (isUndo) trimUndo() else trimRedo()
    }

    private fun trimUndo() {
        while (undoStack.size > maximumSnapshots || undoFloatValues > maximumStoredFloatValues) {
            if (undoStack.isEmpty()) break
            undoFloatValues -= estimateFloatValues(undoStack.removeFirst())
        }
    }

    private fun trimRedo() {
        while (redoStack.size > maximumSnapshots || redoFloatValues > maximumStoredFloatValues) {
            if (redoStack.isEmpty()) break
            redoFloatValues -= estimateFloatValues(redoStack.removeFirst())
        }
    }

    private fun estimateFloatValues(project: AstraProject): Long {
        var total = 0L
        project.objects.forEach { obj ->
            total += obj.customVertices.size.toLong()
            total += obj.uvCoordinates.size.toLong()
            total += obj.skinWeights.size.toLong()
            total += obj.color.size.toLong()
        }
        project.rig.bones.forEach { bone ->
            total += bone.position.size + bone.rotation.size + bone.poseRotation.size + bone.scale.size
        }
        project.animations.forEach { clip ->
            clip.keyframes.forEach { key -> total += key.rotation.size }
        }
        return total
    }
}
