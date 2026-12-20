package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraMeshEditingTest {
    private fun sphereVertices(): List<Float> =
        AstraMeshFactory.create("SPHERE").vertices.toList()

    @Test
    fun inflateChangesPositionsButKeepsTriangleLayout() {
        val input = sphereVertices()
        val result = AstraMeshEditing.inflate(input, 0.05f)
        assertEquals(input.size, result.size)
        assertTrue(input != result)
        assertTrue(result.all { it.isFinite() })
    }

    @Test
    fun subdivisionMultipliesTriangleCountByFour() {
        val input = AstraMeshFactory.create("CUBE").vertices.toList()
        val result = AstraMeshEditing.subdivide(input)
        assertEquals(input.size * 4, result.size)
        assertTrue(result.all { it.isFinite() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun subdivisionHonorsMobileVertexBudget() {
        val input = sphereVertices()
        AstraMeshEditing.subdivide(input, maximumVertices = 100)
    }

    @Test
    fun smoothingKeepsVertexCount() {
        val input = sphereVertices()
        val result = AstraMeshEditing.smooth(input)
        assertEquals(input.size, result.size)
        assertTrue(result.all { it.isFinite() })
    }
}
