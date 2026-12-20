package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraWeightPaintingTest {
    private val vertices = listOf(
        0f, 0f, 0f, 0f, 0f, 1f,
        0.2f, 0f, 0f, 0f, 0f, 1f,
        2f, 0f, 0f, 0f, 0f, 1f
    )

    private fun initialJoints() = List(12) { slot ->
        when (slot % 4) { 0 -> 0; 1 -> 1; else -> 0 }
    }

    private fun initialWeights() = listOf(
        0.75f, 0.25f, 0f, 0f,
        0.75f, 0.25f, 0f, 0f,
        0.75f, 0.25f, 0f, 0f
    )

    private fun weightFor(result: AstraWeightPainting.Result, vertex: Int, boneName: String): Float {
        val joint = result.boneNames.indexOf(boneName)
        val start = vertex * 4
        return (0 until 4)
            .filter { result.jointIndices[start + it] == joint }
            .sumOf { result.skinWeights[start + it].toDouble() }
            .toFloat()
    }

    private fun assertEveryVertexIsNormalized(result: AstraWeightPainting.Result) {
        repeat(vertices.size / 6) { vertex ->
            val sum = result.skinWeights.subList(vertex * 4, vertex * 4 + 4).sum()
            assertEquals(1f, sum, 0.0001f)
            assertTrue(result.skinWeights.subList(vertex * 4, vertex * 4 + 4).all {
                it.isFinite() && it >= 0f
            })
        }
    }

    @Test
    fun addPaintRaisesSelectedBoneWeightWithinBrushOnly() {
        val result = AstraWeightPainting.paint(
            vertices, listOf("hips", "spine"), initialJoints(), initialWeights(),
            "spine", listOf(0f, 0f, 0f), 1f, 0.5f, "ADD"
        )
        assertTrue(weightFor(result, 0, "spine") > 0.25f)
        assertTrue(weightFor(result, 1, "spine") > 0.25f)
        assertEquals(0.25f, weightFor(result, 2, "spine"), 0.0001f)
        assertEveryVertexIsNormalized(result)
    }

    @Test
    fun subtractPaintRedistributesWeightToOtherInfluences() {
        val result = AstraWeightPainting.paint(
            vertices, listOf("hips", "spine"), initialJoints(), initialWeights(),
            "spine", listOf(0f, 0f, 0f), 1f, 0.2f, "SUBTRACT"
        )
        assertTrue(weightFor(result, 0, "spine") < 0.25f)
        assertTrue(weightFor(result, 0, "hips") > 0.75f)
        assertEveryVertexIsNormalized(result)
    }

    @Test
    fun replacePaintMovesSelectedWeightTowardTarget() {
        val result = AstraWeightPainting.paint(
            vertices, listOf("hips", "spine"), initialJoints(), initialWeights(),
            "spine", listOf(0f, 0f, 0f), 1f, 0.9f, "REPLACE"
        )
        assertTrue(weightFor(result, 0, "spine") > 0.8f)
        assertEveryVertexIsNormalized(result)
    }

    @Test
    fun newBoneIsAddedAndFourInfluenceLimitIsPreserved() {
        val weights = listOf(
            0.4f, 0.3f, 0.2f, 0.1f,
            0.4f, 0.3f, 0.2f, 0.1f,
            0.4f, 0.3f, 0.2f, 0.1f
        )
        val joints = List(12) { it % 4 }
        val result = AstraWeightPainting.paint(
            vertices, listOf("b0", "b1", "b2", "b3"), joints, weights,
            "root", listOf(0f, 0f, 0f), 10f, 0.8f, "ADD"
        )
        val rootIndex = result.boneNames.indexOf("root")
        assertTrue(rootIndex >= 0)
        repeat(3) { vertex ->
            val start = vertex * 4
            assertTrue((start until start + 4).any {
                result.jointIndices[it] == rootIndex && result.skinWeights[it] > 0f
            })
            assertTrue(result.skinWeights.subList(start, start + 4).count { it > 0f } <= 4)
        }
        assertEveryVertexIsNormalized(result)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSkinArraysWithWrongLength() {
        AstraWeightPainting.paint(
            vertices, listOf("hips", "spine"), listOf(0, 1),
            initialWeights(), "spine", listOf(0f, 0f, 0f), 1f, 0.5f, "ADD"
        )
    }
}
