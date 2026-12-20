package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraMeshTopologyEditTest {
    private val cube = AstraMeshFactory.create("CUBE").vertices.toList()

    @Test
    fun extrudeFaceAddsSideAndTopTriangles() {
        val result = AstraMeshTopology.extrudeFace(cube, faceIndex = 0, distance = 0.25f)
        val before = AstraMeshTopology.summary(cube)
        val after = AstraMeshTopology.summary(result)
        assertEquals(before.faces + 6, after.faces)
        assertNotEquals(cube, result)
        assertTrue(result.all { it.isFinite() })
    }

    @Test
    fun insetFaceAddsAnInsetBoundary() {
        val result = AstraMeshTopology.insetFace(cube, faceIndex = 0, amount = 0.2f)
        val before = AstraMeshTopology.summary(cube)
        val after = AstraMeshTopology.summary(result)
        assertEquals(before.faces + 6, after.faces)
        assertNotEquals(cube, result)
        assertTrue(result.all { it.isFinite() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun extrudeRejectsInvalidFaceIndex() {
        AstraMeshTopology.extrudeFace(cube, faceIndex = 500, distance = 0.2f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun insetRejectsInvalidAmount() {
        AstraMeshTopology.insetFace(cube, faceIndex = 0, amount = 0.95f)
    }
}
