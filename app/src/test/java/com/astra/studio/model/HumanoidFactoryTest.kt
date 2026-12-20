package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanoidFactoryTest {
    @Test
    fun characterHasSeventeenBonesAndThreeAnimationClips() {
        val result = HumanoidFactory.create()
        assertEquals(17, result.rig.bones.size)
        assertEquals(listOf("Idle", "Walk", "Run"), result.animations.map { it.name })
        assertTrue(result.objects.size >= 24)
        assertTrue(result.objects.any { it.skinBoneNames.size == 2 })
        assertTrue(result.objects.all { obj ->
            obj.skinWeights.size == (obj.customVertices.size / 6) * 4 &&
                obj.skinWeights.chunked(4).all { weights -> kotlin.math.abs(weights.sum() - 1f) < 0.001f }
        })
    }

    @Test
    fun everyBoneParentExists() {
        val rig = HumanoidFactory.create().rig
        val names = rig.bones.map { it.name }.toSet()
        assertTrue(rig.bones.all { it.parent == null || it.parent in names })
    }

    @Test
    fun walkContainsArmAndLegTracks() {
        val walk = AstraAnimationFactory.walk()
        assertTrue(walk.keyframes.any { it.boneName == "upperArm.L" })
        assertTrue(walk.keyframes.any { it.boneName == "thigh.R" })
    }
}
