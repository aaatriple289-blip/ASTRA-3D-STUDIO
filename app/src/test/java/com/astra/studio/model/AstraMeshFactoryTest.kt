package com.astra.studio.model
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraMeshFactoryTest {
    @Test fun cubeHasTwelveTriangles() {
        assertEquals(36, AstraMeshFactory.create("CUBE").vertexCount)
    }
    @Test fun sphereHasTriangleGeometry() {
        val mesh = AstraMeshFactory.create("SPHERE")
        assertTrue(mesh.vertexCount > 1000)
        assertEquals(0, mesh.vertexCount % 3)
    }
    @Test fun allPrimitiveCoordinatesAreFinite() {
        listOf("CUBE", "SPHERE", "PLANE", "CYLINDER").forEach { kind ->
            assertTrue(AstraMeshFactory.create(kind).vertices.all { it.isFinite() })
        }
    }
}
