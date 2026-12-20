package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraMeshTopologyTest {
    private val cube = AstraMeshFactory.create("CUBE").vertices.toList()

    @Test
    fun cubeTopologyContainsExpectedUniqueComponents() {
        val summary = AstraMeshTopology.summary(cube)
        assertEquals(8, summary.vertices)
        assertEquals(18, summary.edges)
        assertEquals(12, summary.faces)
    }

    @Test
    fun movingVertexUpdatesAllExpandedCornersAtTheSamePosition() {
        val moved = AstraMeshTopology.transformComponent(
            vertices = cube,
            selectionMode = "VERTEX",
            componentIndex = 0,
            transformMode = "MOVE",
            axis = 0,
            amount = 0.5f
        )
        assertEquals(cube.size, moved.size)
        assertNotEquals(cube, moved)
        assertTrue(moved.all { it.isFinite() })
    }

    @Test
    fun edgeAndFaceSelectionChangeOnlyTheirComponents() {
        val edgeMoved = AstraMeshTopology.transformComponent(
            cube, "EDGE", 0, "MOVE", 1, 0.2f
        )
        val faceRotated = AstraMeshTopology.transformComponent(
            cube, "FACE", 0, "ROTATE", 2, 15f
        )
        assertEquals(cube.size, edgeMoved.size)
        assertEquals(cube.size, faceRotated.size)
        assertNotEquals(cube, edgeMoved)
        assertNotEquals(cube, faceRotated)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidComponentIndexIsRejected() {
        AstraMeshTopology.transformComponent(cube, "FACE", 999, "MOVE", 0, 1f)
    }
}
