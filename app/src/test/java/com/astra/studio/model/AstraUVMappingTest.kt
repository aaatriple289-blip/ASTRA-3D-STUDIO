package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraUVMappingTest {
    private val cube = AstraMeshFactory.create("CUBE").vertices.toList()
    private val sphere = AstraMeshFactory.create("SPHERE").vertices.toList()

    @Test
    fun planarProjectionProducesUvForEachExpandedVertex() {
        val uvs = AstraUVMapping.generate(cube, "PLANAR")
        assertEquals((cube.size / 6) * 2, uvs.size)
        assertTrue(uvs.all { it.isFinite() && it in 0f..1f })
    }

    @Test
    fun cylindricalAndSphericalProjectionProduceFiniteCoordinates() {
        val cylindrical = AstraUVMapping.generate(sphere, "CYLINDRICAL")
        val spherical = AstraUVMapping.generate(sphere, "SPHERICAL")
        assertEquals((sphere.size / 6) * 2, cylindrical.size)
        assertEquals((sphere.size / 6) * 2, spherical.size)
        assertTrue(cylindrical.all { it.isFinite() })
        assertTrue(spherical.all { it.isFinite() })
    }

    @Test
    fun uvTransformsPreserveCoordinateCountAndRemainFinite() {
        val source = AstraUVMapping.generate(cube)
        val translated = AstraUVMapping.translate(source, 0.1f, -0.1f)
        val scaled = AstraUVMapping.scale(source, 1.2f, 0.8f)
        val rotated = AstraUVMapping.rotate(source, 15f)
        assertEquals(source.size, translated.size)
        assertEquals(source.size, scaled.size)
        assertEquals(source.size, rotated.size)
        assertTrue((translated + scaled + rotated).all { it.isFinite() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun unsupportedProjectionIsRejected() {
        AstraUVMapping.generate(cube, "MAGIC")
    }
}
