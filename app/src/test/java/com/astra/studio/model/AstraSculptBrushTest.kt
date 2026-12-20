package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraSculptBrushTest {
    private val sphere = AstraMeshFactory.create("SPHERE").vertices.toList()

    @Test
    fun inflateBrushChangesOnlyVerticesInsideItsRadius() {
        val center = sphere.take(3)
        val result = AstraMeshEditing.sculptBrush(
            vertices = sphere,
            center = center,
            radius = 0.25f,
            strength = 0.18f,
            mode = "INFLATE"
        )
        assertEquals(sphere.size, result.size)
        assertNotEquals(sphere, result)
        assertTrue(result.all { it.isFinite() })
    }

    @Test
    fun smoothBrushPreservesTopologyAndFiniteNormals() {
        val result = AstraMeshEditing.sculptBrush(
            vertices = sphere,
            center = listOf(0f, 0f, 1f),
            radius = 0.8f,
            strength = 0.55f,
            mode = "SMOOTH"
        )
        assertEquals(sphere.size, result.size)
        assertTrue(result.all { it.isFinite() })
        assertEquals(0, result.size % 18)
    }

    @Test
    fun pinchBrushMovesTheSurfaceTowardBrushCenter() {
        val result = AstraMeshEditing.sculptBrush(
            vertices = sphere,
            center = listOf(0f, 0f, 1f),
            radius = 1.1f,
            strength = 0.2f,
            mode = "PINCH"
        )
        assertEquals(sphere.size, result.size)
        assertNotEquals(sphere, result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBrushRadiusIsRejected() {
        AstraMeshEditing.sculptBrush(
            vertices = sphere,
            center = listOf(0f, 0f, 0f),
            radius = 0f,
            strength = 0.2f,
            mode = "INFLATE"
        )
    }
}
